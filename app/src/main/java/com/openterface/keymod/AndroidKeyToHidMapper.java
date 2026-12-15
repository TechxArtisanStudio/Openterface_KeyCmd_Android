package com.openterface.keymod;

import android.util.SparseIntArray;
import android.view.KeyEvent;

/**
 * Maps Android {@link KeyEvent} keycodes to USB HID Usage Codes.
 *
 * <p>The mapping covers the standard alphanumeric keys, function keys,
 * navigation keys, and modifier keys. Based on the USB HID Usage Tables
 * specification (Keyboard/Keypad Page 0x07).
 *
 * <p><b>Compatibility note:</b> This mapper uses the same HID vocabulary as the
 * {@code dev_261130_km_multilingual} branch's KeySink interface, so future
 * integration with the multilingual layout system is straightforward.
 */
public class AndroidKeyToHidMapper {

    /**
     * Modifier bit flags matching USB HID specification.
     * These bits are set in the first byte of the keyboard HID report.
     */
    public static final int MODIFIER_LEFT_CTRL = 0x01;
    public static final int MODIFIER_LEFT_SHIFT = 0x02;
    public static final int MODIFIER_LEFT_ALT = 0x04;
    public static final int MODIFIER_LEFT_GUI = 0x08;
    public static final int MODIFIER_RIGHT_CTRL = 0x10;
    public static final int MODIFIER_RIGHT_SHIFT = 0x20;
    public static final int MODIFIER_RIGHT_ALT = 0x40;
    public static final int MODIFIER_RIGHT_GUI = 0x80;

    /** HID Usage Code for no key (release). */
    public static final int HID_NONE = 0x00;

    // HID Usage Codes (Page 0x07)
    public static final int HID_A = 0x04;
    public static final int HID_B = 0x05;
    public static final int HID_C = 0x06;
    public static final int HID_D = 0x07;
    public static final int HID_E = 0x08;
    public static final int HID_F = 0x09;
    public static final int HID_G = 0x0A;
    public static final int HID_H = 0x0B;
    public static final int HID_I = 0x0C;
    public static final int HID_J = 0x0D;
    public static final int HID_K = 0x0E;
    public static final int HID_L = 0x0F;
    public static final int HID_M = 0x10;
    public static final int HID_N = 0x11;
    public static final int HID_O = 0x12;
    public static final int HID_P = 0x13;
    public static final int HID_Q = 0x14;
    public static final int HID_R = 0x15;
    public static final int HID_S = 0x16;
    public static final int HID_T = 0x17;
    public static final int HID_U = 0x18;
    public static final int HID_V = 0x19;
    public static final int HID_W = 0x1A;
    public static final int HID_X = 0x1B;
    public static final int HID_Y = 0x1C;
    public static final int HID_Z = 0x1D;
    public static final int HID_1 = 0x1E;
    public static final int HID_2 = 0x1F;
    public static final int HID_3 = 0x20;
    public static final int HID_4 = 0x21;
    public static final int HID_5 = 0x22;
    public static final int HID_6 = 0x23;
    public static final int HID_7 = 0x24;
    public static final int HID_8 = 0x25;
    public static final int HID_9 = 0x26;
    public static final int HID_0 = 0x27;
    public static final int HID_ENTER = 0x28;
    public static final int HID_ESCAPE = 0x29;
    public static final int HID_BACKSPACE = 0x2A;
    public static final int HID_TAB = 0x2B;
    public static final int HID_SPACE = 0x2C;
    public static final int HID_MINUS = 0x2D;
    public static final int HID_EQUAL = 0x2E;
    public static final int HID_LEFT_BRACKET = 0x2F;
    public static final int HID_RIGHT_BRACKET = 0x30;
    public static final int HID_BACKSLASH = 0x31;
    public static final int HID_SEMICOLON = 0x33;
    public static final int HID_APOSTROPHE = 0x34;
    public static final int HID_GRAVE = 0x35;
    public static final int HID_COMMA = 0x36;
    public static final int HID_PERIOD = 0x37;
    public static final int HID_SLASH = 0x38;
    public static final int HID_CAPS_LOCK = 0x39;
    public static final int HID_F1 = 0x3A;
    public static final int HID_F2 = 0x3B;
    public static final int HID_F3 = 0x3C;
    public static final int HID_F4 = 0x3D;
    public static final int HID_F5 = 0x3E;
    public static final int HID_F6 = 0x3F;
    public static final int HID_F7 = 0x40;
    public static final int HID_F8 = 0x41;
    public static final int HID_F9 = 0x42;
    public static final int HID_F10 = 0x43;
    public static final int HID_F11 = 0x44;
    public static final int HID_F12 = 0x45;
    public static final int HID_PRINT_SCREEN = 0x46;
    public static final int HID_SCROLL_LOCK = 0x47;
    public static final int HID_PAUSE = 0x48;
    public static final int HID_INSERT = 0x49;
    public static final int HID_HOME = 0x4A;
    public static final int HID_PAGE_UP = 0x4B;
    public static final int HID_DELETE = 0x4C;
    public static final int HID_END = 0x4D;
    public static final int HID_PAGE_DOWN = 0x4E;
    public static final int HID_RIGHT_ARROW = 0x4F;
    public static final int HID_LEFT_ARROW = 0x50;
    public static final int HID_DOWN_ARROW = 0x51;
    public static final int HID_UP_ARROW = 0x52;
    public static final int HID_NUM_LOCK = 0x53;

