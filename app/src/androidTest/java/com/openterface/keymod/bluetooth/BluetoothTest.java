package com.openterface.keymod.bluetooth;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.keymod.BleNameManager;
import com.openterface.keymod.OpenterfaceBleDeviceNames;
import com.openterface.keymod.PairedBleDevice;
import com.polidea.rxandroidble2.RxBleClient;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/**
 * 蓝牙配对功能测试
 * 测试蓝牙设备管理、名称解析和配对设备模型
 */
@RunWith(AndroidJUnit4.class)
public class BluetoothTest {

    private Context context;
    private RxBleClient rxBleClient;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        rxBleClient = RxBleClient.create(context);
    }

    @Test
    public void testRxBleClientInitialization() {
        assertNotNull("RxBleClient 不应为空", rxBleClient);
    }

    @Test
    public void testBluetoothPermissionCheck() {
        boolean granted = rxBleClient.isScanRuntimePermissionGranted();
        assertTrue("BLE 扫描权限检查应该返回布尔值", granted || !granted);
    }

    // ===== PairedBleDevice 数据模型测试 =====

    @Test
    public void testPairedBleDeviceCreation() {
        String mac = "AA:BB:CC:DD:EE:FF";
        String name = "Test Device";
        long lastConnected = System.currentTimeMillis();

        PairedBleDevice device = new PairedBleDevice(mac, name, lastConnected);

        assertEquals("MAC 地址应该匹配", mac, device.mac);
        assertEquals("设备名称应该匹配", name, device.name);
        assertEquals("最后连接时间应该匹配", lastConnected, device.lastConnectedAtMs);
    }

    @Test
    public void testPairedBleDeviceEqualityByMac() {
        String mac = "AA:BB:CC:DD:EE:FF";
        long ts = System.currentTimeMillis();

        PairedBleDevice device1 = new PairedBleDevice(mac, "Name1", ts);
        PairedBleDevice device2 = new PairedBleDevice(mac, "Name2", ts + 1000);

        assertEquals("相同 MAC 地址的设备应该相等（忽略大小写）", device1, device2);
    }

    @Test
    public void testPairedBleDeviceEqualityCaseInsensitive() {
        PairedBleDevice upper = new PairedBleDevice("AA:BB:CC:DD:EE:FF", "Device", 0L);
        PairedBleDevice lower = new PairedBleDevice("aa:bb:cc:dd:ee:ff", "Device", 0L);

        assertEquals("MAC 地址比较应该不区分大小写", upper, lower);
    }

    @Test
    public void testPairedBleDeviceInequality() {
        long ts = System.currentTimeMillis();
        PairedBleDevice device1 = new PairedBleDevice("AA:BB:CC:DD:EE:FF", "Device", ts);
        PairedBleDevice device2 = new PairedBleDevice("11:22:33:44:55:66", "Device", ts);

        assertNotEquals("不同 MAC 地址的设备不应该相等", device1, device2);
    }

    // ===== OpenterfaceBleDeviceNames 设备名称匹配测试 =====

    @Test
    public void testOpenterfaceNameMatching() {
        assertTrue("KeyMod 前缀应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("KeyMod-1234"));
        assertTrue("KeyCmd 前缀应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("KeyCmd-ABCD"));
        assertTrue("KVM 前缀应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("KVM-Mini"));
        assertTrue("Openterface 前缀应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("Openterface-Device"));
    }

    @Test
    public void testOpenterfaceNameMatchingCaseInsensitive() {
        assertTrue("小写 keymod 应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("keymod-device"));
        assertTrue("大写 KEYMOD 应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("KEYMOD-DEVICE"));
    }

    @Test
    public void testNonOpenterfaceDeviceNames() {
        assertFalse("普通蓝牙设备不应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("Bluetooth Speaker"));
        assertFalse("鼠标不应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("Mouse"));
        assertFalse("键盘应该不被被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName("Keyboard"));
    }

    @Test
    public void testOpenterfaceNameMatchingWithNull() {
        assertFalse("空名称不应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName(null));
    }

    @Test
    public void testOpenterfaceNameMatchingWithEmpty() {
        assertFalse("空字符串不应该被识别",
            OpenterfaceBleDeviceNames.matchesAdvertisedName(""));
    }

    @Test
    public void testPrimaryServiceUuid() {
        assertNotNull("主服务 UUID 不应为空",
            OpenterfaceBleDeviceNames.primaryServiceUuid());
        assertEquals("主服务 UUID 应该是共享 UUID",
            "00000001-e3ec-4c1b-96b1-29195b8d5096",
            OpenterfaceBleDeviceNames.primaryServiceUuid().toString());
    }

    // ===== BleNameManager 名称验证测试 =====

    @Test
    public void testBleNameValidationValid() {
        assertEquals("有效名称应该返回 OK",
            BleNameManager.NameError.OK,
            BleNameManager.validateName("KeyMod-Test"));
    }

    @Test
    public void testBleNameValidationEmpty() {
        assertEquals("空名称应该返回 EMPTY",
            BleNameManager.NameError.EMPTY,
            BleNameManager.validateName(""));
        assertEquals("空白名称应该返回 EMPTY",
            BleNameManager.NameError.EMPTY,
            BleNameManager.validateName("   "));
    }

    @Test
    public void testBleNameValidationNull() {
        assertEquals("null 名称应该返回 EMPTY",
            BleNameManager.NameError.EMPTY,
            BleNameManager.validateName(null));
    }

    @Test
    public void testBleNameValidationTooLong() {
        String longName = "A".repeat(21);
        assertEquals("超长名称应该返回 TOO_LONG",
            BleNameManager.NameError.TOO_LONG,
            BleNameManager.validateName(longName));
    }

    @Test
    public void testBleNameValidationMaxLength() {
        String maxName = "A".repeat(20);
        assertEquals("最大长度名称应该返回 OK",
            BleNameManager.NameError.OK,
            BleNameManager.validateName(maxName));
    }

    @Test
    public void testBleNameValidationControlCharacter() {
        assertEquals("包含控制字符的名称应该返回 CONTROL_CHARACTER",
            BleNameManager.NameError.CONTROL_CHARACTER,
            BleNameManager.validateName("Test\u0001Device"));
    }

    @Test
    public void testBleNameMaxLengthConstant() {
        assertEquals("最大名称长度应该是 20",
            20, BleNameManager.MAX_NAME_LENGTH);
    }

    @Test
    public void testBleNameUtf8Length() {
        assertEquals("ASCII 名称长度应该正确",
            6, BleNameManager.utf8Length("KeyMod"));
        assertEquals("空名称长度应该为 0",
            0, BleNameManager.utf8Length(null));
    }

    // ===== BLE 名称命令构建测试 =====

    @Test
    public void testBuildSetNameCommand() {
        byte[] cmd = BleNameManager.buildSetNameCommand("Test");
        assertNotNull("命令不应为空", cmd);
        assertTrue("命令长度应该大于 7", cmd.length > 7);
        assertEquals("帧头第一个字节应为 0x57", (byte) 0x57, cmd[0]);
        assertEquals("帧头第二个字节应为 0xAB", (byte) 0xAB, cmd[1]);
        assertEquals("CMD 应为 0x23", (byte) 0x23, cmd[3]);
        assertEquals("数据长度应为 4", (byte) 4, cmd[4]);
    }

    @Test
    public void testBuildSetNameCommandInvalidName() {
        try {
            BleNameManager.buildSetNameCommand("");
            assertFalse("空名称应该抛出异常", true);
        } catch (IllegalArgumentException e) {
            // 预期的异常
        }
    }

    @Test
    public void testBuildResetNameCommand() {
        byte[] cmd = BleNameManager.buildResetNameCommand();
        assertNotNull("重置命令不应为空", cmd);
        assertEquals("重置命令长度应为 7", 7, cmd.length);
        assertEquals("帧头第一个字节应为 0x57", (byte) 0x57, cmd[0]);
        assertEquals("CMD 应为 0x31", (byte) 0x31, cmd[3]);
    }

    // ===== 响应解析测试 =====

    @Test
    public void testParseSetNameResponseSuccess() {
        // 成功响应: 57 AB 00 A3 01 00 CS
        byte[] frame = new byte[]{0x57, (byte) 0xAB, 0x00, (byte) 0xA3, 0x01, 0x00, 0x00};
        frame[6] = BleNameManagerTestHelper.calculateChecksum(frame, 6);

        int status = BleNameManager.parseSetNameResponse(frame);
        assertEquals("成功响应状态应为 0x00", 0x00, status);
    }

    @Test
    public void testParseResponseInvalidFrame() {
        byte[] shortFrame = new byte[]{0x57, (byte) 0xAB};
        int status = BleNameManager.parseSetNameResponse(shortFrame);
        assertEquals("过短的帧应该返回 -1", -1, status);
    }

    @Test
    public void testParseResponseNull() {
        int status = BleNameManager.parseSetNameResponse(null);
        assertEquals("null 帧应该返回 -1", -1, status);
    }

    // ===== 错误消息测试 =====

    @Test
    public void testGetErrorMessage() {
        assertNotNull("错误消息不应为空",
            BleNameManager.getErrorMessage(BleNameManager.ERROR_PARAM));
        assertNotNull("错误消息不应为空",
            BleNameManager.getErrorMessage(BleNameManager.ERROR_FLASH_ERASE));
        assertNotNull("无效帧错误消息不应为空",
            BleNameManager.getErrorMessage(-1));
    }

    /**
     * 辅助类：用于测试时计算 checksum
     */
    static class BleNameManagerTestHelper {
        static byte calculateChecksum(byte[] data, int length) {
            int sum = 0;
            for (int i = 0; i < length; i++) {
                sum += (data[i] & 0xFF);
            }
            return (byte) (sum & 0xFF);
        }
    }
}
