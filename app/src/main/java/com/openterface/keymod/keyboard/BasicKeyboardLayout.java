package com.openterface.keymod.keyboard;

import androidx.annotation.NonNull;

/**
 * Basic keyboard layouts for KM Basic (US QWERTY, UK QWERTY, Spanish QWERTY).
 * <p>
 * This enum defines the key mappings for different keyboard layouts that KM Basic supports.
 * Each layout provides mappings for all key rows: number row, QWERTY rows, and bottom row.
 */
public enum BasicKeyboardLayout {
    US_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("`", "~", 0x35, false),
                new BasicKeyMapping("1", "!", 0x1E, true),
                new BasicKeyMapping("2", "@", 0x1F, true),
                new BasicKeyMapping("3", "#", 0x20, true),
                new BasicKeyMapping("4", "$", 0x21, true),
                new BasicKeyMapping("5", "%", 0x22, true),
                new BasicKeyMapping("6", "^", 0x23, true),
                new BasicKeyMapping("7", "&", 0x24, true),
                new BasicKeyMapping("8", "*", 0x25, true),
                new BasicKeyMapping("9", "(", 0x26, true),
                new BasicKeyMapping("0", ")", 0x27, true),
                new BasicKeyMapping("-", "_", 0x2D, true),
                new BasicKeyMapping("=", "+", 0x2E, true),
                new BasicKeyMapping("⌫", null, 0x2A, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, 0x2B, false),
                new BasicKeyMapping("Q", null, 0x14, false),
                new BasicKeyMapping("W", null, 0x1A, false),
                new BasicKeyMapping("E", null, 0x08, false),
                new BasicKeyMapping("R", null, 0x15, false),
                new BasicKeyMapping("T", null, 0x17, false),
                new BasicKeyMapping("Y", null, 0x1C, false),
                new BasicKeyMapping("U", null, 0x18, false),
                new BasicKeyMapping("I", null, 0x0C, false),
                new BasicKeyMapping("O", null, 0x12, false),
                new BasicKeyMapping("P", null, 0x13, false),
                new BasicKeyMapping("[", "{", 0x2F, true),
                new BasicKeyMapping("]", "}", 0x30, true),
                new BasicKeyMapping("\\", "|", 0x31, true)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, 0x04, false),
                new BasicKeyMapping("S", null, 0x16, false),
                new BasicKeyMapping("D", null, 0x07, false),
                new BasicKeyMapping("F", null, 0x09, false),
                new BasicKeyMapping("G", null, 0x0A, false),
                new BasicKeyMapping("H", null, 0x0B, false),
                new BasicKeyMapping("J", null, 0x0D, false),
                new BasicKeyMapping("K", null, 0x0E, false),
                new BasicKeyMapping("L", null, 0x0F, false),
                new BasicKeyMapping(";", ":", 0x33, true),
                new BasicKeyMapping("'", "\"", 0x34, true),
                new BasicKeyMapping("Enter", null, 0x28, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, 0xE1, false), // Left Shift
                new BasicKeyMapping("Z", null, 0x1D, false),
                new BasicKeyMapping("X", null, 0x1B, false),
                new BasicKeyMapping("C", null, 0x06, false),
                new BasicKeyMapping("V", null, 0x19, false),
                new BasicKeyMapping("B", null, 0x05, false),
                new BasicKeyMapping("N", null, 0x11, false),
                new BasicKeyMapping("M", null, 0x10, false),
                new BasicKeyMapping(",", "<", 0x36, true),
                new BasicKeyMapping(".", ">", 0x37, true),
                new BasicKeyMapping("/", "?", 0x38, true),
                new BasicKeyMapping("Shift", null, 0xE5, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, 0xE0, false), // Left Ctrl
                new BasicKeyMapping("Win", null, 0xE3, false), // Left Win
                new BasicKeyMapping("Alt", null, 0xE2, false), // Left Alt
                new BasicKeyMapping("Space", null, 0x2C, false),
                new BasicKeyMapping("AltGr", null, 0x40, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, 0xE7, false), // Right Win
                new BasicKeyMapping("Menu", null, 0x65, false), // Application key
                new BasicKeyMapping("Ctrl", null, 0xE4, false), // Right Ctrl
                new BasicKeyMapping("Left", null, 0x50, false), // Left arrow
                new BasicKeyMapping("Up", null, 0x52, false), // Up arrow
                new BasicKeyMapping("Right", null, 0x4F, false), // Right arrow
                new BasicKeyMapping("Down", null, 0x51, false)  // Down arrow
            };
        }
    },

    UK_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("`", "¬", "¦", 0x35, false, true), // UK: Shift=¬, AltGr=¦
                new BasicKeyMapping("1", "!", 0x1E, true),
                new BasicKeyMapping("2", "\"", 0x1F, true), // UK: Shift+2 = "
                new BasicKeyMapping("3", "£", 0x20, true), // UK: Shift+3 = £
                new BasicKeyMapping("4", "$", "€", 0x21, true, true), // UK: Shift=$, AltGr=€
                new BasicKeyMapping("5", "%", 0x22, true),
                new BasicKeyMapping("6", "^", 0x23, true),
                new BasicKeyMapping("7", "&", 0x24, true),
                new BasicKeyMapping("8", "*", 0x25, true),
                new BasicKeyMapping("9", "(", 0x26, true),
                new BasicKeyMapping("0", ")", 0x27, true),
                new BasicKeyMapping("-", "_", 0x2D, true),
                new BasicKeyMapping("=", "+", 0x2E, true),
                new BasicKeyMapping("⌫", null, 0x2A, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, 0x2B, false),
                new BasicKeyMapping("Q", null, 0x14, false),
                new BasicKeyMapping("W", null, 0x1A, false),
                new BasicKeyMapping("E", null, 0x08, false),
                new BasicKeyMapping("R", null, 0x15, false),
                new BasicKeyMapping("T", null, 0x17, false),
                new BasicKeyMapping("Y", null, 0x1C, false),
                new BasicKeyMapping("U", null, 0x18, false),
                new BasicKeyMapping("I", null, 0x0C, false),
                new BasicKeyMapping("O", null, 0x12, false),
                new BasicKeyMapping("P", null, 0x13, false),
                new BasicKeyMapping("[", "{", 0x2F, true),
                new BasicKeyMapping("]", "}", 0x30, true),
                new BasicKeyMapping("Enter", null, 0x28, false) // L-shape Enter top part (rendered by addLShapeEnterKey, skipped in addRowQwerty1)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, 0x04, false),
                new BasicKeyMapping("S", null, 0x16, false),
                new BasicKeyMapping("D", null, 0x07, false),
                new BasicKeyMapping("F", null, 0x09, false),
                new BasicKeyMapping("G", null, 0x0A, false),
                new BasicKeyMapping("H", null, 0x0B, false),
                new BasicKeyMapping("J", null, 0x0D, false),
                new BasicKeyMapping("K", null, 0x0E, false),
                new BasicKeyMapping("L", null, 0x0F, false),
                new BasicKeyMapping(";", ":", 0x33, true),
                new BasicKeyMapping("'", "@", 0x34, true), // UK: Shift+' = @
                new BasicKeyMapping("#", "~", 0x32, false),
                new BasicKeyMapping("Enter", null, 0x28, false) // L-shape Enter bottom part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, 0xE1, false), // Left Shift
                new BasicKeyMapping("\\", "|", 0x64, false), // UK: Non-US \ | key next to left Shift
                new BasicKeyMapping("Z", null, 0x1D, false),
                new BasicKeyMapping("X", null, 0x1B, false),
                new BasicKeyMapping("C", null, 0x06, false),
                new BasicKeyMapping("V", null, 0x19, false),
                new BasicKeyMapping("B", null, 0x05, false),
                new BasicKeyMapping("N", null, 0x11, false),
                new BasicKeyMapping("M", null, 0x10, false),
                new BasicKeyMapping(",", "<", 0x36, true),
                new BasicKeyMapping(".", ">", 0x37, true),
                new BasicKeyMapping("/", "?", 0x38, true),
                new BasicKeyMapping("Shift", null, 0xE5, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, 0xE0, false), // Left Ctrl
                new BasicKeyMapping("Win", null, 0xE3, false), // Left Win
                new BasicKeyMapping("Alt", null, 0xE2, false), // Left Alt
                new BasicKeyMapping("Space", null, 0x2C, false),
                new BasicKeyMapping("AltGr", null, 0x40, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, 0xE7, false), // Right Win
                new BasicKeyMapping("Menu", null, 0x65, false), // Application key
                new BasicKeyMapping("Ctrl", null, 0xE4, false), // Right Ctrl
                new BasicKeyMapping("Left", null, 0x50, false), // Left arrow
                new BasicKeyMapping("Up", null, 0x52, false), // Up arrow
                new BasicKeyMapping("Right", null, 0x4F, false), // Right arrow
                new BasicKeyMapping("Down", null, 0x51, false)  // Down arrow
            };
        }
    },

    ES_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("|", "°", "¬", 0x35, true, true), // ES: main=|, Shift=°, AltGr=¬
                new BasicKeyMapping("1", "!", 0x1E, true),
                new BasicKeyMapping("2", "\"", 0x1F, true), // ES: Shift="
                new BasicKeyMapping("3", "#", 0x20, true),
                new BasicKeyMapping("4", "$", 0x21, true),
                new BasicKeyMapping("5", "%", 0x22, true),
                new BasicKeyMapping("6", "&", 0x23, true),
                new BasicKeyMapping("7", "/", 0x24, true), // ES: Shift=/
                new BasicKeyMapping("8", "(", 0x25, true),
                new BasicKeyMapping("9", ")", 0x26, true),
                new BasicKeyMapping("0", "=", 0x27, true), // ES: Shift==
                new BasicKeyMapping("'", "?", "\\", 0x2D, true, true), // ES: main=', Shift=?, AltGr=\
                new BasicKeyMapping("¡", "¿", 0x2E, true), // ES: Shift=¿
                new BasicKeyMapping("⌫", null, 0x2A, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, 0x2B, false),
                new BasicKeyMapping("Q", null, "@", 0x14, false, true), // ES: AltGr+Q = @
                new BasicKeyMapping("W", null, 0x1A, false),
                new BasicKeyMapping("E", null, 0x08, false),
                new BasicKeyMapping("R", null, 0x15, false),
                new BasicKeyMapping("T", null, 0x17, false),
                new BasicKeyMapping("Y", null, 0x1C, false),
                new BasicKeyMapping("U", null, 0x18, false),
                new BasicKeyMapping("I", null, 0x0C, false),
                new BasicKeyMapping("O", null, 0x12, false),
                new BasicKeyMapping("P", null, 0x13, false),
                new BasicKeyMapping("´", "¨", 0x2F, true), // ES: dead key ´/¨
                new BasicKeyMapping("+", "*", "~", 0x30, true, true), // ES: Shift=*, AltGr=~
                new BasicKeyMapping("Enter", null, 0x28, false) // L-shape Enter top part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, 0x04, false),
                new BasicKeyMapping("S", null, 0x16, false),
                new BasicKeyMapping("D", null, 0x07, false),
                new BasicKeyMapping("F", null, 0x09, false),
                new BasicKeyMapping("G", null, 0x0A, false),
                new BasicKeyMapping("H", null, 0x0B, false),
                new BasicKeyMapping("J", null, 0x0D, false),
                new BasicKeyMapping("K", null, 0x0E, false),
                new BasicKeyMapping("L", null, 0x0F, false),
                new BasicKeyMapping("Ñ", null, 0x33, false), // ES: Ñ key
                new BasicKeyMapping("[", "{", "^", 0x34, true, true), // ES: Shift={, AltGr=^
                new BasicKeyMapping("]", "}", "¨", 0x31, true, true), // ES: Shift=}, AltGr=¨
                new BasicKeyMapping("Enter", null, 0x28, false) // L-shape Enter bottom part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, 0xE1, false), // Left Shift
                new BasicKeyMapping("<", ">", 0x64, false), // ES: </\> key next to left Shift (same HID as UK \|)
                new BasicKeyMapping("Z", null, 0x1D, false),
                new BasicKeyMapping("X", null, 0x1B, false),
                new BasicKeyMapping("C", null, 0x06, false),
                new BasicKeyMapping("V", null, 0x19, false),
                new BasicKeyMapping("B", null, 0x05, false),
                new BasicKeyMapping("N", null, 0x11, false),
                new BasicKeyMapping("M", null, 0x10, false),
                new BasicKeyMapping(",", ";", 0x36, true), // ES: Shift=;
                new BasicKeyMapping(".", ":", 0x37, true), // ES: Shift=:
                new BasicKeyMapping("-", "_", 0x38, true), // ES: Shift=_
                new BasicKeyMapping("Shift", null, 0xE5, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, 0xE0, false), // Left Ctrl
                new BasicKeyMapping("Win", null, 0xE3, false), // Left Win
                new BasicKeyMapping("Alt", null, 0xE2, false), // Left Alt
                new BasicKeyMapping("Space", null, 0x2C, false),
                new BasicKeyMapping("AltGr", null, 0x40, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, 0xE7, false), // Right Win
                new BasicKeyMapping("Menu", null, 0x65, false), // Application key
                new BasicKeyMapping("Ctrl", null, 0xE4, false), // Right Ctrl
                new BasicKeyMapping("Left", null, 0x50, false), // Left arrow
                new BasicKeyMapping("Up", null, 0x52, false), // Up arrow
                new BasicKeyMapping("Right", null, 0x4F, false), // Right arrow
                new BasicKeyMapping("Down", null, 0x51, false)  // Down arrow
            };
        }
    };

    /**
     * Mapping for a single key on the keyboard.
     */
    public static class BasicKeyMapping {
        public final String label;      // Main label (e.g. "1")
        public final String hint;       // Shift layer label (e.g. "!", can be null)
        public final String altGrHint;  // AltGr layer label (e.g. "€", can be null)
        public final int hidCode;       // USB HID usage code (e.g. 0x1E)
        public final boolean needsShift; // Whether Shift key is needed for this mapping
        public final boolean needsAltGr; // Whether AltGr key is needed for this mapping (e.g. for €)

        public BasicKeyMapping(String label, String hint, int hidCode, boolean needsShift) {
            this(label, hint, null, hidCode, needsShift, false);
        }

        public BasicKeyMapping(String label, String hint, int hidCode, boolean needsShift, boolean needsAltGr) {
            this(label, hint, null, hidCode, needsShift, needsAltGr);
        }

        public BasicKeyMapping(String label, String hint, String altGrHint, int hidCode, boolean needsShift, boolean needsAltGr) {
            this.label = label;
            this.hint = hint;
            this.altGrHint = altGrHint;
            this.hidCode = hidCode;
            this.needsShift = needsShift;
            this.needsAltGr = needsAltGr;
        }
    }

    /**
     * Get the key mappings for the number row (`~!@#$%^&*()_+` and backspace).
     * @return Array of key mappings for the number row
     */
    public abstract @NonNull BasicKeyMapping[] getNumberRowMappings();

    /**
     * Get the key mappings for the first QWERTY row (Tab, Q-P, [, ], \).
     * @return Array of key mappings for the first QWERTY row
     */
    public abstract @NonNull BasicKeyMapping[] getQwertyRow1Mappings();

    /**
     * Get the key mappings for the second QWERTY row (A-L, ;, ', Enter).
     * @return Array of key mappings for the second QWERTY row
     */
    public abstract @NonNull BasicKeyMapping[] getQwertyRow2Mappings();

    /**
     * Get the key mappings for the third QWERTY row (Shift, Z-M, ,, ., /, Shift).
     * @return Array of key mappings for the third QWERTY row
     */
    public abstract @NonNull BasicKeyMapping[] getQwertyRow3Mappings();

    /**
     * Get the key mappings for the bottom row (modifier keys, space, arrow keys).
     * @return Array of key mappings for the bottom row
     */
    public abstract @NonNull BasicKeyMapping[] getBottomRowMappings();
}