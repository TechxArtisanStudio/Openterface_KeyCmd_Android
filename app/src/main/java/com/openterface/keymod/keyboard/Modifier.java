package com.openterface.keymod.keyboard;

/**
 * Modifier keys with both HID Usage Code (for key slot) and Bit Mask (for modifier byte).
 *
 * USB HID Boot Keyboard report format:
 * - Byte 0: Modifier Bit Mask (this enum's mask)
 * - Byte 1: Reserved
 * - Byte 2-7: Key slots containing HID Usage Codes (hidUsageCode)
 */
public enum Modifier {
    LEFT_CTRL(0xE0, 0x01),
    LEFT_SHIFT(0xE1, 0x02),
    LEFT_ALT(0xE2, 0x04),
    LEFT_GUI(0xE3, 0x08),
    RIGHT_CTRL(0xE4, 0x10),
    RIGHT_SHIFT(0xE5, 0x20),
    RIGHT_ALT(0xE6, 0x40),
    RIGHT_GUI(0xE7, 0x80);

    /** HID Usage Code (0xE0-0xE7) - placed in key slot of HID report */
    public final int hidUsageCode;
    /** Bit Mask (0x01-0x80) - placed in modifier byte of HID report */
    public final int mask;

    Modifier(int hidUsageCode, int mask) {
        this.hidUsageCode = hidUsageCode;
        this.mask = mask;
    }

    /**
     * Returns the bit mask for this modifier (for HID modifier byte).
     */
    public int toMask() {
        return mask;
    }

    /**
     * Returns the HID usage code for this modifier (for HID key slot).
     */
    public int hidUsageCode() {
        return hidUsageCode;
    }

    /**
     * Combines multiple modifiers into a single bitmask.
     */
    public static int toMask(Iterable<Modifier> modifiers) {
        int result = 0;
        for (Modifier m : modifiers) {
            result |= m.mask;
        }
        return result;
    }

    /**
     * Finds modifier by HID usage code (0xE0-0xE7).
     */
    public static Modifier fromHidUsageCode(int hidUsageCode) {
        for (Modifier m : values()) {
            if (m.hidUsageCode == hidUsageCode) {
                return m;
            }
        }
        return null;
    }
}
