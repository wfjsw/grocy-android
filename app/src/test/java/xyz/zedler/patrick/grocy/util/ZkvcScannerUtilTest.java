package xyz.zedler.patrick.grocy.util;

import static org.junit.Assert.assertEquals;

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
    public void acceptsOnlySdkTriggerKeys() {
        assertEquals(true, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_F9));
        assertEquals(true, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_BREAK));
        assertEquals(false, ZkvcScannerUtil.isTriggerKey(KeyEvent.KEYCODE_ENTER));
    }
}
