package xyz.zedler.patrick.grocy.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.SharedPreferences;

import com.pda.rfid.hf.HF;
import com.pda.rfid.uhf.Tag6C;
import com.pda.rfid.uhf.UHF;
import com.pda.rfid.uhf.UHFReader;
import com.pda.scanner.Scanner;
import com.port.KerHandler;

import xyz.zedler.patrick.grocy.Constants;
import xyz.zedler.patrick.grocy.activity.MainActivity;
import xyz.zedler.patrick.grocy.util.HapticUtil;

import com.port.KeyManager;

import android.view.KeyEvent;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;

public class ZkvcScannerUtilTest {
    @Test
    public void decodeBarcodeHandlesNullAndEmptyValues() {
        assertEquals("", ZkvcScannerUtil.decodeBarcode(null));
        assertEquals("", ZkvcScannerUtil.decodeBarcode(new byte[0]));
        assertEquals("", ZkvcScannerUtil.decodeBarcode(new byte[]{' ', '\n'}));
    }

    @Test
    public void decodeBarcodeReadsUtf8() {
        byte[] value = "5901234123457".getBytes(StandardCharsets.UTF_8);
        assertEquals("5901234123457", ZkvcScannerUtil.decodeBarcode(value));
    }

    @Test
    public void decodeBarcodeFallsBackToGbk() throws Exception {
        byte[] value = "测试-123".getBytes(Charset.forName("GBK"));
        assertEquals("测试-123", ZkvcScannerUtil.decodeBarcode(value));
    }

    @Test
    public void exposesDocumentedVendorPhysicalKeyConstants() {
        assertEquals(12, KeyManager.KEY_TRIG);
        assertEquals(11, KeyManager.KEY_SCAN);
        assertEquals(21, KeyManager.KEY_L1);
        assertEquals(31, KeyManager.KEY_R1);
    }

    @Test
    public void exposesThreeDistinctModes() {
        assertEquals(3, ZkvcScannerUtil.Mode.values().length);
        assertEquals(ZkvcScannerUtil.Mode.BARCODE, ZkvcScannerUtil.Mode.values()[0]);
        assertEquals(ZkvcScannerUtil.Mode.UHF, ZkvcScannerUtil.Mode.values()[1]);
        assertEquals(ZkvcScannerUtil.Mode.HF, ZkvcScannerUtil.Mode.values()[2]);
    }

