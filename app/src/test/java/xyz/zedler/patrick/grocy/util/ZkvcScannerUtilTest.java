package xyz.zedler.patrick.grocy.util;

import static org.junit.Assert.assertEquals;

import com.port.KeyManager;

import android.view.KeyEvent;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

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
    public void acceptsOnlySdkTriggerKeys() {
        assertEquals(true, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_F9));
        assertEquals(true, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_BREAK));
        assertEquals(false, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_ENTER));
    }
}
