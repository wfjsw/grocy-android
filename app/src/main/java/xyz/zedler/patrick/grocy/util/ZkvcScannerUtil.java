package xyz.zedler.patrick.grocy.util;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.util.Log;
import android.view.KeyEvent;

import androidx.annotation.StringRes;
import androidx.preference.PreferenceManager;

import com.pda.rfid.EPCModel;
import com.pda.rfid.IAsynchronousMessage;
import com.pda.rfid.hf.HF;
import com.pda.rfid.hf.HFReader;
import com.pda.rfid.uhf.UHF;
import com.pda.rfid.uhf.UHFReader;
import com.pda.scanner.ScanReader;
import com.barcode.barcode.barcode2d.DL2DSoftDecoder;
import com.pda.scanner.Scanner;
import com.port.Adapt;
import com.port.KerHandler;
import com.port.KeyManager;

import xyz.zedler.patrick.grocy.Constants;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import xyz.zedler.patrick.grocy.R;
import xyz.zedler.patrick.grocy.activity.MainActivity;

/** ZKV830/Hopeland barcode, UHF RFID and HF RFID support using SDK v3.45. */
public class ZkvcScannerUtil implements IAsynchronousMessage, KerHandler {
    public enum Mode {
        BARCODE(R.string.zkvc_mode_barcode),
        UHF(R.string.zkvc_mode_uhf),
        HF(R.string.zkvc_mode_hf);

        @StringRes public final int label;
        Mode(@StringRes int label) { this.label = label; }
    }

    public interface ModeListener { void onModeChanged(Mode mode, boolean available); }

    private static final String TAG = ZkvcScannerUtil.class.getSimpleName();
    private static final String PREF_HF_ENABLED = Constants.SETTINGS.SCANNER.ZKVC_HF_ENABLED;
    private static final Charset GBK = Charset.forName("GBK");
    private final MainActivity activity;
    private final VendorContext vendorContext;
    private final SharedPreferences preferences;
    private final BarcodeListener barcodeListener;
    private final ModeListener modeListener;
    private final ExecutorService decodeExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean decodeInProgress = new AtomicBoolean(false);
    private final AtomicBoolean triggerHeld = new AtomicBoolean(false);
    private final java.util.concurrent.atomic.AtomicLong scanGeneration = new java.util.concurrent.atomic.AtomicLong();
    private final AtomicBoolean scanPending = new AtomicBoolean(false);
    private static final AtomicBoolean sharedScannerReady = new AtomicBoolean(false);
    private final AtomicBoolean scannerReady = sharedScannerReady;
    private final Object modeLock = new Object();

    private Scanner scanner;
    private UHF uhf;
    private HF hf;
    private KeyManager keyManager;
    private Object keyReceiver;
    private boolean receiverRegistered;
    private Mode mode = Mode.BARCODE;
    private boolean active;
    private boolean preheatOnly;
    private boolean unavailable;
    private boolean uhfReading;
    private String lastRfidValue;
    private final SharedPreferences.OnSharedPreferenceChangeListener preferenceListener;
    private long lastRfidTime;

    public ZkvcScannerUtil(
        MainActivity activity, BarcodeListener barcodeListener, ModeListener modeListener
    ) {
        this.activity = activity;
        this.vendorContext = new VendorContext(activity.getApplicationContext());
        this.preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        this.preferenceListener = (prefs, key) -> {
            if (PREF_HF_ENABLED.equals(key)) {
                activity.runOnUiThread(() -> setHfEnabled(isHfEnabled()));
            }
        };
        this.preferences.registerOnSharedPreferenceChangeListener(preferenceListener);
        this.barcodeListener = barcodeListener;
        this.modeListener = modeListener;
    }

    ZkvcScannerUtil(
        MainActivity activity, BarcodeListener barcodeListener, ModeListener modeListener,
        SharedPreferences preferences
    ) {
        this.activity = activity;
        this.vendorContext = new VendorContext(activity.getApplicationContext());
        this.preferences = preferences;
        this.preferenceListener = (prefs, key) -> {
            if (PREF_HF_ENABLED.equals(key)) {
                activity.runOnUiThread(() -> setHfEnabled(isHfEnabled()));
            }
        };
        this.barcodeListener = barcodeListener;
        this.modeListener = modeListener;
        this.preferences.registerOnSharedPreferenceChangeListener(preferenceListener);
    }

    public boolean isZkvcScannerEnabled() {
        return preferences.getBoolean(Constants.SETTINGS.SCANNER.ZKVC_SCANNER_ENABLED, Constants.SETTINGS_DEFAULT.SCANNER.ZKVC_SCANNER_ENABLED);
    }

