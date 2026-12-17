package com.openterface.keymod;

import static org.junit.Assert.*;

import android.view.KeyEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Android键码到HID映射真机测试
 * 测试AndroidKeyToHidMapper的键码转换、修饰键处理、系统键过滤等功能
 */
@RunWith(AndroidJUnit4.class)
public class AndroidKeyToHidMapperTest {

    // ========== 字母键映射测试 ==========

    @Test
    public void testLetterKeys_AtoZ() {
        // 测试A-Z字母键映射
        assertEquals("A键应映射到HID_A", AndroidKeyToHidMapper.HID_A, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_A));
        assertEquals("B键应映射到HID_B", AndroidKeyToHidMapper.HID_B, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_B));
        assertEquals("C键应映射到HID_C", AndroidKeyToHidMapper.HID_C, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_C));
        assertEquals("Z键应映射到HID_Z", AndroidKeyToHidMapper.HID_Z, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_Z));
    }

    @Test
    public void testLetterKeys_notModifiers() {
        // 字母键不应被识别为修饰键
        assertFalse("A键不应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_A));
        assertFalse("Z键不应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_Z));
    }

    @Test
    public void testLetterKeys_shouldForward() {
        // 字母键应该被转发
        assertTrue("A键应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_A));
        assertTrue("Z键应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_Z));
    }

    // ========== 数字键映射测试 ==========

    @Test
    public void testNumberKeys_0to9() {
        // 测试0-9数字键映射
        assertEquals("0键应映射到HID_0", AndroidKeyToHidMapper.HID_0, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_0));
        assertEquals("1键应映射到HID_1", AndroidKeyToHidMapper.HID_1, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_1));
        assertEquals("9键应映射到HID_9", AndroidKeyToHidMapper.HID_9, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_9));
    }

    @Test
    public void testNumberKeys_shouldForward() {
        // 数字键应该被转发
        assertTrue("0键应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_0));
        assertTrue("9键应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_9));
    }

    // ========== 功能键映射测试 ==========

    @Test
    public void testFunctionKeys_F1toF12() {
        // 测试F1-F12功能键映射
        assertEquals("F1应映射到HID_F1", AndroidKeyToHidMapper.HID_F1, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_F1));
        assertEquals("F2应映射到HID_F2", AndroidKeyToHidMapper.HID_F2, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_F2));
        assertEquals("F12应映射到HID_F12", AndroidKeyToHidMapper.HID_F12, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_F12));
    }

    @Test
    public void testFunctionKeys_shouldForward() {
        // 功能键应该被转发
        assertTrue("F1应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_F1));
        assertTrue("F12应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_F12));
    }

    // ========== 控制键映射测试 ==========

    @Test
    public void testControlKeys() {
        // 测试控制键映射
        assertEquals("Enter应映射到HID_ENTER", AndroidKeyToHidMapper.HID_ENTER, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_ENTER));
        assertEquals("Escape应映射到HID_ESCAPE", AndroidKeyToHidMapper.HID_ESCAPE, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_ESCAPE));
        assertEquals("Backspace应映射到HID_BACKSPACE", AndroidKeyToHidMapper.HID_BACKSPACE, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DEL));
        assertEquals("Tab应映射到HID_TAB", AndroidKeyToHidMapper.HID_TAB, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_TAB));
        assertEquals("Space应映射到HID_SPACE", AndroidKeyToHidMapper.HID_SPACE, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_SPACE));
    }

    @Test
    public void testControlKeys_shouldForward() {
        // 控制键应该被转发
        assertTrue("Enter应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_ENTER));
        assertTrue("Escape应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_ESCAPE));
        assertTrue("Backspace应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_DEL));
        assertTrue("Tab应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_TAB));
        assertTrue("Space应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_SPACE));
    }

    // ========== 导航键映射测试 ==========

    @Test
    public void testNavigationKeys() {
        // 测试导航键映射
        assertEquals("Insert应映射到HID_INSERT", AndroidKeyToHidMapper.HID_INSERT, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_INSERT));
        assertEquals("Home应映射到HID_HOME", AndroidKeyToHidMapper.HID_HOME, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_HOME));
        assertEquals("PageUp应映射到HID_PAGE_UP", AndroidKeyToHidMapper.HID_PAGE_UP, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_PAGE_UP));
        assertEquals("PageDown应映射到HID_PAGE_DOWN", AndroidKeyToHidMapper.HID_PAGE_DOWN, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_PAGE_DOWN));
        assertEquals("Delete应映射到HID_DELETE", AndroidKeyToHidMapper.HID_DELETE, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_FORWARD_DEL));
        assertEquals("End应映射到HID_END", AndroidKeyToHidMapper.HID_END, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_MOVE_END));
    }

    @Test
    public void testArrowKeys() {
        // 测试方向键映射
        assertEquals("上箭头应映射到HID_UP_ARROW", AndroidKeyToHidMapper.HID_UP_ARROW, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DPAD_UP));
        assertEquals("下箭头应映射到HID_DOWN_ARROW", AndroidKeyToHidMapper.HID_DOWN_ARROW, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals("左箭头应映射到HID_LEFT_ARROW", AndroidKeyToHidMapper.HID_LEFT_ARROW, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals("右箭头应映射到HID_RIGHT_ARROW", AndroidKeyToHidMapper.HID_RIGHT_ARROW, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_DPAD_RIGHT));
    }

    @Test
    public void testNavigationKeys_shouldForward() {
        // 导航键应该被转发（除了Home）
        assertTrue("Insert应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_INSERT));
        assertTrue("PageUp应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_PAGE_UP));
        assertTrue("方向键应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_DPAD_UP));
    }

    // ========== 修饰键测试 ==========

    @Test
    public void testModifierKeys_Ctrl() {
        // 测试Ctrl键
        assertTrue("左Ctrl应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_CTRL_LEFT));
        assertTrue("右Ctrl应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_CTRL_RIGHT));

        assertEquals("左Ctrl修饰位应为MODIFIER_LEFT_CTRL",
            AndroidKeyToHidMapper.MODIFIER_LEFT_CTRL,
            AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_CTRL_LEFT));
        assertEquals("右Ctrl修饰位应为MODIFIER_RIGHT_CTRL",
            AndroidKeyToHidMapper.MODIFIER_RIGHT_CTRL,
            AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_CTRL_RIGHT));
    }

    @Test
    public void testModifierKeys_Shift() {
        // 测试Shift键
        assertTrue("左Shift应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_SHIFT_LEFT));
        assertTrue("右Shift应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_SHIFT_RIGHT));

        assertEquals("左Shift修饰位应为MODIFIER_LEFT_SHIFT",
            AndroidKeyToHidMapper.MODIFIER_LEFT_SHIFT,
            AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_SHIFT_LEFT));
        assertEquals("右Shift修饰位应为MODIFIER_RIGHT_SHIFT",
            AndroidKeyToHidMapper.MODIFIER_RIGHT_SHIFT,
            AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_SHIFT_RIGHT));
    }

    @Test
    public void testModifierKeys_Alt() {
        // 测试Alt键
        assertTrue("左Alt应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_ALT_LEFT));
        assertTrue("右Alt应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_ALT_RIGHT));

        assertEquals("左Alt修饰位应为MODIFIER_LEFT_ALT",
            AndroidKeyToHidMapper.MODIFIER_LEFT_ALT,
            AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_ALT_LEFT));
        assertEquals("右Alt修饰位应为MODIFIER_RIGHT_ALT",
            AndroidKeyToHidMapper.MODIFIER_RIGHT_ALT,
            AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_ALT_RIGHT));
    }

    @Test
    public void testModifierKeys_Meta() {
        // 测试Meta/Win键
        assertTrue("左Meta应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_META_LEFT));
        assertTrue("右Meta应是修饰键", AndroidKeyToHidMapper.isModifierKey(KeyEvent.KEYCODE_META_RIGHT));

        assertEquals("左Meta修饰位应为MODIFIER_LEFT_GUI",
            AndroidKeyToHidMapper.MODIFIER_LEFT_GUI,
            AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_META_LEFT));
        assertEquals("右Meta修饰位应为MODIFIER_RIGHT_GUI",
            AndroidKeyToHidMapper.MODIFIER_RIGHT_GUI,
            AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_META_RIGHT));
    }

    @Test
    public void testModifierKeys_shouldForward() {
        // 修饰键应该被转发
        assertTrue("Ctrl应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_CTRL_LEFT));
        assertTrue("Shift应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_SHIFT_LEFT));
        assertTrue("Alt应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_ALT_LEFT));
        assertTrue("Meta应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_META_LEFT));
    }

    // ========== 系统键过滤测试 ==========

    @Test
    public void testSystemKeys_shouldNotForward() {
        // 系统键不应该被转发
        assertFalse("Back不应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_BACK));
        assertFalse("AppSwitch不应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_APP_SWITCH));
        assertFalse("Menu不应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_MENU));
        assertFalse("Power不应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_POWER));
        assertFalse("VolumeUp不应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_VOLUME_UP));
        assertFalse("VolumeDown不应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_VOLUME_DOWN));
        assertFalse("Mute不应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_MUTE));
    }

    @Test
    public void testSystemKeys_noHidMapping() {
        // 系统键不应该有HID映射
        assertEquals("Back不应有HID映射", AndroidKeyToHidMapper.HID_NONE, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_BACK));
        assertEquals("VolumeUp不应有HID映射", AndroidKeyToHidMapper.HID_NONE, AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_VOLUME_UP));
    }

    // ========== 多媒体键测试 ==========

    @Test
    public void testMultimediaKeys() {
        // 测试多媒体键映射到Consumer Control码
        assertEquals("PlayPause应映射到CC_PLAY_PAUSE",
            AndroidKeyToHidMapper.CC_PLAY_PAUSE,
            AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        assertEquals("Next应映射到CC_SCAN_NEXT_TRACK",
            AndroidKeyToHidMapper.CC_SCAN_NEXT_TRACK,
            AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_MEDIA_NEXT));
        assertEquals("Previous应映射到CC_SCAN_PREV_TRACK",
            AndroidKeyToHidMapper.CC_SCAN_PREV_TRACK,
            AndroidKeyToHidMapper.toHidCode(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
    }

    @Test
    public void testMultimediaKeys_shouldForward() {
        // 多媒体键应该被转发
        assertTrue("PlayPause应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        assertTrue("Next应该被转发", AndroidKeyToHidMapper.shouldForward(KeyEvent.KEYCODE_MEDIA_NEXT));
    }

    // ========== 未知键码测试 ==========

    @Test
    public void testUnknownKeycode() {
        // 未知键码应返回HID_NONE
        assertEquals("未知键码应返回HID_NONE", AndroidKeyToHidMapper.HID_NONE, AndroidKeyToHidMapper.toHidCode(9999));
    }

    @Test
    public void testUnknownKeycode_notModifier() {
        // 未知键码不应是修饰键
        assertFalse("未知键码不应是修饰键", AndroidKeyToHidMapper.isModifierKey(9999));
    }

    @Test
    public void testUnknownKeycode_shouldNotForward() {
        // 未知键码不应该被转发
        assertFalse("未知键码不应该被转发", AndroidKeyToHidMapper.shouldForward(9999));
    }

    // ========== 描述文本测试 ==========

    @Test
    public void testDescribeHidCode() {
        // 测试HID码描述文本
        String descA = AndroidKeyToHidMapper.describeHidCode(AndroidKeyToHidMapper.HID_A);
        assertNotNull("HID_A应有描述", descA);
        assertFalse("描述不应为空", descA.isEmpty());

        String descEnter = AndroidKeyToHidMapper.describeHidCode(AndroidKeyToHidMapper.HID_ENTER);
        assertNotNull("HID_ENTER应有描述", descEnter);
        assertFalse("描述不应为空", descEnter.isEmpty());
    }

    // ========== 组合键测试 ==========

    @Test
    public void testModifierCombination() {
        // 测试修饰键组合
        int ctrlBit = AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_CTRL_LEFT);
        int shiftBit = AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_SHIFT_LEFT);
        int altBit = AndroidKeyToHidMapper.getModifierBit(KeyEvent.KEYCODE_ALT_LEFT);

        // Ctrl+Shift组合
        int ctrlShift = ctrlBit | shiftBit;
        assertEquals("Ctrl+Shift组合应正确",
            AndroidKeyToHidMapper.MODIFIER_LEFT_CTRL | AndroidKeyToHidMapper.MODIFIER_LEFT_SHIFT,
            ctrlShift);

        // Ctrl+Alt组合
        int ctrlAlt = ctrlBit | altBit;
        assertEquals("Ctrl+Alt组合应正确",
            AndroidKeyToHidMapper.MODIFIER_LEFT_CTRL | AndroidKeyToHidMapper.MODIFIER_LEFT_ALT,
            ctrlAlt);

        // Ctrl+Shift+Alt组合
        int ctrlShiftAlt = ctrlBit | shiftBit | altBit;
        assertEquals("Ctrl+Shift+Alt组合应正确",
            AndroidKeyToHidMapper.MODIFIER_LEFT_CTRL | AndroidKeyToHidMapper.MODIFIER_LEFT_SHIFT | AndroidKeyToHidMapper.MODIFIER_LEFT_ALT,
            ctrlShiftAlt);
    }

    // ========== 边界情况测试 ==========

    @Test
    public void testZeroKeycode() {
        // 测试0键码
        int hidCode = AndroidKeyToHidMapper.toHidCode(0);
        // 0可能是UNKNOWN或NONE，应该返回HID_NONE
        assertEquals("0键码应返回HID_NONE", AndroidKeyToHidMapper.HID_NONE, hidCode);
    }

    @Test
    public void testNegativeKeycode() {
        // 测试负数键码
        int hidCode = AndroidKeyToHidMapper.toHidCode(-1);
        assertEquals("负数键码应返回HID_NONE", AndroidKeyToHidMapper.HID_NONE, hidCode);
    }

    @Test
    public void testMaxKeycode() {
        // 测试极大键码
        int hidCode = AndroidKeyToHidMapper.toHidCode(Integer.MAX_VALUE);
        assertEquals("极大键码应返回HID_NONE", AndroidKeyToHidMapper.HID_NONE, hidCode);
    }
}
