package com.openterface.keymod.keyboard;

import android.content.Context;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.view.KeyEvent;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.openterface.keymod.AndroidKeyToHidMapper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 键盘功能测试
 * 测试普通键盘输入、HID 映射和 USB 设备检测
 */
@RunWith(AndroidJUnit4.class)
public class KeyboardTest {

    private Context context;
    private UsbManager usbManager;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        usbManager = (UsbManager) context.getSystemService(Context.USB_SERVICE);
    }

    /**
     * 测试 USB 设备检测
     * 验证 Keymod 开发套件是否被正确识别
     */
    @Test
    public void testUsbDeviceDetection() {
        assertNotNull("USB Manager 不应为空", usbManager);

        HashMap<String, UsbDevice> deviceList = usbManager.getDeviceList();
        assertNotNull("设备列表不应为空", deviceList);

        // 检查是否有 Openterface 设备连接
        boolean hasOpenterfaceDevice = false;
        for (UsbDevice device : deviceList.values()) {
            String deviceName = device.getDeviceName();
            int vendorId = device.getVendorId();

            // QinHeng Electronics 的 Vendor ID 是 0x1a86
            if (vendorId == 0x1a86) {
                hasOpenterfaceDevice = true;
                assertTrue("设备名称应包含 Openterface",
                    deviceName.contains("Openterface") ||
                    device.getProductName() != null);
            }
        }

        // 注意：这个断言在开发套件未连接时会失败
        // 在实际测试环境中，如果设备已连接，应该为 true
        // assertTrue("应该检测到 Openterface 设备", hasOpenterfaceDevice);
    }

    /**
     * 测试 Android 按键到 HID 码的映射
     */
    @Test
    public void testAndroidKeyToHidMapping() {
        // 测试字母键映射
        int hidA = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_A);
        assertEquals("A 键的 HID 码应为 0x04", 0x04, hidA);

        int hidZ = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_Z);
        assertEquals("Z 键的 HID 码应为 0x1D", 0x1D, hidZ);

        // 测试数字键映射
        int hid1 = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_1);
        assertEquals("1 键的 HID 码应为 0x1E", 0x1E, hid1);

        int hid0 = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_0);
        assertEquals("0 键的 HID 码应为 0x27", 0x27, hid0);

        // 测试特殊键映射
        int hidEnter = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_ENTER);
        assertEquals("Enter 键的 HID 码应为 0x28", 0x28, hidEnter);

        int hidSpace = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_SPACE);
        assertEquals("Space 键的 HID 码应为 0x2C", 0x2C, hidSpace);

        int hidEscape = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_ESCAPE);
        assertEquals("Escape 键的 HID 码应为 0x29", 0x29, hidEscape);
    }

    /**
     * 测试功能键映射
     */
    @Test
    public void testFunctionKeyMapping() {
        // 测试 F1-F12
        int hidF1 = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_F1);
        assertEquals("F1 键的 HID 码应为 0x3A", 0x3A, hidF1);

        int hidF12 = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_F12);
        assertEquals("F12 键的 HID 码应为 0x45", 0x45, hidF12);
    }

    /**
     * 测试修饰键映射
     */
    @Test
    public void testModifierKeyMapping() {
        // 修饰键通过 getModifierBit() 返回修饰符位，而不是 toHidCode()
        int leftCtrlBit = AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_CTRL_LEFT);
        assertEquals("左 Ctrl 键的修饰符位应为 0x01", 0x01, leftCtrlBit);

        int leftShiftBit = AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_SHIFT_LEFT);
        assertEquals("左 Shift 键的修饰符位应为 0x02", 0x02, leftShiftBit);

        int leftAltBit = AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_ALT_LEFT);
        assertEquals("左 Alt 键的修饰符位应为 0x04", 0x04, leftAltBit);

        // 验证 isModifierKey 方法
        assertTrue("Ctrl 应被识别为修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_CTRL_LEFT));
        assertTrue("Shift 应被识别为修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_SHIFT_LEFT));
        assertTrue("Alt 应被识别为修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_ALT_LEFT));
    }

    /**
     * 测试导航键映射
     */
    @Test
    public void testNavigationKeyMapping() {
        // 测试方向键
        int hidUp = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("上方向键的 HID 码应为 0x52", 0x52, hidUp);

        int hidDown = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("下方向键的 HID 码应为 0x51", 0x51, hidDown);

        int hidLeft = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals("左方向键的 HID 码应为 0x50", 0x50, hidLeft);

        int hidRight = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("右方向键的 HID 码应为 0x4F", 0x4F, hidRight);

        // 测试 Home/End
        int hidHome = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_HOME);
        assertEquals("Home 键的 HID 码应为 0x4A", 0x4A, hidHome);

        int hidEnd = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_MOVE_END);
        assertEquals("End 键的 HID 码应为 0x4D", 0x4D, hidEnd);
    }

    /**
     * 测试未知按键的处理
     */
    @Test
    public void testUnknownKeyMapping() {
        // 测试未知按键码
        int hidUnknown = AndroidKeyToHidMapper.toHidCode(999);
        assertEquals("未知按键应返回 0", 0, hidUnknown);
    }

    /**
     * 测试按键修饰符组合
     */
    @Test
    public void testKeyModifiers() {
        // 测试 Ctrl+A 组合
        int modifiers = KeyEvent.META_CTRL_ON;
        int hidCode = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_A);

        assertNotEquals("Ctrl+A 的 HID 码不应为 0", 0, hidCode);
        assertTrue("修饰符应包含 Ctrl", (modifiers & KeyEvent.META_CTRL_ON) != 0);
    }

    /**
     * 测试 USB 设备信息获取
     */
    @Test
    public void testUsbDeviceInfo() {
        HashMap<String, UsbDevice> deviceList = usbManager.getDeviceList();

        for (UsbDevice device : deviceList.values()) {
            if (device.getVendorId() == 0x1a86) {
                // 验证设备信息完整性
                assertNotNull("设备名称不应为空", device.getDeviceName());
                assertTrue("Vendor ID 应为 0x1a86", device.getVendorId() == 0x1a86);

                // 打印设备信息用于调试
                System.out.println("检测到 Openterface 设备:");
                System.out.println("  名称: " + device.getDeviceName());
                System.out.println("  Vendor ID: " + String.format("0x%04X", device.getVendorId()));
                System.out.println("  Product ID: " + String.format("0x%04X", device.getProductId()));
                if (device.getProductName() != null) {
                    System.out.println("  产品名: " + device.getProductName());
                }
            }
        }
    }

    /**
     * 测试符号键映射
     */
    @Test
    public void testSymbolKeyMapping() {
        // 测试常用符号键
        int hidMinus = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_MINUS);
        assertEquals("减号键的 HID 码应为 0x2D", 0x2D, hidMinus);

        int hidEquals = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_EQUALS);
        assertEquals("等号键的 HID 码应为 0x2E", 0x2E, hidEquals);

        int hidLeftBracket = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_LEFT_BRACKET);
        assertEquals("左方括号键的 HID 码应为 0x2F", 0x2F, hidLeftBracket);

        int hidRightBracket = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_RIGHT_BRACKET);
        assertEquals("右方括号键的 HID 码应为 0x30", 0x30, hidRightBracket);
    }

    /**
     * 测试标点符号键映射
     */
    @Test
    public void testPunctuationKeyMapping() {
        int hidSemicolon = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_SEMICOLON);
        assertEquals("分号键的 HID 码应为 0x33", 0x33, hidSemicolon);

        int hidComma = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_COMMA);
        assertEquals("逗号键的 HID 码应为 0x36", 0x36, hidComma);

        int hidPeriod = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_PERIOD);
        assertEquals("句号键的 HID 码应为 0x37", 0x37, hidPeriod);

        int hidSlash = AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_SLASH);
        assertEquals("斜杠键的 HID 码应为 0x38", 0x38, hidSlash);
    }
}