    public void preheat() {
        if (!isZkvcScannerEnabled()) return;
        preheatOnly = true;
        try {
            Adapt.init(vendorContext);
            keyManager = Adapt.getKeymanagerInstance();
            if (keyManager != null) {
                keyManager.setKeyHandler(this);
                active = true;
            }
            if (scanner == null) scanner = ScanReader.getScannerInstance();
            if (scanner != null && scanner.open(vendorContext)) {
                scanner.enableBlockScankey(true);
                decodeExecutor.execute(this::initializeBarcode);
            }
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "Unable to preheat ZKVC scanner", e);
        }
    }

    public void activate() {
        if (!isZkvcScannerEnabled()) return;
        if (active && !preheatOnly) return;
        preheatOnly = false;
        if (unavailable) return;
        if (!isHfEnabled() && mode == Mode.HF) mode = Mode.BARCODE;
        try {
            Adapt.init(vendorContext);
            keyManager = Adapt.getKeymanagerInstance();
            registerVendorReceiver(keyManager);
            if (keyManager != null) {
                keyManager.setKeyHandler(this);
                Log.i(TAG, "HY830 key handler registered");
            }
            if (scanner == null) scanner = ScanReader.getScannerInstance();
            Log.i(TAG, "Opening scanner; scanner=" + (scanner == null ? "null" : scanner.getClass().getSimpleName()));
            if (scanner == null || !scanner.open(vendorContext)) {
                closeScanner();
                // RFID-capable models need not have a barcode head.
                active = true;
            } else {
                // Keep the vendor service from scanning on its own; Grocy drives decode() itself.
                scanner.enableBlockScankey(true);
                Intent open = new Intent("com.barcode.scanner.action.OPEN_BARCODE_RFID");
                open.setPackage("com.barcode.scanner");
                activity.sendBroadcast(open);
                active = true;
                if (!scannerReady.get()) decodeExecutor.execute(this::initializeBarcode);
                else decodeExecutor.execute(this::configureUpcA);
            }
            showMode();
        } catch (RuntimeException | LinkageError e) {
            active = false;
            clearKeyHandler();
            unregisterVendorReceiver();
            Log.i(TAG, "ZKVC scanner is not available on this device", e);
            unavailable = true;
            closeScanner();
        }
    }

    public void deactivate() {
        active = false;
        uhfReading = false;
        clearKeyHandler();
        unregisterVendorReceiver();
        closeRfid();
        try {
            if (scanner != null) { stopBarcodeLight(); }
        } catch (RuntimeException | LinkageError e) { Log.w(TAG, "Unable to cancel ZKVC scan", e); }
        try {
            if (scanner != null) scanner.enableBlockScankey(true);
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "Unable to restore ZKVC scan key", e);
        }
        closeScanner();
    }

    private void clearKeyHandler() {
        try {
            if (keyManager != null && getKeyHandler(keyManager) == this) {
                keyManager.setKeyHandler(null);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "Unable to release key handler", e);
        }
    }

    static KerHandler getKeyHandler(KeyManager manager) throws ReflectiveOperationException {
        java.lang.reflect.Field handler = KeyManager.class.getDeclaredField("handler");
        handler.setAccessible(true);
        return (KerHandler) handler.get(manager);
    }

    private void registerVendorReceiver(KeyManager manager) {
        if (manager == null || !manager.getClass().getName().equals(
            "com.hopeland.port.hyh830.HYH830KeyManager"
        )) return;
        try {
            java.lang.reflect.Field receiverField = manager.getClass().getDeclaredField("mReceiver");
            receiverField.setAccessible(true);
            Object receiver = receiverField.get(manager);
            if (receiver != null && !receiverRegistered) {
                // Adapt.init() -> HYH830KeyManager.setContext() owns the registration.
                // Do not register this same receiver again, or every key event is delivered
                // twice (and HY830's key_pressed guard can suppress the second delivery).
                keyReceiver = receiver;
                receiverRegistered = true;
                Log.i(TAG, "HY830 key receiver ready; handler=" + getKeyHandler(manager));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Unable to register HY830 key receiver", e);
        }
    }

    private void unregisterVendorReceiver() {
        if (receiverRegistered) {
            try {
                vendorContext.getBaseContext().unregisterReceiver((BroadcastReceiver) keyReceiver);
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to unregister HY830 key receiver", e);
            }
        }
        receiverRegistered = false;
        vendorContext.hasRegisteredReceiver = false;
        keyReceiver = null;
    }

    public void destroy() {
        preferences.unregisterOnSharedPreferenceChangeListener(preferenceListener);
        deactivate();
        decodeExecutor.shutdown();
    }

    private void closeScanner() {
        scannerReady.set(false);
        try { if (scanner != null) scanner.close(); }
        catch (RuntimeException | LinkageError e) { Log.w(TAG, "Unable to close scanner", e); }
    }

    private void closeRfid() {
        if (uhf != null) {
            try { uhf.Stop(); uhf.CloseConnect(); }
            catch (RuntimeException | LinkageError e) { Log.w(TAG, "Unable to close UHF", e); }
        }
        if (hf != null) {
            try { hf.CloseConnect(); }
            catch (RuntimeException | LinkageError e) { Log.w(TAG, "Unable to close HF", e); }
        }
    }

    public static boolean isTriggerKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_F9 || keyCode == KeyEvent.KEYCODE_BREAK;
    }

    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!active || !isTriggerKey(keyCode)) return false;
        if (preheatOnly) { stopBarcodeLight(); return true; }
        if (event.getRepeatCount() > 0) return true;
        if (mode == Mode.BARCODE) return scanBarcode();
        scanRfid();
        return true;
    }

    private boolean scanBarcode() {
        if (!active || scanner == null) return false;
        Log.i(TAG, "Barcode trigger received; scanner=" + scanner.getClass().getSimpleName());
        triggerHeld.set(true);
        if (scannerReady.get()) {
            if (!decodeInProgress.compareAndSet(false, true)) return true;
        } else {
            scanPending.set(true);
        }
        decodeExecutor.execute(() -> {
            try {
                if (!active || mode != Mode.BARCODE || scanner == null) return;
                long generation = scanGeneration.get();
                if (!scannerReady.get() || !triggerHeld.get()) return;
                byte[] data = scanner.decode();
                if (triggerHeld.get() && generation == scanGeneration.get()) dispatch(decodeBarcode(data), false);
            } catch (RuntimeException | LinkageError e) {
                Log.e(TAG, "ZKVC barcode scan failed", e);
            } finally { decodeInProgress.set(false); }
        });
        return true;
    }

    private void initializeBarcode() {
        configureUpcA();
        releaseCameraPreview();
        Intent cameraState = new Intent("com.barcode.CameraOpenState");
        cameraState.setPackage("com.barcode.reboot");
        cameraState.putExtra("setting_name", "off");
        activity.sendBroadcast(cameraState);
        Intent open = new Intent("com.barcode.scanner.action.OPEN_BARCODE_RFID");
        open.setPackage("com.barcode.scanner");
        activity.sendBroadcast(open);
        android.os.SystemClock.sleep(3000);
        scannerReady.set(true);
        Log.i(TAG, "Barcode engine ready");
        // A key press during warm-up is already queued as a decode() task on this executor.
    }

    private void configureUpcA() {
        try {
            DL2DSoftDecoder decoder = DL2DSoftDecoder.getInstance();
            decoder.open(vendorContext);
            boolean check = decoder.ScanSet("UPCA", "TrsmtChkChar", "1");
            boolean system = decoder.ScanSet("UPCA", "SysData", "1");
            boolean mode = decoder.ScanSet("UPCA", "OnlyData", "0");
            Log.i(TAG, "UPC-A full output: check=" + check + ", system=" + system + ", mode=" + mode);
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "Unable to enable full UPC-A output", e);
        }
    }

    private void startBarcodeScan() {
        if (!triggerHeld.get()) return;
        if (!scannerReady.get()) { if (triggerHeld.get()) scanPending.set(true); return; }
        Intent start = new Intent("com.barcode.scanner.action.START_BARCODE_RFID");
        start.setComponent(new android.content.ComponentName("com.barcode.scanner", "com.barcode.scanner.receiver.MainBroadcastReceiver"));
        start.putExtra("function", 2);
        start.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        android.content.Context base = vendorContext.getBaseContext();
        if (base != null) base.sendBroadcast(start);
        Log.i(TAG, "Barcode scan started via vendor broadcast");
    }

    private void releaseCameraPreview() {
        try {
            java.lang.reflect.Field field = barcodeListener.getClass()
                .getDeclaredField("embeddedFragmentScanner");
            field.setAccessible(true);
            Object embeddedScanner = field.get(barcodeListener);
            if (embeddedScanner != null) {
                embeddedScanner.getClass().getMethod("onPause").invoke(embeddedScanner);
                Log.i(TAG, "Grocy camera preview paused for hardware scan");
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.d(TAG, "No embedded camera preview to pause", e);
        }
    }

    private void stopBarcodeLight() {
        if (scanner == null) return;
        triggerHeld.set(false);
        scanGeneration.incrementAndGet();
        scanPending.set(false);
        decodeInProgress.set(false);
        try {
            java.lang.reflect.Method stopScan = scanner.getClass().getMethod("stopScan");
            stopScan.invoke(scanner);
            Log.i(TAG, "Barcode scan stopped directly");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.d(TAG, "Direct stopScan is not available", e);
        }
        try { scanner.cancel(); } catch (RuntimeException | LinkageError e) { Log.w(TAG, "Unable to cancel barcode decode", e); }
        Intent stop = new Intent("com.barcode.scanner.action.STOP_BARCODE_RFID");
        stop.setComponent(new android.content.ComponentName("com.barcode.scanner", "com.barcode.scanner.receiver.MainBroadcastReceiver"));
        stop.putExtra("function", 2);
        stop.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        android.content.Context base = vendorContext.getBaseContext();
        if (base != null) base.sendBroadcast(stop);
        Log.i(TAG, "Barcode scan stopped via vendor broadcast");
    }

    @Override public boolean keyDownHandle(int key) {
        if (!active) return false;
        if (preheatOnly) {
            if (key == KeyManager.KEY_TRIG || key == KeyManager.KEY_SCAN || key == KeyManager.KEY_R1 || key == KeyManager.KEY_R2) { stopBarcodeLight(); return true; }
            return false;
        }
        Log.i(TAG, "Vendor key down=" + key + ", mode=" + mode);
        if (key == KeyManager.KEY_L1 || key == KeyManager.KEY_L2) {
            activity.runOnUiThread(this::nextMode);
            return true;
        }
        if (key == KeyManager.KEY_TRIG || key == KeyManager.KEY_SCAN
            || key == KeyManager.KEY_R1 || key == KeyManager.KEY_R2) {
            if (mode == Mode.BARCODE) scanBarcode(); else scanRfid();
            return true;
        }
        return false;
    }

    @Override public boolean keyUpHandle(int key) {
        if (active && mode == Mode.BARCODE && (key == KeyManager.KEY_SCAN
            || key == KeyManager.KEY_TRIG || key == KeyManager.KEY_R1
            || key == KeyManager.KEY_R2)) {
            stopBarcodeLight();
            return true;
        }
        if (active && uhfReading && (key == KeyManager.KEY_SCAN
            || key == KeyManager.KEY_TRIG || key == KeyManager.KEY_R1
            || key == KeyManager.KEY_R2)) {
            stopUhf();
            return true;
        }
        return active && (key == KeyManager.KEY_TRIG || key == KeyManager.KEY_L1
            || key == KeyManager.KEY_L2 || key == KeyManager.KEY_SCAN
            || key == KeyManager.KEY_R1 || key == KeyManager.KEY_R2);
    }

    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (active && preheatOnly && isTriggerKey(keyCode)) { stopBarcodeLight(); return true; }
        if (active && mode == Mode.BARCODE && isTriggerKey(keyCode)) { stopBarcodeLight(); return true; }
        if (active && uhfReading && isTriggerKey(keyCode)) { stopUhf(); return true; }
        return active && isTriggerKey(keyCode);
    }

    private void nextMode() {
        if (!active) return;
        stopUhf();
        synchronized (modeLock) {
            Mode[] modes = Mode.values();
            mode = modes[(mode.ordinal() + 1) % modes.length];
            if (!isHfEnabled() && mode == Mode.HF) mode = Mode.BARCODE;
        }
        showMode();
    }

    public boolean isHfEnabled() {
        return preferences.getBoolean(
            PREF_HF_ENABLED, Constants.SETTINGS_DEFAULT.SCANNER.ZKVC_HF_ENABLED
        );
    }

    public void setHfEnabled(boolean enabled) {
        if (!enabled) {
            stopUhf();
            if (hf != null) {
                try { hf.CloseConnect(); } catch (RuntimeException | LinkageError e) {
                    Log.w(TAG, "Unable to close HF", e);
                }
            }
        }
        if (enabled == isHfEnabled()) {
            // SharedPreferences listeners may fire for equal-value writes on some devices.
            if (!enabled && mode == Mode.HF) selectMode(Mode.BARCODE);
            return;
        }
        preferences.edit().putBoolean(PREF_HF_ENABLED, enabled).apply();
        if (!enabled && mode == Mode.HF) selectMode(Mode.BARCODE);
    }

    public void selectMode(Mode selected) {
        if (!active || selected == null || (selected == Mode.HF && !isHfEnabled())) return;
        stopUhf();
        synchronized (modeLock) { mode = selected; }
        showMode();
    }

    public Mode getMode() { return mode; }

    private void showMode() {
        activity.showSnackbar(mode.label, true);
        activity.hapticUtil.click();
        modeListener.onModeChanged(mode, !unavailable);
    }

    private void scanRfid() {
        decodeExecutor.execute(() -> {
            try {
                if (!active) return;
                if (mode == Mode.UHF) {
                    if (uhfReading) { stopUhf(); return; }
                    if (uhf == null) uhf = UHFReader.getUHFInstance();
                    if (uhf.OpenConnect(this)) {
                        // Vendor 6C example: antenna 1, ping-pong inventory; OutPutEPC reports tags.
                        int result = UHFReader._Tag6C.GetEPC(1, 1);
                        if (result == 0) {
                            uhfReading = true;
                            notifyStatus(R.string.zkvc_scanning_uhf);
                        } else {
                            uhfReading = false;
                            uhf.Stop();
                            uhf.CloseConnect();
                            notifyStatus(R.string.zkvc_rfid_error);
                        }
                    } else notifyStatus(R.string.zkvc_uhf_unavailable);
                } else if (mode == Mode.HF) {
                    if (hf == null) hf = HFReader.getHFInstance();
                    if (hf.OpenConnect(this)) {
                        // SDK example: ISO14443A, all supported card types.
                        String uid = hf.GetISO14443ASN("0", "52");
                        if (uid != null && !uid.trim().isEmpty()) {
                            // Some firmware returns UID synchronously instead of OutPutEPC.
                            dispatch(uid, true);
                        }
                    } else notifyStatus(R.string.zkvc_hf_unavailable);
                }
            } catch (RuntimeException | LinkageError e) {
                Log.e(TAG, "ZKVC RFID scan failed", e);
                if (mode == Mode.UHF) {
                    stopUhf();
                    try {
                        if (uhf != null) uhf.CloseConnect();
                    } catch (RuntimeException | LinkageError closeError) {
                        Log.w(TAG, "Unable to close UHF after scan failure", closeError);
                    }
                }
                notifyStatus(R.string.zkvc_rfid_error);
            }
        });
    }

    private void stopUhf() {
        uhfReading = false;
        if (uhf != null) {
            try { uhf.Stop(); } catch (RuntimeException | LinkageError e) { Log.w(TAG, "UHF stop", e); }
        }
    }

    @Override public void OutPutEPC(EPCModel model) {
        if (model == null) return;
        dispatch(model._EPC, true);
    }

    private void vibrateScanFeedback() {
        try {
            android.os.Vibrator vibrator = (android.os.Vibrator) activity.getSystemService(android.content.Context.VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) return;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(80, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(80);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to vibrate for scan result", e);
        }
    }

    private void dispatch(String value, boolean rfid) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (rfid && normalized.equals(lastRfidValue) && now - lastRfidTime < 1200) return;
        if (rfid) { lastRfidValue = normalized; lastRfidTime = now; }
        activity.runOnUiThread(() -> {
            if (!active || (rfid && mode == Mode.BARCODE)) return;
            vibrateScanFeedback();
            activity.showSnackbar(
                activity.getString(R.string.zkvc_scan_received, activity.getString(mode.label), normalized),
                false
            );
            Log.i(TAG, "Delivering scan result: " + normalized);
            barcodeListener.onBarcodeRecognized(normalized, new byte[0]);
        });
    }

    private void notifyStatus(@StringRes int message) {
        activity.runOnUiThread(() -> { if (active) activity.showSnackbar(message, false); });
    }

    static String decodeBarcode(byte[] data) {
        if (data == null) return "";
        String value = new String(data, StandardCharsets.UTF_8).trim();
        if (value.indexOf('\ufffd') >= 0) value = new String(data, GBK).trim();
        return value;
    }

    public interface BarcodeListener { void onBarcodeRecognized(String barcode, byte[] barcodeBytes); }

    /** The legacy SDK uses two-argument receiver registration, which needs a flag on Android 13+. */
    private static class VendorContext extends ContextWrapper {
        private final Context base;
        private boolean hasRegisteredReceiver;

        VendorContext(Context base) { super(base); this.base = base; }

        @Override public Context getBaseContext() { return base; }

        @Override
        @SuppressLint("UnspecifiedRegisterReceiverFlag")
        public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) {
            Intent result;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // These vendor broadcasts originate from the system scanner/RFID services.
                result = base.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                result = base.registerReceiver(receiver, filter);
            }
            hasRegisteredReceiver = true;
            return result;
        }
    }
}
