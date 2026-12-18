package xyz.zedler.patrick.grocy.util;

import android.app.Activity;
import android.util.Log;
import android.view.KeyEvent;

import com.pda.scanner.ScanReader;
import com.pda.scanner.Scanner;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Barcode support for ZKVC/Hopeland handhelds using the vendor's v3.45 SDK. */
public class ZkvcScannerUtil {
    private static final String TAG = ZkvcScannerUtil.class.getSimpleName();
    private static final Charset GBK = Charset.forName("GBK");

    private final Activity activity;
    private final BarcodeListener barcodeListener;
    private final ExecutorService decodeExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean decodeInProgress = new AtomicBoolean(false);

    private Scanner scanner;
    private boolean active;
    private boolean unavailable;

    public ZkvcScannerUtil(Activity activity, BarcodeListener barcodeListener) {
        this.activity = activity;
        this.barcodeListener = barcodeListener;
    }

    public void activate() {
        if (active || unavailable) {
            return;
        }
        try {
            if (scanner == null) {
                scanner = ScanReader.getScannerInstance();
            }
            if (scanner == null || !scanner.open(activity.getApplicationContext())) {
                closeScanner();
                return;
            }
            scanner.enableBlockScankey(false);
            active = true;
        } catch (RuntimeException | LinkageError e) {
            // Devices without the vendor platform (including x86 emulators) have no native SDK.
            Log.i(TAG, "ZKVC scanner is not available on this device", e);
            unavailable = true;
            closeScanner();
        }
    }

    public void deactivate() {
        active = false;
        try {
            if (scanner != null) {
                scanner.cancel();
            }
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "Unable to cancel ZKVC scan", e);
        }
        closeScanner();
    }

    public void destroy() {
        deactivate();
        decodeExecutor.shutdown();
    }

    private void closeScanner() {
        try {
            if (scanner != null) {
                scanner.close();
            }
        } catch (RuntimeException | LinkageError e) {
            Log.w(TAG, "Unable to close ZKVC scanner", e);
        }
    }

    public static boolean isTriggerKey(int keyCode) {
        // Key codes documented by the SDK: F9 on HY820, Break on HY830/ZKV830.
        return keyCode == KeyEvent.KEYCODE_F9 || keyCode == KeyEvent.KEYCODE_BREAK;
    }

    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!active || !isTriggerKey(keyCode)) {
            return false;
        }
        if (event.getRepeatCount() > 0 || !decodeInProgress.compareAndSet(false, true)) {
            return true;
        }
        decodeExecutor.execute(() -> {
            try {
                if (!active) {
                    return;
                }
                Scanner activeScanner = scanner;
                byte[] data = activeScanner.decode();
                String barcode = decodeBarcode(data);
                if (!barcode.isEmpty()) {
                    activity.runOnUiThread(() -> {
                        if (active) {
                            barcodeListener.onBarcodeRecognized(barcode, data);
                        }
                    });
                }
            } catch (RuntimeException | LinkageError e) {
                Log.e(TAG, "ZKVC barcode scan failed", e);
            } finally {
                decodeInProgress.set(false);
            }
        });
        return true;
    }

    static String decodeBarcode(byte[] data) {
        if (data == null) {
            return "";
        }
        String value = new String(data, StandardCharsets.UTF_8).trim();
        if (value.indexOf('\ufffd') >= 0) {
            value = new String(data, GBK).trim();
        }
        return value;
    }

    public interface BarcodeListener {
        void onBarcodeRecognized(String barcode, byte[] barcodeBytes);
    }
}