    // HID Usage Codes for Numpad keys (Page 0x07)
    public static final int HID_KP_SLASH = 0x54;
    public static final int HID_KP_ASTERISK = 0x55;
    public static final int HID_KP_MINUS = 0x56;
    public static final int HID_KP_PLUS = 0x57;
    public static final int HID_KP_ENTER = 0x58;
    public static final int HID_KP_1 = 0x59;
    public static final int HID_KP_2 = 0x5A;
    public static final int HID_KP_3 = 0x5B;
    public static final int HID_KP_4 = 0x5C;
    public static final int HID_KP_5 = 0x5D;
    public static final int HID_KP_6 = 0x5E;
    public static final int HID_KP_7 = 0x5F;
    public static final int HID_KP_8 = 0x60;
    public static final int HID_KP_9 = 0x61;
    public static final int HID_KP_0 = 0x62;
    public static final int HID_KP_PERIOD = 0x63;
    public static final int HID_KP_EQUAL = 0x67;

    // HID Usage Codes for modifier keys (0xE0-0xE7)
    public static final int HID_LEFT_CTRL = 0xE0;
    public static final int HID_LEFT_SHIFT = 0xE1;
    public static final int HID_LEFT_ALT = 0xE2;
    public static final int HID_LEFT_GUI = 0xE3;
    public static final int HID_RIGHT_CTRL = 0xE4;
    public static final int HID_RIGHT_SHIFT = 0xE5;
    public static final int HID_RIGHT_ALT = 0xE6;
    public static final int HID_RIGHT_GUI = 0xE7;

    // Consumer Control HID Usage Codes (Page 0x0C)
    // These are NOT keyboard keys — they use a separate HID report (command 0x03).
    public static final int CC_SCAN_NEXT_TRACK = 0xB5;
    public static final int CC_SCAN_PREV_TRACK = 0xB6;
    public static final int CC_STOP = 0xB7;
    public static final int CC_PLAY_PAUSE = 0xCD;
    public static final int CC_MUTE = 0xE2;
    public static final int CC_VOLUME_INCREMENT = 0xE9;
    public static final int CC_VOLUME_DECREMENT = 0xEA;

    // Static lookup table: Android keycode → HID usage code
    private static final SparseIntArray KEYCODE_TO_HID = new SparseIntArray();