    @Test
    public void hfIsDisabledByDefault() {
        SharedPreferences preferences = mock(SharedPreferences.class);
        when(preferences.getBoolean(
            Constants.SETTINGS.SCANNER.ZKVC_HF_ENABLED,
            Constants.SETTINGS_DEFAULT.SCANNER.ZKVC_HF_ENABLED
        )).thenReturn(Constants.SETTINGS_DEFAULT.SCANNER.ZKVC_HF_ENABLED);
        ZkvcScannerUtil scanner = new ZkvcScannerUtil(
            mock(MainActivity.class), mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        assertFalse(scanner.isHfEnabled());
    }

    @Test
    public void disablingHfClosesReaderAndReturnsToBarcode() throws Exception {
        SharedPreferences preferences = mock(SharedPreferences.class);
        SharedPreferences.Editor editor = mock(SharedPreferences.Editor.class);
        when(preferences.edit()).thenReturn(editor);
        when(editor.putBoolean(Constants.SETTINGS.SCANNER.ZKVC_HF_ENABLED, false)).thenReturn(editor);
        HF hf = mock(HF.class);
        when(preferences.getBoolean(
            Constants.SETTINGS.SCANNER.ZKVC_HF_ENABLED,
            Constants.SETTINGS_DEFAULT.SCANNER.ZKVC_HF_ENABLED
        )).thenReturn(true, false);
        MainActivity activity = mock(MainActivity.class);
        activity.hapticUtil = mock(HapticUtil.class);
        ZkvcScannerUtil scanner = new ZkvcScannerUtil(
            activity, mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        java.lang.reflect.Field active = ZkvcScannerUtil.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(scanner, true);
        java.lang.reflect.Field mode = ZkvcScannerUtil.class.getDeclaredField("mode");
        mode.setAccessible(true);
        mode.set(scanner, ZkvcScannerUtil.Mode.HF);
        java.lang.reflect.Field reader = ZkvcScannerUtil.class.getDeclaredField("hf");
        reader.setAccessible(true);
        reader.set(scanner, hf);
        scanner.setHfEnabled(false);
        verify(hf).CloseConnect();
        verify(editor).putBoolean(Constants.SETTINGS.SCANNER.ZKVC_HF_ENABLED, false);
        verify(editor).apply();
        assertEquals(ZkvcScannerUtil.Mode.BARCODE, scanner.getMode());
    }

    @Test
    public void listenerClosesHfWhenPreferenceAlreadyReadsFalse() throws Exception {
        SharedPreferences preferences = mock(SharedPreferences.class);
        HF hf = mock(HF.class);
        when(preferences.getBoolean(
            Constants.SETTINGS.SCANNER.ZKVC_HF_ENABLED,
            Constants.SETTINGS_DEFAULT.SCANNER.ZKVC_HF_ENABLED
        )).thenReturn(false);
        MainActivity activity = mock(MainActivity.class);
        activity.hapticUtil = mock(HapticUtil.class);
        ZkvcScannerUtil scanner = new ZkvcScannerUtil(
            activity, mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        java.lang.reflect.Field active = ZkvcScannerUtil.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(scanner, true);
        java.lang.reflect.Field mode = ZkvcScannerUtil.class.getDeclaredField("mode");
        mode.setAccessible(true);
        mode.set(scanner, ZkvcScannerUtil.Mode.HF);
        java.lang.reflect.Field reader = ZkvcScannerUtil.class.getDeclaredField("hf");
        reader.setAccessible(true);
        reader.set(scanner, hf);
        scanner.setHfEnabled(false);
        verify(hf).CloseConnect();
        verify(preferences, never()).edit();
        assertEquals(ZkvcScannerUtil.Mode.BARCODE, scanner.getMode());
    }

    @Test
    public void equalHfPreferenceDoesNotRecursivelyRewrite() {
        SharedPreferences preferences = mock(SharedPreferences.class);
        when(preferences.getBoolean(
            Constants.SETTINGS.SCANNER.ZKVC_HF_ENABLED,
            Constants.SETTINGS_DEFAULT.SCANNER.ZKVC_HF_ENABLED
        )).thenReturn(false);
        ZkvcScannerUtil scanner = new ZkvcScannerUtil(
            mock(MainActivity.class), mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        scanner.setHfEnabled(false);
        verify(preferences, never()).edit();
    }

    @Test
    public void barcodeTriggerStartsLightAndKeyReleaseStopsIt() throws Exception {
        SharedPreferences preferences = mock(SharedPreferences.class);
        ScannerWithLight scannerDevice = mock(ScannerWithLight.class);
        MainActivity activity = mock(MainActivity.class);
        activity.hapticUtil = mock(HapticUtil.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(activity).runOnUiThread(org.mockito.ArgumentMatchers.any());
        ZkvcScannerUtil scanner = new ZkvcScannerUtil(
            activity, mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        java.lang.reflect.Field active = ZkvcScannerUtil.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(scanner, true);
        java.lang.reflect.Field device = ZkvcScannerUtil.class.getDeclaredField("scanner");
        device.setAccessible(true);
        device.set(scanner, scannerDevice);
        setScannerReady(scanner, true);
        when(scannerDevice.decode()).thenReturn("123456".getBytes(StandardCharsets.UTF_8));
        org.junit.Assert.assertTrue(scanner.keyDownHandle(KeyManager.KEY_SCAN));
        verify(scannerDevice, org.mockito.Mockito.timeout(1000)).decode();
        verify(scannerDevice, org.mockito.Mockito.timeout(1000)).decode();
        scanner.keyUpHandle(KeyManager.KEY_SCAN);
        org.mockito.InOrder stopOrder = org.mockito.Mockito.inOrder(scannerDevice);
        stopOrder.verify(scannerDevice).stopScan();
        stopOrder.verify(scannerDevice).cancel();
    }

    @Test
    public void oldFragmentDoesNotClearNextFragmentHandler() throws Exception {
        SharedPreferences preferences = mock(SharedPreferences.class);
        KeyManager manager = mock(KeyManager.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            java.lang.reflect.Field handler = KeyManager.class.getDeclaredField("handler");
            handler.setAccessible(true);
            handler.set(manager, invocation.getArgument(0));
            return true;
        }).when(manager).setKeyHandler(org.mockito.ArgumentMatchers.any());
        ZkvcScannerUtil oldScanner = new ZkvcScannerUtil(
            mock(MainActivity.class), mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        ZkvcScannerUtil newScanner = new ZkvcScannerUtil(
            mock(MainActivity.class), mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        java.lang.reflect.Field keyManager = ZkvcScannerUtil.class.getDeclaredField("keyManager");
        keyManager.setAccessible(true);
        keyManager.set(oldScanner, manager);
        manager.setKeyHandler(newScanner);
        assertEquals(newScanner, ZkvcScannerUtil.getKeyHandler(manager));
        oldScanner.deactivate();
        verify(manager, never()).setKeyHandler(null);
        manager.setKeyHandler(oldScanner);
        oldScanner.deactivate();
        verify(manager).setKeyHandler(null);
    }

    @Test
    public void uhfStartsInventoryAfterOpenConnect() throws Exception {
        SharedPreferences preferences = mock(SharedPreferences.class);
        UHF uhf = mock(UHF.class);
        Tag6C tag6c = mock(Tag6C.class);
        UHFReader._Tag6C = tag6c;
        when(uhf.OpenConnect(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        when(tag6c.GetEPC(1, 1)).thenReturn(0);
        MainActivity activity = mock(MainActivity.class);
        activity.hapticUtil = mock(HapticUtil.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(activity).runOnUiThread(org.mockito.ArgumentMatchers.any());
        ZkvcScannerUtil scanner = new ZkvcScannerUtil(
            activity, mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        java.lang.reflect.Field active = ZkvcScannerUtil.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(scanner, true);
        java.lang.reflect.Field mode = ZkvcScannerUtil.class.getDeclaredField("mode");
        mode.setAccessible(true);
        mode.set(scanner, ZkvcScannerUtil.Mode.UHF);
        java.lang.reflect.Field reader = ZkvcScannerUtil.class.getDeclaredField("uhf");
        reader.setAccessible(true);
        reader.set(scanner, uhf);
        scanner.keyDownHandle(KeyManager.KEY_SCAN);
        verify(activity, org.mockito.Mockito.timeout(1000).atLeastOnce())
            .runOnUiThread(org.mockito.ArgumentMatchers.any());
        verify(tag6c, org.mockito.Mockito.timeout(1000)).GetEPC(1, 1);
        verify(uhf).OpenConnect(scanner);
    }

    public abstract static class ScannerWithLight extends Scanner {
        public abstract void startScan();
        public abstract void stopScan();
    }

    @Test
    public void vendorReceiverRegistersOnlyOncePerActivation() throws Exception {
        Context context = mock(Context.class);
        MainActivity activity = mock(MainActivity.class);
        when(activity.getApplicationContext()).thenReturn(context);
        ZkvcScannerUtil scanner = new ZkvcScannerUtil(
            activity, mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), mock(SharedPreferences.class)
        );
        com.hopeland.port.hyh830.HYH830KeyManager manager =
            new com.hopeland.port.hyh830.HYH830KeyManager();
        BroadcastReceiver receiver = mock(BroadcastReceiver.class);
        java.lang.reflect.Field receiverField = manager.getClass().getDeclaredField("mReceiver");
        receiverField.setAccessible(true);
        receiverField.set(manager, receiver);
        java.lang.reflect.Method register = ZkvcScannerUtil.class.getDeclaredMethod(
            "registerVendorReceiver", KeyManager.class
        );
        register.setAccessible(true);
        java.lang.reflect.Method unregister = ZkvcScannerUtil.class.getDeclaredMethod(
            "unregisterVendorReceiver"
        );
        unregister.setAccessible(true);
        register.invoke(scanner, manager);
        unregister.invoke(scanner);
        register.invoke(scanner, manager);
        verify(context, never()).registerReceiver(
            org.mockito.ArgumentMatchers.eq(receiver), org.mockito.ArgumentMatchers.any(IntentFilter.class)
        );
        verify(context).unregisterReceiver(receiver);
    }

    @Test
    public void acceptsOnlySdkTriggerKeys() {
        assertEquals(true, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_F9));
        assertEquals(true, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_BREAK));
        assertEquals(false, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_ENTER));
    }

    private static void setScannerReady(ZkvcScannerUtil util, boolean ready) throws Exception {
        Field field = ZkvcScannerUtil.class.getDeclaredField("scannerReady");
        field.setAccessible(true);
        AtomicBoolean value = (AtomicBoolean) field.get(util);
        value.set(ready);
    }

    private static ZkvcScannerUtil activeScanner(MainActivity activity, Scanner scanner)
        throws Exception {
        SharedPreferences preferences = mock(SharedPreferences.class);
        ZkvcScannerUtil util = new ZkvcScannerUtil(
            activity, mock(ZkvcScannerUtil.BarcodeListener.class),
            mock(ZkvcScannerUtil.ModeListener.class), preferences
        );
        Field active = ZkvcScannerUtil.class.getDeclaredField("active");
        active.setAccessible(true);
        active.setBoolean(util, true);
        Field reader = ZkvcScannerUtil.class.getDeclaredField("scanner");
        reader.setAccessible(true);
        reader.set(util, scanner);
        return util;
    }

    @Test
    public void preheatOnlyKeyPressStopsWithoutStartingDecode() throws Exception {
        Scanner reader = mock(Scanner.class);
        ZkvcScannerUtil util = activeScanner(mock(MainActivity.class), reader);
        Field preheatOnly = ZkvcScannerUtil.class.getDeclaredField("preheatOnly");
        preheatOnly.setAccessible(true);
        preheatOnly.setBoolean(util, true);
        org.junit.Assert.assertTrue(util.keyDownHandle(KeyManager.KEY_SCAN));
        verify(reader).cancel();
        verify(reader, never()).decode();
    }

    @Test
    public void rfidTriggerAndScanKeyDecodeBarcode() throws Exception {
        Scanner reader = mock(Scanner.class);
        when(reader.decode()).thenReturn("123".getBytes(StandardCharsets.UTF_8));
        MainActivity activity = mock(MainActivity.class);
        activity.hapticUtil = mock(HapticUtil.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(activity).runOnUiThread(org.mockito.ArgumentMatchers.any());
        ZkvcScannerUtil util = activeScanner(activity, reader);
        setScannerReady(util, true);

        util.keyDownHandle(KeyManager.KEY_TRIG);
        verify(reader, org.mockito.Mockito.timeout(1000)).decode();
        util.keyUpHandle(KeyManager.KEY_TRIG);
        util.keyDownHandle(KeyManager.KEY_SCAN);

        verify(reader, org.mockito.Mockito.timeout(1000).times(2)).decode();
    }

    @Test
    public void leftKeyChangesModeWithoutStartingBarcodeDecode() throws Exception {
        Scanner reader = mock(Scanner.class);
        MainActivity activity = mock(MainActivity.class);
        activity.hapticUtil = mock(HapticUtil.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(activity).runOnUiThread(org.mockito.ArgumentMatchers.any());
        ZkvcScannerUtil util = activeScanner(activity, reader);

        util.keyDownHandle(KeyManager.KEY_L1);

        assertEquals(ZkvcScannerUtil.Mode.UHF, util.getMode());
        verify(reader, never()).decode();
    }

    @Test
    public void deactivateRestoresVendorScanKeyBeforeClosing() throws Exception {
        Scanner reader = mock(Scanner.class);
        ZkvcScannerUtil util = activeScanner(mock(MainActivity.class), reader);

        util.deactivate();

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(reader);
        order.verify(reader).cancel();
        order.verify(reader).enableBlockScankey(true);
        order.verify(reader).close();
    }

    @Test
    public void failedUhfInventoryStopsAndClosesReader() throws Exception {
        UHF reader = mock(UHF.class);
        Tag6C tag6c = mock(Tag6C.class);
        UHFReader._Tag6C = tag6c;
        when(reader.OpenConnect(org.mockito.ArgumentMatchers.any())).thenReturn(true);
        when(tag6c.GetEPC(1, 1)).thenReturn(1);
        MainActivity activity = mock(MainActivity.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(activity).runOnUiThread(org.mockito.ArgumentMatchers.any());
        ZkvcScannerUtil util = activeScanner(activity, mock(Scanner.class));
        Field mode = ZkvcScannerUtil.class.getDeclaredField("mode");
        mode.setAccessible(true);
        mode.set(util, ZkvcScannerUtil.Mode.UHF);
        Field uhf = ZkvcScannerUtil.class.getDeclaredField("uhf");
        uhf.setAccessible(true);
        uhf.set(util, reader);

        util.keyDownHandle(KeyManager.KEY_TRIG);

        verify(tag6c, org.mockito.Mockito.timeout(1000)).GetEPC(1, 1);
        verify(reader, org.mockito.Mockito.timeout(1000)).Stop();
        verify(reader, org.mockito.Mockito.timeout(1000)).CloseConnect();
    }

    @Test
    public void uhfStartExceptionStopsAndClosesReader() throws Exception {
        UHF reader = mock(UHF.class);
        when(reader.OpenConnect(org.mockito.ArgumentMatchers.any())).thenThrow(
            new RuntimeException("failure")
        );
        MainActivity activity = mock(MainActivity.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            invocation.<Runnable>getArgument(0).run();
            return null;
        }).when(activity).runOnUiThread(org.mockito.ArgumentMatchers.any());
        ZkvcScannerUtil util = activeScanner(activity, mock(Scanner.class));
        Field mode = ZkvcScannerUtil.class.getDeclaredField("mode");
        mode.setAccessible(true);
        mode.set(util, ZkvcScannerUtil.Mode.UHF);
        Field uhf = ZkvcScannerUtil.class.getDeclaredField("uhf");
        uhf.setAccessible(true);
        uhf.set(util, reader);

        util.keyDownHandle(KeyManager.KEY_TRIG);

        verify(reader, org.mockito.Mockito.timeout(1000)).Stop();
        verify(reader, org.mockito.Mockito.timeout(1000)).CloseConnect();
    }
}
