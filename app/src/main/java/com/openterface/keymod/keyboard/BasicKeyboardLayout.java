package com.openterface.keymod.keyboard;

import androidx.annotation.NonNull;

/**
 * Basic keyboard layouts for KM Basic (US QWERTY, UK QWERTY, Italian QWERTY, Latin American Spanish QWERTY, German QWERTZ, French AZERTY, Belgium AZERTY, Spain Spanish QWERTY, Japanese JIS, Danish QWERTY).
 * <p>
 * This enum defines the key mappings for different keyboard layouts that KM Basic supports.
 * Each layout provides mappings for all key rows: number row, QWERTY rows, and bottom row.
 */
public enum BasicKeyboardLayout {
    US_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("`", "~", null, null, 0x35, false, false),
                new BasicKeyMapping("1", "!", null, null, 0x1E, true, false),
                new BasicKeyMapping("2", "@", null, null, 0x1F, true, false),
                new BasicKeyMapping("3", "#", null, null, 0x20, true, false),
                new BasicKeyMapping("4", "$", null, null, 0x21, true, false),
                new BasicKeyMapping("5", "%", null, null, 0x22, true, false),
                new BasicKeyMapping("6", "^", null, null, 0x23, true, false),
                new BasicKeyMapping("7", "&", null, null, 0x24, true, false),
                new BasicKeyMapping("8", "*", null, null, 0x25, true, false),
                new BasicKeyMapping("9", "(", null, null, 0x26, true, false),
                new BasicKeyMapping("0", ")", null, null, 0x27, true, false),
                new BasicKeyMapping("-", "_", null, null, 0x2D, true, false),
                new BasicKeyMapping("=", "+", null, null, 0x2E, true, false),
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("Q", null, null, null, 0x14, false, false),
                new BasicKeyMapping("W", null, null, null, 0x1A, false, false),
                new BasicKeyMapping("E", null, null, null, 0x08, false, false),
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Y", null, null, null, 0x1C, false, false),
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("[", "{", null, null, 0x2F, true, false),
                new BasicKeyMapping("]", "}", null, null, 0x30, true, false),
                new BasicKeyMapping("\\", "|", null, null, 0x31, true, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, null, null, 0x04, false, false),
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping(";", ":", null, null, 0x33, true, false),
                new BasicKeyMapping("'", "\"", null, null, 0x34, true, false),
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, null, null, 0xE1, false, false), // Left Shift
                new BasicKeyMapping("Z", null, null, null, 0x1D, false, false),
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping("M", null, null, null, 0x10, false, false),
                new BasicKeyMapping(",", "<", null, null, 0x36, true, false),
                new BasicKeyMapping(".", ">", null, null, 0x37, true, false),
                new BasicKeyMapping("/", "?", null, null, 0x38, true, false),
                new BasicKeyMapping("Shift", null, null, null, 0xE5, false, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
            };
        }
    },

    UK_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("`", "¬", "¦", null, 0x35, false, true), // UK: main=`, Shift=¬, AltGr=¦
                new BasicKeyMapping("1", "!", null, null, 0x1E, true, false),
                new BasicKeyMapping("2", "\"", null, null, 0x1F, true, false), // UK: Shift+2 = "
                new BasicKeyMapping("3", "£", null, null, 0x20, true, false), // UK: Shift+3 = £
                new BasicKeyMapping("4", "$", "€", null, 0x21, true, true), // UK: Shift=$, AltGr=€
                new BasicKeyMapping("5", "%", null, null, 0x22, true, false),
                new BasicKeyMapping("6", "^", null, null, 0x23, true, false),
                new BasicKeyMapping("7", "&", null, null, 0x24, true, false),
                new BasicKeyMapping("8", "*", null, null, 0x25, true, false),
                new BasicKeyMapping("9", "(", null, null, 0x26, true, false),
                new BasicKeyMapping("0", ")", null, null, 0x27, true, false),
                new BasicKeyMapping("-", "_", null, null, 0x2D, true, false),
                new BasicKeyMapping("=", "+", null, null, 0x2E, true, false),
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("Q", null, null, null, 0x14, false, false),
                new BasicKeyMapping("W", null, null, null, 0x1A, false, false),
                new BasicKeyMapping("E", null, null, null, 0x08, false, false),
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Y", null, null, null, 0x1C, false, false),
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("[", "{", null, null, 0x2F, true, false),
                new BasicKeyMapping("]", "}", null, null, 0x30, true, false),
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, null, null, 0x04, false, false),
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping(";", ":", null, null, 0x33, true, false),
                new BasicKeyMapping("'", "@", null, null, 0x34, true, false), // UK: Shift+' = @
                new BasicKeyMapping("#", "~", null, null, 0x32, false, false),
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter bottom part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, null, null, 0xE1, false, false), // Left Shift
                new BasicKeyMapping("\\", "|", null, null, 0x64, false, false), // UK: Non-US \ | key next to left Shift
                new BasicKeyMapping("Z", null, null, null, 0x1D, false, false),
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping("M", null, null, null, 0x10, false, false),
                new BasicKeyMapping(",", "<", null, null, 0x36, true, false),
                new BasicKeyMapping(".", ">", null, null, 0x37, true, false),
                new BasicKeyMapping("/", "?", null, null, 0x38, true, false),
                new BasicKeyMapping("Shift", null, null, null, 0xE5, false, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
            };
        }
    },

    IT_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("\\", "|", null, null, 0x35, false, false), // IT: main=\, Shift=|
                new BasicKeyMapping("1", "!", null, null, 0x1E, true, false),
                new BasicKeyMapping("2", "\"", null, null, 0x1F, true, false), // IT: Shift="
                new BasicKeyMapping("3", "£", null, null, 0x20, true, false), // IT: Shift=£
                new BasicKeyMapping("4", "$", null, null, 0x21, true, false), // IT: Shift=$
                new BasicKeyMapping("5", "%", "€", null, 0x22, true, true), // IT: Shift=%, AltGr=€
                new BasicKeyMapping("6", "&", null, null, 0x23, true, false),
                new BasicKeyMapping("7", "/", null, null, 0x24, true, false), // IT: Shift=/
                new BasicKeyMapping("8", "(", null, null, 0x25, true, false),
                new BasicKeyMapping("9", ")", null, null, 0x26, true, false),
                new BasicKeyMapping("0", "=", null, null, 0x27, true, false), // IT: Shift==
                new BasicKeyMapping("'", "?", null, null, 0x2D, true, false), // IT: main=', Shift=?
                new BasicKeyMapping("ì", "^", null, null, 0x2E, true, false), // IT: main=ì, Shift=^
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("Q", null, null, null, 0x14, false, false),
                new BasicKeyMapping("W", null, null, null, 0x1A, false, false),
                new BasicKeyMapping("E", null, null, "€", 0x08, false, true), // IT: AltGr+E = €
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Y", null, null, null, 0x1C, false, false),
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("è", "é", "[", null, 0x2F, true, true), // IT: main=è, Shift=é, AltGr=[
                new BasicKeyMapping("+", "*", "]", null, 0x30, true, true), // IT: main=+, Shift=*, AltGr=]
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter top part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, null, null, 0x04, false, false),
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping("ò", "ç", "@", null, 0x33, true, true), // IT: main=ò, Shift=ç, AltGr=@
                new BasicKeyMapping("à", "°", "#", null, 0x34, true, true), // IT: main=à, Shift=°, AltGr=#
                new BasicKeyMapping("ù", "§", null, null, 0x32, true, false), // IT: main=ù, Shift=§
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter bottom part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, null, null, 0xE1, false, false), // Left Shift
                new BasicKeyMapping("<", ">", null, null, 0x64, false, false), // IT: </\> key next to left Shift
                new BasicKeyMapping("Z", null, null, null, 0x1D, false, false),
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping("M", null, null, null, 0x10, false, false),
                new BasicKeyMapping(",", ";", null, null, 0x36, true, false), // IT: Shift=;
                new BasicKeyMapping(".", ":", null, null, 0x37, true, false), // IT: Shift=:
                new BasicKeyMapping("-", "_", null, null, 0x38, true, false), // IT: Shift=_
                new BasicKeyMapping("Shift", null, null, null, 0xE5, false, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
            };
        }
    },

    ES_LATAM_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("|", "°", "¬", null, 0x35, true, true), // LATAM: main=|, Shift=°, AltGr=¬
                new BasicKeyMapping("1", "!", null, null, 0x1E, true, false),
                new BasicKeyMapping("2", "\"", null, null, 0x1F, true, false), // LATAM: Shift="
                new BasicKeyMapping("3", "#", null, null, 0x20, true, false),
                new BasicKeyMapping("4", "$", null, null, 0x21, true, false),
                new BasicKeyMapping("5", "%", null, null, 0x22, true, false),
                new BasicKeyMapping("6", "&", null, null, 0x23, true, false),
                new BasicKeyMapping("7", "/", null, null, 0x24, true, false), // LATAM: Shift=/
                new BasicKeyMapping("8", "(", null, null, 0x25, true, false),
                new BasicKeyMapping("9", ")", null, null, 0x26, true, false),
                new BasicKeyMapping("0", "=", null, null, 0x27, true, false), // LATAM: Shift==
                new BasicKeyMapping("'", "?", "\\", null, 0x2D, true, true), // LATAM: main=', Shift=?, AltGr=\
                new BasicKeyMapping("¡", "¿", null, null, 0x2E, true, false), // LATAM: Shift=¿
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("Q", null, "@", null, 0x14, false, true), // LATAM: AltGr+Q = @
                new BasicKeyMapping("W", null, null, null, 0x1A, false, false),
                new BasicKeyMapping("E", null, null, null, 0x08, false, false),
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Y", null, null, null, 0x1C, false, false),
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("´", "¨", null, null, 0x2F, true, false), // LATAM: dead key ´/¨
                new BasicKeyMapping("+", "*", "~", null, 0x30, true, true), // LATAM: Shift=*, AltGr=~
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter top part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, null, null, 0x04, false, false),
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping("Ñ", null, null, null, 0x33, false, false), // LATAM: Ñ key
                new BasicKeyMapping("[", "{", "^", null, 0x34, true, true), // LATAM: Shift={, AltGr=^
                new BasicKeyMapping("]", "}", "¨", null, 0x31, true, true), // LATAM: Shift=}, AltGr=¨
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter bottom part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, null, null, 0xE1, false, false), // Left Shift
                new BasicKeyMapping("<", ">", null, null, 0x64, false, false), // LATAM: </\> key next to left Shift (same HID as UK \|)
                new BasicKeyMapping("Z", null, null, null, 0x1D, false, false),
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping("M", null, null, null, 0x10, false, false),
                new BasicKeyMapping(",", ";", null, null, 0x36, true, false), // LATAM: Shift=;
                new BasicKeyMapping(".", ":", null, null, 0x37, true, false), // LATAM: Shift=:
                new BasicKeyMapping("-", "_", null, null, 0x38, true, false), // LATAM: Shift=_
                new BasicKeyMapping("Shift", null, null, null, 0xE5, false, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
            };
        }
    },

    FR_AZERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("²", null, null, null, 0x35, false, false), // FR: main=²
                new BasicKeyMapping("&", "1", null, null, 0x1E, true, false), // FR: main=&, Shift=1
                new BasicKeyMapping("é", "2", "~", null, 0x1F, true, true), // FR: main=é, Shift=2, AltGr=~
                new BasicKeyMapping("\"", "3", "#", null, 0x20, true, true), // FR: main=", Shift=3, AltGr=#
                new BasicKeyMapping("'", "4", "{", null, 0x21, true, true), // FR: main=', Shift=4, AltGr={
                new BasicKeyMapping("(", "5", "[", null, 0x22, true, true), // FR: main=(, Shift=5, AltGr=[
                new BasicKeyMapping("-", "6", "|", null, 0x23, true, true), // FR: main=-, Shift=6, AltGr=|
                new BasicKeyMapping("è", "7", "`", null, 0x24, true, true), // FR: main=è, Shift=7, AltGr=`
                new BasicKeyMapping("_", "8", "\\", null, 0x25, true, true), // FR: main=_, Shift=8, AltGr=\
                new BasicKeyMapping("ç", "9", "^", null, 0x26, true, true), // FR: main=ç, Shift=9, AltGr=^
                new BasicKeyMapping("à", "0", "@", null, 0x27, true, true), // FR: main=à, Shift=0, AltGr=@
                new BasicKeyMapping(")", "°", "]", null, 0x2D, true, true), // FR: main=), Shift=°, AltGr=]
                new BasicKeyMapping("=", "+", "}", null, 0x2E, true, true), // FR: main==, Shift=+, AltGr=}
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("A", null, null, null, 0x14, false, false), // FR: A (not Q)
                new BasicKeyMapping("Z", null, null, null, 0x1A, false, false), // FR: Z (not W)
                new BasicKeyMapping("E", null, "€", null, 0x08, false, true), // FR: AltGr+E = €
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Y", null, null, null, 0x1C, false, false),
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("^", "¨", null, null, 0x2F, true, false), // FR: dead key ^/¨
                new BasicKeyMapping("$", "£", "¤", null, 0x30, true, true), // FR: main=$, Shift=£, AltGr=¤
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter top part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Q", null, null, null, 0x04, false, false), // FR: Q (not A)
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping("M", null, null, null, 0x33, false, false), // FR: M (not comma)
                new BasicKeyMapping("ù", "%", null, null, 0x34, true, false), // FR: main=ù, Shift=%
                new BasicKeyMapping("*", "µ", null, null, 0x32, true, false), // FR: main=*, Shift=µ
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter bottom part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Maj", null, null, null, 0xE1, false, false), // Left Shift (French: Maj)
                new BasicKeyMapping("<", ">", null, null, 0x64, false, false), // FR: </\> key next to left Shift
                new BasicKeyMapping("W", null, null, null, 0x1D, false, false), // FR: W (not Z)
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping(",", "?", null, null, 0x10, true, false), // FR: main=,, Shift=?
                new BasicKeyMapping(";", ".", null, null, 0x36, true, false), // FR: main=;, Shift=.
                new BasicKeyMapping(":", "/", null, null, 0x37, true, false), // FR: main=:, Shift=/
                new BasicKeyMapping("!", "§", null, null, 0x38, true, false), // FR: main=!, Shift=§
                new BasicKeyMapping("Maj", null, null, null, 0xE5, false, false) // Right Shift (French: Maj)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
            };
        }
    },

    BE_AZERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("²", "³", null, null, 0x35, true, false), // BE: main=², Shift=³
                new BasicKeyMapping("&", "1", "|", null, 0x1E, true, true), // BE: main=&, Shift=1, AltGr=|
                new BasicKeyMapping("é", "2", "@", null, 0x1F, true, true), // BE: main=é, Shift=2, AltGr=@
                new BasicKeyMapping("\"", "3", "#", null, 0x20, true, true), // BE: main=", Shift=3, AltGr=#
                new BasicKeyMapping("'", "4", null, null, 0x21, true, false), // BE: main=', Shift=4
                new BasicKeyMapping("(", "5", null, null, 0x22, true, false), // BE: main=(, Shift=5
                new BasicKeyMapping("§", "6", "^", null, 0x23, true, true), // BE: main=§, Shift=6, AltGr=^ (dead key)
                new BasicKeyMapping("è", "7", null, null, 0x24, true, false), // BE: main=è, Shift=7
                new BasicKeyMapping("!", "8", null, null, 0x25, true, false), // BE: main=!, Shift=8
                new BasicKeyMapping("ç", "9", "{", null, 0x26, true, true), // BE: main=ç, Shift=9, AltGr={
                new BasicKeyMapping("à", "0", "}", null, 0x27, true, true), // BE: main=à, Shift=0, AltGr=}
                new BasicKeyMapping(")", "°", null, null, 0x2D, true, false), // BE: main=), Shift=°
                new BasicKeyMapping("-", "_", null, null, 0x2E, true, false),
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("A", null, null, null, 0x14, false, false), // BE: A (not Q)
                new BasicKeyMapping("Z", null, null, null, 0x1A, false, false), // BE: Z (not W)
                new BasicKeyMapping("E", null, "€", null, 0x08, false, true), // BE: AltGr+E = €
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Y", null, null, null, 0x1C, false, false),
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("^", "¨", "[", null, 0x2F, true, true), // BE: dead key ^/¨, AltGr=[
                new BasicKeyMapping("$", "*", "]", null, 0x30, true, false), // BE: main=$, Shift=*, AltGr=]
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter top part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Q", null, null, null, 0x04, false, false),
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping("M", null, null, null, 0x33, false, false),
                new BasicKeyMapping("ù", "%", "´", null, 0x34, true, true), // AltGr=´ (dead key)
                new BasicKeyMapping("µ", "£", "`", null, 0x31, true, true), // AltGr=` (dead key)
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Maj", null, null, null, 0xE1, false, false), // Left Shift (French: Maj)
                new BasicKeyMapping("<", ">", "\\", null, 0x64, true, true), // BE: </>, AltGr=\
                new BasicKeyMapping("W", null, null, null, 0x1D, false, false), // BE: W (not Z)
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping(",", "?", null, null, 0x10, true, false), // BE: main=,, Shift=?
                new BasicKeyMapping(";", ".", null, null, 0x36, true, false), // BE: main=;, Shift=.
                new BasicKeyMapping(":", "/", null, null, 0x37, true, false), // BE: main=:, Shift=/
                new BasicKeyMapping("=", "+", null, null, 0x38, true, false), // BE: main==, Shift=+
                new BasicKeyMapping("Maj", null, null, null, 0xE5, false, false) // Right Shift (French: Maj)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
            };
        }
    },

    DE_QWERTZ {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("^", "°", null, null, 0x35, true, false), // DE: main=^, Shift=°
                new BasicKeyMapping("1", "!", null, null, 0x1E, true, false),
                new BasicKeyMapping("2", "\"", "²", null, 0x1F, true, true), // DE: Shift=", AltGr=²
                new BasicKeyMapping("3", "§", "³", null, 0x20, true, true), // DE: Shift=§, AltGr=³
                new BasicKeyMapping("4", "$", null, null, 0x21, true, false),
                new BasicKeyMapping("5", "%", null, null, 0x22, true, false),
                new BasicKeyMapping("6", "&", null, null, 0x23, true, false),
                new BasicKeyMapping("7", "/", "{", null, 0x24, true, true), // DE: Shift=/, AltGr={
                new BasicKeyMapping("8", "(", "[", null, 0x25, true, true), // DE: Shift=(, AltGr=[
                new BasicKeyMapping("9", ")", "]", null, 0x26, true, true), // DE: Shift=), AltGr=]
                new BasicKeyMapping("0", "=", "}", null, 0x27, true, true), // DE: Shift==, AltGr=}
                new BasicKeyMapping("ß", "?", "\\", null, 0x2D, true, true), // DE: main=ß, Shift=?, AltGr=\
                new BasicKeyMapping("´", "`", null, null, 0x2E, true, false), // DE: Shift=`
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("Q", null, "@", null, 0x14, false, true), // DE: AltGr+Q = @
                new BasicKeyMapping("W", null, null, null, 0x1A, false, false),
                new BasicKeyMapping("E", null, "€", null, 0x08, false, true), // DE: AltGr+E = €
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Z", null, null, null, 0x1C, false, false), // DE: Z (not Y)
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("Ü", null, null, null, 0x2F, false, false), // DE: Ü
                new BasicKeyMapping("+", "*", "~", null, 0x30, true, true), // DE: Shift=*, AltGr=~
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter top part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, null, null, 0x04, false, false),
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping("Ö", null, null, null, 0x33, false, false), // DE: Ö
                new BasicKeyMapping("Ä", null, null, null, 0x34, false, false), // DE: Ä
                new BasicKeyMapping("#", "'", null, null, 0x31, false, true), // DE: main=#, AltGr='
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter bottom part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, null, null, 0xE1, false, false), // Left Shift
                new BasicKeyMapping("<", ">", "|", null, 0x64, false, true), // DE: </\> key next to left Shift, AltGr=|
                new BasicKeyMapping("Y", null, null, null, 0x1D, false, false), // DE: Y (not Z)
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping("M", null, "µ", null, 0x10, false, true), // DE: AltGr+M = µ
                new BasicKeyMapping(",", ";", null, null, 0x36, true, false), // DE: Shift=;
                new BasicKeyMapping(".", ":", null, null, 0x37, true, false), // DE: Shift=:
                new BasicKeyMapping("-", "_", null, null, 0x38, true, false), // DE: Shift=_
                new BasicKeyMapping("Shift", null, null, null, 0xE5, false, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
            };
        }
    },

    ES_SPAIN_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("º", "ª", "\\", null, 0x35, true, true), // Spain: main=º, Shift=ª, AltGr=\
                new BasicKeyMapping("1", "!", "|", null, 0x1E, true, true), // Spain: Shift=!, AltGr=|
                new BasicKeyMapping("2", "\"", "@", null, 0x1F, true, true), // Spain: Shift=", AltGr=@
                new BasicKeyMapping("3", "·", "#", null, 0x20, true, true), // Spain: Shift=·, AltGr=#
                new BasicKeyMapping("4", "$", "~", null, 0x21, true, true), // Spain: Shift=$, AltGr=~
                new BasicKeyMapping("5", "%", "€", null, 0x22, true, true), // Spain: Shift=%, AltGr=€
                new BasicKeyMapping("6", "&", "¬", null, 0x23, true, true), // Spain: Shift=&, AltGr=¬
                new BasicKeyMapping("7", "/", null, null, 0x24, true, false), // Spain: Shift=/
                new BasicKeyMapping("8", "(", null, null, 0x25, true, false),
                new BasicKeyMapping("9", ")", null, null, 0x26, true, false),
                new BasicKeyMapping("0", "=", null, null, 0x27, true, false), // Spain: Shift==
                new BasicKeyMapping("'", "?", null, null, 0x2D, true, false), // Spain: main=', Shift=?
                new BasicKeyMapping("¡", "¿", null, null, 0x2E, true, false), // Spain: Shift=¿
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("Q", null, null, null, 0x14, false, false),
                new BasicKeyMapping("W", null, null, null, 0x1A, false, false),
                new BasicKeyMapping("E", null, "€", null, 0x08, false, true), // Spain: AltGr+E = €
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Y", null, null, null, 0x1C, false, false),
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("`", "^", "[", null, 0x2F, true, true), // Spain: main=`, Shift=^, AltGr=[
                new BasicKeyMapping("+", "*", "]", null, 0x30, true, true), // Spain: Shift=*, AltGr=]
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter top part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, null, null, 0x04, false, false),
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping("Ñ", null, null, null, 0x33, false, false), // Spain: Ñ key
                new BasicKeyMapping("´", "¨", "{", null, 0x34, true, true), // Spain: main=´, Shift=¨, AltGr={
                new BasicKeyMapping("ç", "Ç", "}", null, 0x31, true, true), // Spain: main=ç, Shift=Ç, AltGr=}
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false) // L-shape Enter bottom part
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, null, null, 0xE1, false, false), // Left Shift
                new BasicKeyMapping("<", ">", null, null, 0x64, false, false), // Spain: </\> key next to left Shift
                new BasicKeyMapping("Z", null, null, null, 0x1D, false, false),
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping("M", null, null, null, 0x10, false, false),
                new BasicKeyMapping(",", ";", null, null, 0x36, true, false), // Spain: Shift=;
                new BasicKeyMapping(".", ":", null, null, 0x37, true, false), // Spain: Shift=:
                new BasicKeyMapping("-", "_", null, null, 0x38, true, false), // Spain: Shift=_
                new BasicKeyMapping("Shift", null, null, null, 0xE5, false, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
            };
        }
    },

    JP_JIS {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("半/全", null, null, null, 0x35, false, false),
                new BasicKeyMapping("1", "!", null, "ぬ", 0x1E, true, false),
                new BasicKeyMapping("2", "\"", null, "ふ", 0x1F, true, false),
                new BasicKeyMapping("3", "#", null, "あ", 0x20, true, false),
                new BasicKeyMapping("4", "$", null, "う", 0x21, true, false),
                new BasicKeyMapping("5", "%", null, "え", 0x22, true, false),
                new BasicKeyMapping("6", "&", null, "お", 0x23, true, false),
                new BasicKeyMapping("7", "'", null, "や", 0x24, true, false),
                new BasicKeyMapping("8", "(", null, "ゆ", 0x25, true, false),
                new BasicKeyMapping("9", ")", null, "よ", 0x26, true, false),
                new BasicKeyMapping("0", "~", null, "わ", 0x27, true, false),
                new BasicKeyMapping("-", "=", null, "ほ", 0x2D, true, false),
                new BasicKeyMapping("^", "¯", null, "へ", 0x2E, true, false),
                new BasicKeyMapping("¥", "|", null, "_", 0x89, true, false),
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("Q", null, null, "た", 0x14, false, false),
                new BasicKeyMapping("W", null, null, "て", 0x1A, false, false),
                new BasicKeyMapping("E", null, null, "い", 0x08, false, false),
                new BasicKeyMapping("R", null, null, "す", 0x15, false, false),
                new BasicKeyMapping("T", null, null, "か", 0x17, false, false),
                new BasicKeyMapping("Y", null, null, "ん", 0x1C, false, false),
                new BasicKeyMapping("U", null, null, "な", 0x18, false, false),
                new BasicKeyMapping("I", null, null, "に", 0x0C, false, false),
                new BasicKeyMapping("O", null, null, "ら", 0x12, false, false),
                new BasicKeyMapping("P", null, null, "せ", 0x13, false, false),
                new BasicKeyMapping("@", ".", null, "、", 0x2F, true, false),
                new BasicKeyMapping("[", "{", null, "。", 0x30, true, false),
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, null, "ち", 0x04, false, false),
                new BasicKeyMapping("S", null, null, "と", 0x16, false, false),
                new BasicKeyMapping("D", null, null, "し", 0x07, false, false),
                new BasicKeyMapping("F", null, null, "は", 0x09, false, false),
                new BasicKeyMapping("G", null, null, "き", 0x0A, false, false),
                new BasicKeyMapping("H", null, null, "く", 0x0B, false, false),
                new BasicKeyMapping("J", null, null, "ま", 0x0D, false, false),
                new BasicKeyMapping("K", null, null, "の", 0x0E, false, false),
                new BasicKeyMapping("L", null, null, "り", 0x0F, false, false),
                new BasicKeyMapping("+", ";", null, "れ", 0x33, true, false),
                new BasicKeyMapping("*", ":", null, "け", 0x34, true, false),
                new BasicKeyMapping("]", "}", null, "む", 0x32, true, false),
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, null, null, 0xE1, false, false),
                new BasicKeyMapping("Z", null, null, "つ", 0x1D, false, false),
                new BasicKeyMapping("X", null, null, "さ", 0x1B, false, false),
                new BasicKeyMapping("C", null, null, "そ", 0x06, false, false),
                new BasicKeyMapping("V", null, null, "ひ", 0x19, false, false),
                new BasicKeyMapping("B", null, null, "こ", 0x05, false, false),
                new BasicKeyMapping("N", null, null, "み", 0x11, false, false),
                new BasicKeyMapping("M", null, null, "も", 0x10, false, false),
                new BasicKeyMapping(",", "<", null, "ね", 0x36, true, false),
                new BasicKeyMapping(".", ">", null, "る", 0x37, true, false),
                new BasicKeyMapping("/", "?", null, "め", 0x38, true, false),
                new BasicKeyMapping("\\", "_", null, "ろ", 0x87, false, false),
                new BasicKeyMapping("Shift", null, null, null, 0xE5, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false),
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false),
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false),
                new BasicKeyMapping("無変換", null, null, null, 0x8B, false, false),
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("変換", null, null, null, 0x8A, false, false),
                new BasicKeyMapping("カナ", null, null, null, 0x88, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false),
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false),
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false),
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false),
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false),
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false),
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)
            };
        }
    },

    DK_QWERTY {
        @Override
        public @NonNull BasicKeyMapping[] getNumberRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("½", "§", null, null, 0x35, true, false),
                new BasicKeyMapping("1", "!", null, null, 0x1E, true, false),
                new BasicKeyMapping("2", "\"", "@", null, 0x1F, true, true),
                new BasicKeyMapping("3", "#", "£", null, 0x20, true, true),
                new BasicKeyMapping("4", "¤", "$", null, 0x21, true, true),
                new BasicKeyMapping("5", "%", "€", null, 0x22, true, true),
                new BasicKeyMapping("6", "&", null, null, 0x23, true, false),
                new BasicKeyMapping("7", "/", "{", null, 0x24, true, true),
                new BasicKeyMapping("8", "(", "[", null, 0x25, true, true),
                new BasicKeyMapping("9", ")", "]", null, 0x26, true, true),
                new BasicKeyMapping("0", "=", "}", null, 0x27, true, true),
                new BasicKeyMapping("+", "?", null, null, 0x2D, true, true),
                new BasicKeyMapping("´", "`", "|", null, 0x2E, true, true),
                new BasicKeyMapping("⌫", null, null, null, 0x2A, false, false) // Backspace
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow1Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Tab", null, null, null, 0x2B, false, false),
                new BasicKeyMapping("Q", null, null, null, 0x14, false, false),
                new BasicKeyMapping("W", null, null, null, 0x1A, false, false),
                new BasicKeyMapping("E", null, null, "€", 0x08, false, true),
                new BasicKeyMapping("R", null, null, null, 0x15, false, false),
                new BasicKeyMapping("T", null, null, null, 0x17, false, false),
                new BasicKeyMapping("Y", null, null, null, 0x1C, false, false),
                new BasicKeyMapping("U", null, null, null, 0x18, false, false),
                new BasicKeyMapping("I", null, null, null, 0x0C, false, false),
                new BasicKeyMapping("O", null, null, null, 0x12, false, false),
                new BasicKeyMapping("P", null, null, null, 0x13, false, false),
                new BasicKeyMapping("å", "Å", null, null, 0x2F, true, false),
                new BasicKeyMapping("¨", "^", "~", null, 0x30, true, true),
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow2Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("A", null, null, null, 0x04, false, false),
                new BasicKeyMapping("S", null, null, null, 0x16, false, false),
                new BasicKeyMapping("D", null, null, null, 0x07, false, false),
                new BasicKeyMapping("F", null, null, null, 0x09, false, false),
                new BasicKeyMapping("G", null, null, null, 0x0A, false, false),
                new BasicKeyMapping("H", null, null, null, 0x0B, false, false),
                new BasicKeyMapping("J", null, null, null, 0x0D, false, false),
                new BasicKeyMapping("K", null, null, null, 0x0E, false, false),
                new BasicKeyMapping("L", null, null, null, 0x0F, false, false),
                new BasicKeyMapping("æ", "Æ", null, null, 0x33, true, false),
                new BasicKeyMapping("ø", "Ø", null, null, 0x34, true, false),
                new BasicKeyMapping("'", "*", null, null, 0x31, true, false),
                new BasicKeyMapping("Enter", null, null, null, 0x28, false, false)
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getQwertyRow3Mappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Shift", null, null, null, 0xE1, false, false), // Left Shift
                new BasicKeyMapping("<", ">", "\\", null, 0x64, true, true),
                new BasicKeyMapping("Z", null, null, null, 0x1D, false, false),
                new BasicKeyMapping("X", null, null, null, 0x1B, false, false),
                new BasicKeyMapping("C", null, null, null, 0x06, false, false),
                new BasicKeyMapping("V", null, null, null, 0x19, false, false),
                new BasicKeyMapping("B", null, null, null, 0x05, false, false),
                new BasicKeyMapping("N", null, null, null, 0x11, false, false),
                new BasicKeyMapping("M", null, "µ", null, 0x10, false, true),
                new BasicKeyMapping(",", ";", null, null, 0x36, true, false),
                new BasicKeyMapping(".", ":", null, null, 0x37, true, false),
                new BasicKeyMapping("-", "_", null, null, 0x38, true, false),
                new BasicKeyMapping("Shift", null, null, null, 0xE5, false, false) // Right Shift
            };
        }

        @Override
        public @NonNull BasicKeyMapping[] getBottomRowMappings() {
            return new BasicKeyMapping[] {
                new BasicKeyMapping("Ctrl", null, null, null, 0xE0, false, false), // Left Ctrl
                new BasicKeyMapping("Win", null, null, null, 0xE3, false, false), // Left Win
                new BasicKeyMapping("Alt", null, null, null, 0xE2, false, false), // Left Alt
                new BasicKeyMapping("Space", null, null, null, 0x2C, false, false),
                new BasicKeyMapping("AltGr", null, null, null, 0xE6, false, false), // Right Alt (AltGr)
                new BasicKeyMapping("Win", null, null, null, 0xE7, false, false), // Right Win
                new BasicKeyMapping("Menu", null, null, null, 0x65, false, false), // Application key
                new BasicKeyMapping("Ctrl", null, null, null, 0xE4, false, false), // Right Ctrl
                new BasicKeyMapping("Left", null, null, null, 0x50, false, false), // Left arrow
                new BasicKeyMapping("Up", null, null, null, 0x52, false, false), // Up arrow
                new BasicKeyMapping("Right", null, null, null, 0x4F, false, false), // Right arrow
                new BasicKeyMapping("Down", null, null, null, 0x51, false, false)  // Down arrow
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
        public final String kanaHint;   // Kana hint for Japanese layout (e.g. "ぬ", can be null)
        public final int hidCode;       // USB HID usage code (e.g. 0x1E)
        public final boolean needsShift; // Whether Shift key is needed for this mapping
        public final boolean needsAltGr; // Whether AltGr key is needed for this mapping (e.g. for €)

        public BasicKeyMapping(String label, String hint, int hidCode, boolean needsShift) {
            this(label, hint, null, null, hidCode, needsShift, false);
        }

        public BasicKeyMapping(String label, String hint, int hidCode, boolean needsShift, boolean needsAltGr) {
            this(label, hint, null, null, hidCode, needsShift, needsAltGr);
        }

        public BasicKeyMapping(String label, String hint, String altGrHint, int hidCode, boolean needsShift, boolean needsAltGr) {
            this(label, hint, altGrHint, null, hidCode, needsShift, needsAltGr);
        }

        public BasicKeyMapping(String label, String hint, String altGrHint, String kanaHint, int hidCode, boolean needsShift, boolean needsAltGr) {
            this.label = label;
            this.hint = hint;
            this.altGrHint = altGrHint;
            this.kanaHint = kanaHint;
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