    static {
        // Letters A-Z
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_A, HID_A);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_B, HID_B);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_C, HID_C);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_D, HID_D);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_E, HID_E);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F, HID_F);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_G, HID_G);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_H, HID_H);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_I, HID_I);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_J, HID_J);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_K, HID_K);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_L, HID_L);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_M, HID_M);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_N, HID_N);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_O, HID_O);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_P, HID_P);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_Q, HID_Q);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_R, HID_R);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_S, HID_S);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_T, HID_T);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_U, HID_U);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_V, HID_V);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_W, HID_W);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_X, HID_X);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_Y, HID_Y);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_Z, HID_Z);

        // Numbers 0-9 (number row, not numpad)
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_0, HID_0);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_1, HID_1);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_2, HID_2);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_3, HID_3);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_4, HID_4);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_5, HID_5);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_6, HID_6);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_7, HID_7);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_8, HID_8);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_9, HID_9);

        // Function keys F1-F12
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F1, HID_F1);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F2, HID_F2);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F3, HID_F3);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F4, HID_F4);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F5, HID_F5);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F6, HID_F6);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F7, HID_F7);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F8, HID_F8);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F9, HID_F9);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F10, HID_F10);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F11, HID_F11);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_F12, HID_F12);

        // Control keys
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_ENTER, HID_ENTER);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_ESCAPE, HID_ESCAPE);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_DEL, HID_BACKSPACE);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_TAB, HID_TAB);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_SPACE, HID_SPACE);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_CAPS_LOCK, HID_CAPS_LOCK);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUM_LOCK, HID_NUM_LOCK);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_SCROLL_LOCK, HID_SCROLL_LOCK);

        // Punctuation keys
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_MINUS, HID_MINUS);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_EQUALS, HID_EQUAL);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_LEFT_BRACKET, HID_LEFT_BRACKET);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_RIGHT_BRACKET, HID_RIGHT_BRACKET);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_BACKSLASH, HID_BACKSLASH);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_SEMICOLON, HID_SEMICOLON);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_APOSTROPHE, HID_APOSTROPHE);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_GRAVE, HID_GRAVE);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_COMMA, HID_COMMA);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_PERIOD, HID_PERIOD);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_SLASH, HID_SLASH);

        // Navigation keys
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_INSERT, HID_INSERT);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_HOME, HID_HOME);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_PAGE_UP, HID_PAGE_UP);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_PAGE_DOWN, HID_PAGE_DOWN);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_FORWARD_DEL, HID_DELETE);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_MOVE_END, HID_END);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_DPAD_UP, HID_UP_ARROW);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_DPAD_DOWN, HID_DOWN_ARROW);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_DPAD_LEFT, HID_LEFT_ARROW);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_DPAD_RIGHT, HID_RIGHT_ARROW);

        // System keys
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_SYSRQ, HID_PRINT_SCREEN);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_BREAK, HID_PAUSE);

        // Numpad keys (0x54-0x67)
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_DIVIDE, HID_KP_SLASH);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_MULTIPLY, HID_KP_ASTERISK);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_SUBTRACT, HID_KP_MINUS);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_ADD, HID_KP_PLUS);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_ENTER, HID_KP_ENTER);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_EQUALS, HID_KP_EQUAL);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_0, HID_KP_0);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_1, HID_KP_1);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_2, HID_KP_2);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_3, HID_KP_3);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_4, HID_KP_4);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_5, HID_KP_5);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_6, HID_KP_6);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_7, HID_KP_7);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_8, HID_KP_8);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_9, HID_KP_9);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_NUMPAD_DOT, HID_KP_PERIOD);

        // Multimedia / Consumer Control keys
        // These map to Consumer Control HID codes (Page 0x0C) and are handled
        // via sendConsumerControl() rather than the keyboard report.
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, CC_PLAY_PAUSE);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_MEDIA_STOP, CC_STOP);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_MEDIA_NEXT, CC_SCAN_NEXT_TRACK);
        KEYCODE_TO_HID.put(KeyEvent.KEYCODE_MEDIA_PREVIOUS, CC_SCAN_PREV_TRACK);
    }

    /**
     * Convert an Android keycode to USB HID usage code.
     *
     * @param keycode Android {@link KeyEvent} keycode
     * @return USB HID usage code, or {@link #HID_NONE} if not mapped
     */
    public static int toHidCode(int keycode) {
        return KEYCODE_TO_HID.get(keycode, HID_NONE);
    }

    /**
     * Check if the given Android keycode is a modifier key.
     *
     * @param keycode Android {@link KeyEvent} keycode
     * @return true if the keycode is Ctrl, Shift, Alt, or GUI/Meta
     */
    public static boolean isModifierKey(int keycode) {
        return getModifierBit(keycode) != 0;
    }

    /**
     * Get the modifier bit for the given Android keycode.
     *
     * @param keycode Android {@link KeyEvent} keycode
     * @return Modifier bit flag (0x01-0x80), or 0 if not a modifier key
     */
    public static int getModifierBit(int keycode) {
        switch (keycode) {
            case KeyEvent.KEYCODE_CTRL_LEFT:
                return MODIFIER_LEFT_CTRL;
            case KeyEvent.KEYCODE_CTRL_RIGHT:
                return MODIFIER_RIGHT_CTRL;
            case KeyEvent.KEYCODE_SHIFT_LEFT:
                return MODIFIER_LEFT_SHIFT;
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
                return MODIFIER_RIGHT_SHIFT;
            case KeyEvent.KEYCODE_ALT_LEFT:
                return MODIFIER_LEFT_ALT;
            case KeyEvent.KEYCODE_ALT_RIGHT:
                return MODIFIER_RIGHT_ALT;
            case KeyEvent.KEYCODE_META_LEFT:
                return MODIFIER_LEFT_GUI;
            case KeyEvent.KEYCODE_META_RIGHT:
                return MODIFIER_RIGHT_GUI;
            default:
                return 0;
        }
    }

    /**
     * Check if the given Android keycode should be forwarded to the target.
     * System keys like Back, Recent Apps, Volume are NOT forwarded.
     *
     * <p>Note: Home is excluded because it's a system gesture, but other
     * navigation keys (arrows, Page Up/Down) are forwarded.
     *
     * @param keycode Android {@link KeyEvent} keycode
     * @return true if the key should be forwarded as HID
     */
    public static boolean shouldForward(int keycode) {
        // Don't forward these system keys
        switch (keycode) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_APP_SWITCH:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_MUTE:
            case KeyEvent.KEYCODE_CAMERA:
            case KeyEvent.KEYCODE_BRIGHTNESS_UP:
            case KeyEvent.KEYCODE_BRIGHTNESS_DOWN:
                return false;
            default:
                // Forward if we have a HID mapping or it's a modifier key
                return toHidCode(keycode) != HID_NONE || isModifierKey(keycode);
        }
    }

    /**
     * Get a human-readable description of a HID keycode (for logging).
     *
     * @param hidCode USB HID usage code
     * @return Description string
     */
    public static String describeHidCode(int hidCode) {
        switch (hidCode) {
            case HID_A: return "A";
            case HID_B: return "B";
            case HID_C: return "C";
            case HID_D: return "D";
            case HID_E: return "E";
            case HID_F: return "F";
            case HID_G: return "G";
            case HID_H: return "H";
            case HID_I: return "I";
            case HID_J: return "J";
            case HID_K: return "K";
            case HID_L: return "L";
            case HID_M: return "M";
            case HID_N: return "N";
            case HID_O: return "O";
            case HID_P: return "P";
            case HID_Q: return "Q";
            case HID_R: return "R";
            case HID_S: return "S";
            case HID_T: return "T";
            case HID_U: return "U";
            case HID_V: return "V";
            case HID_W: return "W";
            case HID_X: return "X";
            case HID_Y: return "Y";
            case HID_Z: return "Z";
            case HID_0: return "0";
            case HID_1: return "1";
            case HID_2: return "2";
            case HID_3: return "3";
            case HID_4: return "4";
            case HID_5: return "5";
            case HID_6: return "6";
            case HID_7: return "7";
            case HID_8: return "8";
            case HID_9: return "9";
            case HID_ENTER: return "Enter";
            case HID_ESCAPE: return "Escape";
            case HID_BACKSPACE: return "Backspace";
            case HID_TAB: return "Tab";
            case HID_SPACE: return "Space";
            case HID_F1: return "F1";
            case HID_F2: return "F2";
            case HID_F3: return "F3";
            case HID_F4: return "F4";
            case HID_F5: return "F5";
            case HID_F6: return "F6";
            case HID_F7: return "F7";
            case HID_F8: return "F8";
            case HID_F9: return "F9";
            case HID_F10: return "F10";
            case HID_F11: return "F11";
            case HID_F12: return "F12";
            case HID_UP_ARROW: return "Up";
            case HID_DOWN_ARROW: return "Down";
            case HID_LEFT_ARROW: return "Left";
            case HID_RIGHT_ARROW: return "Right";
            case HID_HOME: return "Home";
            case HID_END: return "End";
            case HID_PAGE_UP: return "PageUp";
            case HID_PAGE_DOWN: return "PageDown";
            case HID_INSERT: return "Insert";
            case HID_DELETE: return "Delete";
            case HID_CAPS_LOCK: return "CapsLock";
            case HID_NUM_LOCK: return "NumLock";
            case HID_SCROLL_LOCK: return "ScrollLock";
            case HID_PRINT_SCREEN: return "PrintScreen";
            case HID_PAUSE: return "Pause";
            case HID_LEFT_CTRL: return "LCtrl";
            case HID_RIGHT_CTRL: return "RCtrl";
            case HID_LEFT_SHIFT: return "LShift";
            case HID_RIGHT_SHIFT: return "RShift";
            case HID_LEFT_ALT: return "LAlt";
            case HID_RIGHT_ALT: return "RAlt";
            case HID_LEFT_GUI: return "LGUI";
            case HID_RIGHT_GUI: return "RGUI";
            case HID_KP_0: return "KP0";
            case HID_KP_1: return "KP1";
            case HID_KP_2: return "KP2";
            case HID_KP_3: return "KP3";
            case HID_KP_4: return "KP4";
            case HID_KP_5: return "KP5";
            case HID_KP_6: return "KP6";
            case HID_KP_7: return "KP7";
            case HID_KP_8: return "KP8";
            case HID_KP_9: return "KP9";
            case HID_KP_SLASH: return "KP/";
            case HID_KP_ASTERISK: return "KP*";
            case HID_KP_MINUS: return "KP-";
            case HID_KP_PLUS: return "KP+";
            case HID_KP_ENTER: return "KPEnter";
            case HID_KP_PERIOD: return "KP.";
            case HID_KP_EQUAL: return "KP=";
            case CC_SCAN_NEXT_TRACK: return "NextTrack";
            case CC_SCAN_PREV_TRACK: return "PrevTrack";
            case CC_STOP: return "Stop";
            case CC_PLAY_PAUSE: return "Play/Pause";
            // Note: CC_MUTE(0xE2), CC_VOL+(0xE9), CC_VOL-(0xEA) overlap with
            // keyboard modifier codes — handled via sendConsumerControl, not described here.
            default: return String.format("0x%02X", hidCode);
        }
    }

    /**
     * Check if the given HID code is a Consumer Control (multimedia) code.
     * Consumer Control codes use a separate HID report (command 0x03).
     *
     * @param hidCode HID usage code
     * @return true if this is a Consumer Control code
     */
    public static boolean isConsumerControlCode(int hidCode) {
        return hidCode >= 0xB0 && hidCode <= 0xFF;
    }

    private AndroidKeyToHidMapper() {
        // Static utility class
    }
}
