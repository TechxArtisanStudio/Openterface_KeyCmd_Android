package com.openterface.keymod.keyboard;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * Basic keyboard layouts for KM Basic (US QWERTY, UK QWERTY, Italian QWERTY, Latin American Spanish QWERTY, German QWERTZ, French AZERTY, Belgium AZERTY, Spain Spanish QWERTY, Japanese JIS, Danish QWERTY).
 * <p>
 * This enum defines the key bindings for different keyboard layouts that KM Basic supports.
 * Each layout provides bindings for all key rows: number row, QWERTY rows, and bottom row.
 */
public enum BasicKeyboardLayout {
    US_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // (` ~) - simple with shift
                kb(0x35, "`", "~", null, null),
                // (1 !) through (0 )) - simple with shift
                kb(0x1E, "1", "!", null, null),
                kb(0x1F, "2", "@", null, null),
                kb(0x20, "3", "#", null, null),
                kb(0x21, "4", "$", null, null),
                kb(0x22, "5", "%", null, null),
                kb(0x23, "6", "^", null, null),
                kb(0x24, "7", "&", null, null),
                kb(0x25, "8", "*", null, null),
                kb(0x26, "9", "(", null, null),
                kb(0x27, "0", ")", null, null),
                kb(0x2D, "-", "_", null, null),
                kb(0x2E, "=", "+", null, null),
                // Backspace - no output
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                // Tab - no output
                kbMod(0x2B, "Tab"),
                // Letters Q-P - letter keys (lowercase base, uppercase shift)
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                kbLetter(0x08, "E"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // Symbols with shift
                kb(0x2F, "[", "{", null, null),
                kb(0x30, "]", "}", null, null),
                kb(0x31, "\\", "|", null, null)
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                // Letters A-L
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // Symbols with shift
                kb(0x33, ";", ":", null, null),
                kb(0x34, "'", "\"", null, null),
                // Enter - no output
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                // Left Shift - modifier key
                kbMod(0xE1, "Shift"),
                // Letters Z-M
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                // Symbols with shift
                kb(0x36, ",", "<", null, null),
                kb(0x37, ".", ">", null, null),
                kb(0x38, "/", "?", null, null),
                // Right Shift - modifier key
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                // Modifiers
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                // Space - has output
                kbSpace(),
                // AltGr (Right Alt)
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                // Arrow keys
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    UK_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // UK: main=`, Shift=¬, AltGr=¦
                kbAltGr(0x35, "`", "¬", "¦", null),
                kb(0x1E, "1", "!", null, null),
                // UK: Shift+2 = "
                kb(0x1F, "2", "\"", null, null),
                // UK: Shift+3 = £
                kb(0x20, "3", "£", null, null),
                // UK: Shift=$, AltGr=€
                kbAltGr(0x21, "4", "$", "€", null),
                kb(0x22, "5", "%", null, null),
                kb(0x23, "6", "^", null, null),
                kb(0x24, "7", "&", null, null),
                kb(0x25, "8", "*", null, null),
                kb(0x26, "9", "(", null, null),
                kb(0x27, "0", ")", null, null),
                kb(0x2D, "-", "_", null, null),
                kb(0x2E, "=", "+", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                // UK: AltGr+E = é
                kbAltGrLetter(0x08, "E", "é"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                kb(0x2F, "[", "{", null, null),
                kb(0x30, "]", "}", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                kb(0x33, ";", ":", null, null),
                // UK: Shift+' = @
                kb(0x34, "'", "@", null, null),
                // UK: # ~ key (no shift needed, base is #)
                kb(0x32, "#", "~", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // UK: Non-US \ | key next to left Shift
                kb(0x64, "\\", "|", null, null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                kb(0x36, ",", "<", null, null),
                kb(0x37, ".", ">", null, null),
                kb(0x38, "/", "?", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    AU_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // AU: same as UK but Shift+3 = £, Shift+4 = $
                kbAltGr(0x35, "`", "¬", "¦", null),
                kb(0x1E, "1", "!", null, null),
                kb(0x1F, "2", "\"", null, null),
                kb(0x20, "3", "£", null, null),
                // AU: Shift+4 = $ (same as US), AltGr+4 = €
                kbAltGr(0x21, "4", "$", "€", null),
                kb(0x22, "5", "%", null, null),
                kb(0x23, "6", "^", null, null),
                kb(0x24, "7", "&", null, null),
                kb(0x25, "8", "*", null, null),
                kb(0x26, "9", "(", null, null),
                kb(0x27, "0", ")", null, null),
                kb(0x2D, "-", "_", null, null),
                kb(0x2E, "=", "+", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                // AU: AltGr+E = €
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                kb(0x2F, "[", "{", null, null),
                kb(0x30, "]", "}", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                kb(0x33, ";", ":", null, null),
                // AU: Shift+' = @ (same as UK)
                kb(0x34, "'", "@", null, null),
                // AU: # ~ key
                kb(0x32, "#", "~", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // AU: Non-US \ | key next to left Shift (ISO layout)
                kb(0x64, "\\", "|", null, null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                kb(0x36, ",", "<", null, null),
                kb(0x37, ".", ">", null, null),
                kb(0x38, "/", "?", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    IT_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // IT: main=\, Shift=|
                kb(0x35, "\\", "|", null, null),
                kb(0x1E, "1", "!", null, null),
                // IT: Shift="
                kb(0x1F, "2", "\"", null, null),
                // IT: Shift=£
                kb(0x20, "3", "£", null, null),
                // IT: Shift=$
                kb(0x21, "4", "$", null, null),
                // IT: Shift=%, AltGr=€
                kbAltGr(0x22, "5", "%", "€", null),
                kb(0x23, "6", "&", null, null),
                // IT: Shift=/
                kb(0x24, "7", "/", null, null),
                kb(0x25, "8", "(", null, null),
                kb(0x26, "9", ")", null, null),
                // IT: Shift==
                kb(0x27, "0", "=", null, null),
                // IT: main=', Shift=?
                kb(0x2D, "'", "?", null, null),
                // IT: main=ì, Shift=^
                kb(0x2E, "ì", "^", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                // IT: AltGr+E = €
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // IT: main=è, Shift=é, AltGr=[
                kbShiftAltGr(0x2F, "è", "é", "[", null),
                // IT: main=+, Shift=*, AltGr=]
                kbShiftAltGr(0x30, "+", "*", "]", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // IT: main=ò, Shift=ç, AltGr=@
                kbShiftAltGr(0x33, "ò", "ç", "@", null),
                // IT: main=à, Shift=°, AltGr=#
                kbShiftAltGr(0x34, "à", "°", "#", null),
                // IT: main=ù, Shift=§
                kb(0x32, "ù", "§", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // IT: </\> key next to left Shift
                kb(0x64, "<", ">", null, null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                // IT: Shift=;
                kb(0x36, ",", ";", null, null),
                // IT: Shift=:
                kb(0x37, ".", ":", null, null),
                // IT: Shift=_
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    ES_LATAM_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // LATAM: main=|, Shift=°, AltGr=¬
                kbShiftAltGr(0x35, "|", "°", "¬", null),
                kb(0x1E, "1", "!", null, null),
                // LATAM: Shift="
                kb(0x1F, "2", "\"", null, null),
                kb(0x20, "3", "#", null, null),
                kb(0x21, "4", "$", null, null),
                kb(0x22, "5", "%", null, null),
                kb(0x23, "6", "&", null, null),
                // LATAM: Shift=/
                kb(0x24, "7", "/", null, null),
                kb(0x25, "8", "(", null, null),
                kb(0x26, "9", ")", null, null),
                // LATAM: Shift==
                kb(0x27, "0", "=", null, null),
                // LATAM: main=', Shift=?, AltGr=\
                kbShiftAltGr(0x2D, "'", "?", "\\", null),
                // LATAM: Shift=¿
                kb(0x2E, "¡", "¿", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                // LATAM: AltGr+Q = @
                kbAltGrLetter(0x14, "Q", "@"),
                kbLetter(0x1A, "W"),
                kbLetter(0x08, "E"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // LATAM: dead key ´/¨
                kb(0x2F, "´", "¨", null, null),
                // LATAM: Shift=*, AltGr=~
                kbAltGr(0x30, "+", "*", "~", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // LATAM: Ñ key - letter with no shift
                kbLetter(0x33, "Ñ"),
                // LATAM: Shift={, AltGr=^
                kbShiftAltGr(0x34, "[", "{", "^", null),
                // LATAM: Shift=}, AltGr=¨
                kbShiftAltGr(0x31, "]", "}", "¨", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // LATAM: </\> key next to left Shift
                kb(0x64, "<", ">", null, null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                // LATAM: Shift=;
                kb(0x36, ",", ";", null, null),
                // LATAM: Shift=:
                kb(0x37, ".", ":", null, null),
                // LATAM: Shift=_
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    FR_AZERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // FR: main=²
                kbSimple(0x35, "²"),
                // FR: main=&, Shift=1
                kb(0x1E, "&", "1", null, null),
                // FR: main=é, Shift=2, AltGr=~
                kbAltGr(0x1F, "é", "2", "~", null),
                // FR: main=", Shift=3, AltGr=#
                kbAltGr(0x20, "\"", "3", "#", null),
                // FR: main=', Shift=4, AltGr={
                kbAltGr(0x21, "'", "4", "{", null),
                // FR: main=(, Shift=5, AltGr=[
                kbAltGr(0x22, "(", "5", "[", null),
                // FR: main=-, Shift=6, AltGr=|
                kbAltGr(0x23, "-", "6", "|", null),
                // FR: main=è, Shift=7, AltGr=`
                kbAltGr(0x24, "è", "7", "`", null),
                // FR: main=_, Shift=8, AltGr=\
                kbAltGr(0x25, "_", "8", "\\", null),
                // FR: main=ç, Shift=9, AltGr=^
                kbAltGr(0x26, "ç", "9", "^", null),
                // FR: main=à, Shift=0, AltGr=@
                kbAltGr(0x27, "à", "0", "@", null),
                // FR: main=), Shift=°, AltGr=]
                kbAltGr(0x2D, ")", "°", "]", null),
                // FR: main==, Shift=+, AltGr=}
                kbAltGr(0x2E, "=", "+", "}", null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                // FR: A (not Q)
                kbLetter(0x14, "A"),
                // FR: Z (not W)
                kbLetter(0x1A, "Z"),
                // FR: AltGr+E = €
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // FR: dead key ^/¨
                kb(0x2F, "^", "¨", null, null),
                // FR: main=$, Shift=£, AltGr=¤
                kbShiftAltGr(0x30, "$", "£", "¤", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                // FR: Q (not A)
                kbLetter(0x04, "Q"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // FR: M (not comma)
                kbLetter(0x33, "M"),
                // FR: main=ù, Shift=%
                kb(0x34, "ù", "%", null, null),
                // FR: main=*, Shift=µ
                kb(0x32, "*", "µ", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                // Left Shift (French: Maj)
                kbMod(0xE1, "Maj"),
                // FR: </\> key next to left Shift
                kb(0x64, "<", ">", null, null),
                // FR: W (not Z)
                kbLetter(0x1D, "W"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                // FR: main=,, Shift=?
                kb(0x10, ",", "?", null, null),
                // FR: main=;, Shift=.
                kb(0x36, ";", ".", null, null),
                // FR: main=:, Shift=/
                kb(0x37, ":", "/", null, null),
                // FR: main=!, Shift=§
                kb(0x38, "!", "§", null, null),
                // Right Shift (French: Maj)
                kbMod(0xE5, "Maj")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    BE_AZERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // BE: main=², Shift=³
                kb(0x35, "²", "³", null, null),
                // BE: main=&, Shift=1, AltGr=|
                kbAltGr(0x1E, "&", "1", "|", null),
                // BE: main=é, Shift=2, AltGr=@
                kbAltGr(0x1F, "é", "2", "@", null),
                // BE: main=", Shift=3, AltGr=#
                kbAltGr(0x20, "\"", "3", "#", null),
                // BE: main=', Shift=4
                kb(0x21, "'", "4", null, null),
                // BE: main=(, Shift=5
                kb(0x22, "(", "5", null, null),
                // BE: main=§, Shift=6, AltGr=^ (dead key)
                kbAltGr(0x23, "§", "6", "^", null),
                // BE: main=è, Shift=7
                kb(0x24, "è", "7", null, null),
                // BE: main=!, Shift=8
                kb(0x25, "!", "8", null, null),
                // BE: main=ç, Shift=9, AltGr={
                kbAltGr(0x26, "ç", "9", "{", null),
                // BE: main=à, Shift=0, AltGr=}
                kbAltGr(0x27, "à", "0", "}", null),
                // BE: main=), Shift=°
                kb(0x2D, ")", "°", null, null),
                kb(0x2E, "-", "_", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                // BE: A (not Q)
                kbLetter(0x14, "A"),
                // BE: Z (not W)
                kbLetter(0x1A, "Z"),
                // BE: AltGr+E = €
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // BE: dead key ^/¨, AltGr=[
                kbAltGr(0x2F, "^", "¨", "[", null),
                // BE: main=$, Shift=*, AltGr=]
                kbAltGr(0x30, "$", "*", "]", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "Q"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                kbLetter(0x33, "M"),
                // AltGr=´ (dead key)
                kbAltGr(0x34, "ù", "%", "´", null),
                // AltGr=` (dead key)
                kbAltGr(0x31, "µ", "£", "`", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                // Left Shift (French: Maj)
                kbMod(0xE1, "Maj"),
                // BE: </>, AltGr=\
                kbAltGr(0x64, "<", ">", "\\", null),
                // BE: W (not Z)
                kbLetter(0x1D, "W"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                // BE: main=,, Shift=?
                kb(0x10, ",", "?", null, null),
                // BE: main=;, Shift=.
                kb(0x36, ";", ".", null, null),
                // BE: main=:, Shift=/
                kb(0x37, ":", "/", null, null),
                // BE: main==, Shift=+
                kb(0x38, "=", "+", null, null),
                // Right Shift (French: Maj)
                kbMod(0xE5, "Maj")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    DE_QWERTZ {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // DE: main=^, Shift=°
                kb(0x35, "^", "°", null, null),
                kb(0x1E, "1", "!", null, null),
                // DE: Shift=", AltGr=²
                kbAltGr(0x1F, "2", "\"", "²", null),
                // DE: Shift=§, AltGr=³
                kbAltGr(0x20, "3", "§", "³", null),
                kb(0x21, "4", "$", null, null),
                kb(0x22, "5", "%", null, null),
                kb(0x23, "6", "&", null, null),
                // DE: Shift=/, AltGr={
                kbAltGr(0x24, "7", "/", "{", null),
                // DE: Shift=(, AltGr=[
                kbAltGr(0x25, "8", "(", "[", null),
                // DE: Shift=), AltGr=]
                kbAltGr(0x26, "9", ")", "]", null),
                // DE: Shift==, AltGr=}
                kbAltGr(0x27, "0", "=", "}", null),
                // DE: main=ß, Shift=?, AltGr=\
                kbShiftAltGr(0x2D, "ß", "?", "\\", null),
                // DE: Shift=`
                kb(0x2E, "´", "`", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                // DE: AltGr+Q = @
                kbAltGrLetter(0x14, "Q", "@"),
                kbLetter(0x1A, "W"),
                // DE: AltGr+E = €
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                // DE: Z (not Y)
                kbLetter(0x1C, "Z"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // DE: Ü - letter with no shift visible
                kbLetter(0x2F, "Ü"),
                // DE: Shift=*, AltGr=~
                kbAltGr(0x30, "+", "*", "~", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // DE: Ö - letter with no shift visible
                kbLetter(0x33, "Ö"),
                // DE: Ä - letter with no shift visible
                kbLetter(0x34, "Ä"),
                // DE: main=#, Shift='
                kb(0x31, "#", "'", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // DE: </\> key, AltGr=|
                kbAltGr(0x64, "<", ">", "|", null),
                // DE: Y (not Z)
                kbLetter(0x1D, "Y"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                // DE: AltGr+M = µ
                kbAltGrLetter(0x10, "M", "µ"),
                // DE: Shift=;
                kb(0x36, ",", ";", null, null),
                // DE: Shift=:
                kb(0x37, ".", ":", null, null),
                // DE: Shift=_
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    PT_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // PT: main=\, Shift=|
                kb(0x35, "\\", "|", null, null),
                kb(0x1E, "1", "!", null, null),
                // PT: Shift=", AltGr=@
                kbAltGr(0x1F, "2", "\"", "@", null),
                // PT: Shift=£, AltGr=#
                kbAltGr(0x20, "3", "£", "#", null),
                // PT: Shift=$, AltGr=§
                kbAltGr(0x21, "4", "$", "§", null),
                // PT: Shift=%
                kb(0x22, "5", "%", null, null),
                // PT: Shift=/
                kb(0x23, "6", "/", null, null),
                // PT: Shift=&, AltGr={
                kbAltGr(0x24, "7", "&", "{", null),
                // PT: Shift=*, AltGr=[
                kbAltGr(0x25, "8", "*", "[", null),
                // PT: Shift=(, AltGr=]
                kbAltGr(0x26, "9", "(", "]", null),
                // PT: Shift=), AltGr=}
                kbAltGr(0x27, "0", ")", "}", null),
                // PT: Shift=?, AltGr=\
                kb(0x2D, "'", "?", "\\", null),
                // PT: main=«, Shift=»
                kb(0x2E, "«", "»", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                // PT: AltGr+E = €
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // PT: main=+, Shift=*, AltGr=[
                kb(0x2F, "+", "*", null, null),
                // PT: main=´, Shift=`
                kb(0x30, "´", "`", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                // PT: AltGr+F = {
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // PT: main=ç, Shift=Ç
                kb(0x33, "ç", "Ç", null, null),
                // PT: main=º, Shift=ª
                kb(0x34, "º", "ª", null, null),
                // PT: main=~
                kb(0x31, "~", "^", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // PT: </\> key next to left Shift
                kb(0x64, "<", ">", null, null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                // PT: Shift=;
                kb(0x36, ",", ";", null, null),
                // PT: Shift=:
                kb(0x37, ".", ":", null, null),
                // PT: Shift=_
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    ES_SPAIN_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // Spain: main=º, Shift=ª, AltGr=\
                kbShiftAltGr(0x35, "º", "ª", "\\", null),
                // Spain: Shift=!, AltGr=|
                kbAltGr(0x1E, "1", "!", "|", null),
                // Spain: Shift=", AltGr=@
                kbAltGr(0x1F, "2", "\"", "@", null),
                // Spain: Shift=·, AltGr=#
                kbAltGr(0x20, "3", "·", "#", null),
                // Spain: Shift=$, AltGr=~
                kbAltGr(0x21, "4", "$", "~", null),
                // Spain: Shift=%, AltGr=€
                kbAltGr(0x22, "5", "%", "€", null),
                // Spain: Shift=&, AltGr=¬
                kbAltGr(0x23, "6", "&", "¬", null),
                // Spain: Shift=/
                kb(0x24, "7", "/", null, null),
                kb(0x25, "8", "(", null, null),
                kb(0x26, "9", ")", null, null),
                // Spain: Shift==
                kb(0x27, "0", "=", null, null),
                // Spain: main=', Shift=?
                kb(0x2D, "'", "?", null, null),
                // Spain: Shift=¿
                kb(0x2E, "¡", "¿", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                // Spain: AltGr+E = €
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // Spain: main=`, Shift=^, AltGr=[
                kbShiftAltGr(0x2F, "`", "^", "[", null),
                // Spain: Shift=*, AltGr=]
                kbAltGr(0x30, "+", "*", "]", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // Spain: Ñ key
                kbLetter(0x33, "Ñ"),
                // Spain: main=´, Shift=¨, AltGr={
                kbShiftAltGr(0x34, "´", "¨", "{", null),
                // Spain: main=ç, Shift=Ç, AltGr=}
                kbShiftAltGr(0x31, "ç", "Ç", "}", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // Spain: </\> key next to left Shift
                kb(0x64, "<", ">", null, null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                // Spain: Shift=;
                kb(0x36, ",", ";", null, null),
                // Spain: Shift=:
                kb(0x37, ".", ":", null, null),
                // Spain: Shift=_
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    JP_JIS {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // 半/全 - no output
                kbModKana(0x35, "半/全", null),
                // Number keys with kana hints
                kbKana(0x1E, "1", "!", "ぬ"),
                kbKana(0x1F, "2", "\"", "ふ"),
                kbKana(0x20, "3", "#", "あ"),
                kbKana(0x21, "4", "$", "う"),
                kbKana(0x22, "5", "%", "え"),
                kbKana(0x23, "6", "&", "お"),
                kbKana(0x24, "7", "'", "や"),
                kbKana(0x25, "8", "(", "ゆ"),
                kbKana(0x26, "9", ")", "よ"),
                // The JIS zero key has no upper half; Shift+0 types nothing on a real board.
                kbKana(0x27, "0", null, "わ"),
                kbKana(0x2D, "-", "=", "ほ"),
                // Shift+^ is the tilde position on JIS, not a macron.
                kbKana(0x2E, "^", "~", "へ"),
                // ¥ | with kana _
                kbKana(0x89, "¥", "|", "_"),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetterKana(0x14, "Q", "た"),
                kbLetterKana(0x1A, "W", "て"),
                kbLetterKana(0x08, "E", "い"),
                kbLetterKana(0x15, "R", "す"),
                kbLetterKana(0x17, "T", "か"),
                kbLetterKana(0x1C, "Y", "ん"),
                kbLetterKana(0x18, "U", "な"),
                kbLetterKana(0x0C, "I", "に"),
                kbLetterKana(0x12, "O", "ら"),
                kbLetterKana(0x13, "P", "せ"),
                // @ ` with kana 、
                kbKana(0x2F, "@", "`", "、"),
                // [ { with kana 。
                kbKana(0x30, "[", "{", "。"),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetterKana(0x04, "A", "ち"),
                kbLetterKana(0x16, "S", "と"),
                kbLetterKana(0x07, "D", "し"),
                kbLetterKana(0x09, "F", "は"),
                kbLetterKana(0x0A, "G", "き"),
                kbLetterKana(0x0B, "H", "く"),
                kbLetterKana(0x0D, "J", "ま"),
                kbLetterKana(0x0E, "K", "の"),
                kbLetterKana(0x0F, "L", "り"),
                // ; + with kana れ - the kana sits on the unshifted half, so ; must be base.
                kbKana(0x33, ";", "+", "れ"),
                // : * with kana け - same; the kana proves which level is which.
                kbKana(0x34, ":", "*", "け"),
                // ] } with kana む
                kbKana(0x32, "]", "}", "む"),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                kbLetterKana(0x1D, "Z", "つ"),
                kbLetterKana(0x1B, "X", "さ"),
                kbLetterKana(0x06, "C", "そ"),
                kbLetterKana(0x19, "V", "ひ"),
                kbLetterKana(0x05, "B", "こ"),
                kbLetterKana(0x11, "N", "み"),
                kbLetterKana(0x10, "M", "も"),
                // , < with kana ね
                kbKana(0x36, ",", "<", "ね"),
                // . > with kana る
                kbKana(0x37, ".", ">", "る"),
                // / ? with kana め
                kbKana(0x38, "/", "?", "め"),
                // \ _ with kana ろ
                kbKana(0x87, "\\", "_", "ろ"),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                // Japanese specific keys
                kbMod(0x8B, "無変換"),
                kbSpace(),
                kbMod(0x8A, "変換"),
                kbMod(0x88, "カナ"),
                kbMod(0xE6, "AltGr"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    DK_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                kb(0x35, "½", "§", null, null),
                kb(0x1E, "1", "!", null, null),
                // AltGr=@
                kbAltGr(0x1F, "2", "\"", "@", null),
                // AltGr=£
                kbAltGr(0x20, "3", "#", "£", null),
                // AltGr=$
                kbAltGr(0x21, "4", "¤", "$", null),
                // AltGr=€
                kbAltGr(0x22, "5", "%", "€", null),
                kb(0x23, "6", "&", null, null),
                // AltGr={
                kbAltGr(0x24, "7", "/", "{", null),
                // AltGr=[
                kbAltGr(0x25, "8", "(", "[", null),
                // AltGr=]
                kbAltGr(0x26, "9", ")", "]", null),
                // AltGr=}
                kbAltGr(0x27, "0", "=", "}", null),
                // AltGr=? (actually shift is ?, let me check... yes Shift=?)
                kb(0x2D, "+", "?", null, null),
                // AltGr=|
                kbAltGr(0x2E, "´", "`", "|", null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                // AltGr=€
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // å Å
                kb(0x2F, "å", "Å", null, null),
                // AltGr=~
                kbAltGr(0x30, "¨", "^", "~", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // æ Æ
                kb(0x33, "æ", "Æ", null, null),
                // ø Ø
                kb(0x34, "ø", "Ø", null, null),
                kb(0x31, "'", "*", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // AltGr=\
                kbAltGr(0x64, "<", ">", "\\", null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                // AltGr=µ
                kbAltGrLetter(0x10, "M", "µ"),
                kb(0x36, ",", ";", null, null),
                kb(0x37, ".", ":", null, null),
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    CH_QWERTZ {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // CH: main=§, Shift=°
                kb(0x35, "§", "°", null, null),
                kb(0x1E, "1", "+", null, null),
                // CH: Shift=", AltGr=²
                kbAltGr(0x1F, "2", "\"", "²", null),
                // CH: Shift=*, AltGr=³
                kbAltGr(0x20, "3", "*", "³", null),
                // CH: Shift=ç, AltGr=ⁿ (use ₣ as alt)
                kb(0x21, "4", "ç", null, null),
                kb(0x22, "5", "%", null, null),
                // CH: Shift=&
                kb(0x23, "6", "&", null, null),
                // CH: Shift=/
                kb(0x24, "7", "/", null, null),
                // CH: Shift=(
                kb(0x25, "8", "(", null, null),
                // CH: Shift=)
                kb(0x26, "9", ")", null, null),
                // CH: Shift==
                kb(0x27, "0", "=", null, null),
                // CH: main=', Shift=?, AltGr=|
                kbAltGr(0x2D, "'", "?", "|", null),
                // CH: main=^, Shift=`
                kb(0x2E, "^", "`", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                kbLetter(0x08, "E"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                // CH: Z (not Y)
                kbLetter(0x1C, "Z"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                // CH: main=ü, AltGr=[
                kb(0x2F, "ü", "Ü", null, null),
                // CH: main=¨ (dead), AltGr=]
                kbAltGr(0x30, "¨", "!", "]", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                // CH: main=ö
                kb(0x33, "ö", "Ö", null, null),
                // CH: main=ä
                kb(0x34, "ä", "Ä", null, null),
                // CH: main=$, AltGr=}
                kbAltGr(0x31, "$", "£", "}", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                // CH: </\> key, AltGr=\
                kb(0x64, "<", ">", null, null),
                // CH: Y (not Z)
                kbLetter(0x1D, "Y"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                // CH: AltGr+M = µ
                kbAltGrLetter(0x10, "M", "µ"),
                // CH: Shift=;
                kb(0x36, ",", ";", null, null),
                // CH: Shift=:
                kb(0x37, ".", ":", null, null),
                // CH: Shift=_
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    NORDIC_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // Nordic: main=§, Shift=½
                kb(0x35, "§", "½", null, null),
                kb(0x1E, "1", "!", null, null),
                kb(0x1F, "2", "\"", null, null),
                kb(0x20, "3", "#", null, null),
                // Nordic: Shift=¤
                kb(0x21, "4", "¤", null, null),
                kb(0x22, "5", "%", null, null),
                kb(0x23, "6", "&", null, null),
                kb(0x24, "7", "/", null, null),
                kb(0x25, "8", "(", null, null),
                kb(0x26, "9", ")", null, null),
                kb(0x27, "0", "=", null, null),
                kb(0x2D, "+", "?", null, null),
                kb(0x2E, "´", "`", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                // Nordic: AltGr+E = €
                kbAltGrLetter(0x08, "E", "€"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                kb(0x2F, "å", "Å", null, null),
                // Nordic: main=¨ (dead), AltGr=~
                kbAltGr(0x30, "¨", "^", "~", null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                kb(0x33, "æ", "Æ", null, null),
                kb(0x34, "ø", "Ø", null, null),
                kb(0x31, "'", "*", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                kb(0x64, "<", ">", null, null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                kb(0x36, ",", ";", null, null),
                kb(0x37, ".", ":", null, null),
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    },

    CA_QWERTY {
        @Override
        public @NonNull KeyBinding[] getNumberRowMappings() {
            return new KeyBinding[] {
                // Canadian CSA: main=#, Shift=|
                kb(0x35, "#", "|", null, null),
                // CA: Shift=1
                kb(0x1E, "1", "!", null, null),
                // CA: Shift=@ (double quote)
                kb(0x1F, "2", "\"", null, null),
                // CA: Shift=?
                kb(0x20, "3", "/", null, null),
                // CA: Shift=(
                kb(0x21, "4", "(", null, null),
                // CA: Shift=)
                kb(0x22, "5", ")", null, null),
                // CA: Shift==
                kb(0x23, "6", "=", null, null),
                // CA: Shift=*
                kb(0x24, "7", "*", null, null),
                // CA: Shift=-
                kb(0x25, "8", "'", null, null),
                // CA: Shift+_
                kb(0x26, "9", "+", null, null),
                // CA: Shift=\
                kb(0x27, "0", "\\", null, null),
                kb(0x2D, "^", "¨", null, null),
                kb(0x2E, "ç", "Ç", null, null),
                kbMod(0x2A, "⌫")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow1Mappings() {
            return new KeyBinding[] {
                kbMod(0x2B, "Tab"),
                kbLetter(0x14, "Q"),
                kbLetter(0x1A, "W"),
                kbLetter(0x08, "E"),
                kbLetter(0x15, "R"),
                kbLetter(0x17, "T"),
                kbLetter(0x1C, "Y"),
                kbLetter(0x18, "U"),
                kbLetter(0x0C, "I"),
                kbLetter(0x12, "O"),
                kbLetter(0x13, "P"),
                kb(0x2F, "é", "É", null, null),
                kb(0x30, "è", "È", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow2Mappings() {
            return new KeyBinding[] {
                kbLetter(0x04, "A"),
                kbLetter(0x16, "S"),
                kbLetter(0x07, "D"),
                kbLetter(0x09, "F"),
                kbLetter(0x0A, "G"),
                kbLetter(0x0B, "H"),
                kbLetter(0x0D, "J"),
                kbLetter(0x0E, "K"),
                kbLetter(0x0F, "L"),
                kb(0x33, ";", ":", null, null),
                kb(0x34, "à", "À", null, null),
                kb(0x32, "ù", "Ù", null, null),
                kbMod(0x28, "Enter")
            };
        }

        @Override
        public @NonNull KeyBinding[] getQwertyRow3Mappings() {
            return new KeyBinding[] {
                kbMod(0xE1, "Shift"),
                kb(0x64, "«", "»", null, null),
                kbLetter(0x1D, "Z"),
                kbLetter(0x1B, "X"),
                kbLetter(0x06, "C"),
                kbLetter(0x19, "V"),
                kbLetter(0x05, "B"),
                kbLetter(0x11, "N"),
                kbLetter(0x10, "M"),
                kb(0x36, ",", "<", null, null),
                kb(0x37, ".", ">", null, null),
                kb(0x38, "-", "_", null, null),
                kbMod(0xE5, "Shift")
            };
        }

        @Override
        public @NonNull KeyBinding[] getBottomRowMappings() {
            return new KeyBinding[] {
                kbMod(0xE0, "Ctrl"),
                kbMod(0xE3, "Win"),
                kbMod(0xE2, "Alt"),
                kbSpace(),
                kbMod(0xE6, "AltGr"),
                kbMod(0xE7, "Win"),
                kbMod(0x65, "Menu"),
                kbMod(0xE4, "Ctrl"),
                kbMod(0x50, "Left"),
                kbMod(0x52, "Up"),
                kbMod(0x4F, "Right"),
                kbMod(0x51, "Down")
            };
        }
    };

    // ==================== Helper methods for building KeyBindings ====================

    /**
     * Key with an explicit Shift and/or AltGr layer. This is the single implementation used by
     * every layout table; a layer action is only created when its label is present.
     * Pattern: base output = primaryLabel, shift output = shiftLabel, altGr output = altGrLabel
     */
    private static KeyBinding kb(int hidCode, String primaryLabel, String shiftLabel,
                                  String altGrLabel, String kanaLabel) {
        KeyBinding.Builder builder = KeyBinding.builder()
                .primaryHidCode(hidCode)
                .cap(primaryLabel, shiftLabel, altGrLabel, kanaLabel)
                .baseAction(KeyAction.simple(hidCode, primaryLabel));

        if (shiftLabel != null) {
            builder.shiftAction(KeyAction.withModifiers(hidCode, shiftLabel, Modifier.LEFT_SHIFT));
        }
        if (altGrLabel != null) {
            builder.altGrAction(KeyAction.withModifiers(hidCode, altGrLabel, Modifier.RIGHT_ALT));
        }
        return builder.build();
    }

    /**
     * Space bar: label is "Space", character output is a single space.
     */
    private static KeyBinding kbSpace() {
        return KeyBinding.builder()
                .primaryHidCode(0x2C)
                .cap(KeyCapInfo.primaryOnly("Space"))
                .baseAction(KeyAction.simple(0x2C, " "))
                .build();
    }

    /**
     * Key without shift/AltGr layers whose only output is a single character (e.g. ²).
     * The label must be the character itself; named keys (e.g. Space) need their own factory.
     */
    private static KeyBinding kbSimple(int hidCode, String label) {
        return KeyBinding.builder()
                .primaryHidCode(hidCode)
                .cap(KeyCapInfo.primaryOnly(label))
                .baseAction(KeyAction.simple(hidCode, label))
                .build();
    }

    /**
     * Letter key (lowercase base, uppercase shift).
     */
    private static KeyBinding kbLetter(int hidCode, String label) {
        return KeyBinding.Builder.letterKey(hidCode, label);
    }

    /**
     * Letter key with kana hint (Japanese).
     */
    private static KeyBinding kbLetterKana(int hidCode, String label, String kanaLabel) {
        String upper = label.toUpperCase(Locale.ROOT);
        String lower = label.toLowerCase(Locale.ROOT);
        return KeyBinding.builder()
                .primaryHidCode(hidCode)
                .cap(upper, null, null, kanaLabel)
                .baseAction(KeyAction.simple(hidCode, lower))
                .shiftAction(KeyAction.withModifiers(hidCode, upper, Modifier.LEFT_SHIFT))
                .build();
    }

    /**
     * Modifier key (no character output).
     */
    private static KeyBinding kbMod(int hidCode, String label) {
        return KeyBinding.Builder.modifierKey(hidCode, label);
    }

    /**
     * Modifier key with kana hint.
     */
    private static KeyBinding kbModKana(int hidCode, String label, String kanaLabel) {
        return KeyBinding.builder()
                .primaryHidCode(hidCode)
                .cap(new KeyCapInfo(label, null, null, kanaLabel))
                .baseAction(KeyAction.modifier(hidCode))
                .build();
    }

    /**
     * Key with an AltGr layer. Alias of {@link #kb} kept for readability of the layout tables.
     */
    private static KeyBinding kbAltGr(int hidCode, String primaryLabel, String shiftLabel,
                                       String altGrLabel, String kanaLabel) {
        return kb(hidCode, primaryLabel, shiftLabel, altGrLabel, kanaLabel);
    }

    /**
     * Letter key with AltGr output.
     */
    private static KeyBinding kbAltGrLetter(int hidCode, String label, String altGrLabel) {
        String upper = label.toUpperCase(Locale.ROOT);
        String lower = label.toLowerCase(Locale.ROOT);
        return KeyBinding.builder()
                .primaryHidCode(hidCode)
                .cap(upper, null, altGrLabel, null)
                .baseAction(KeyAction.simple(hidCode, lower))
                .shiftAction(KeyAction.withModifiers(hidCode, upper, Modifier.LEFT_SHIFT))
                .altGrAction(KeyAction.withModifiers(hidCode, altGrLabel, Modifier.RIGHT_ALT))
                .build();
    }

    /**
     * Key with both an explicit Shift and an AltGr layer.
     * Alias of {@link #kb} kept for readability of the layout tables.
     */
    private static KeyBinding kbShiftAltGr(int hidCode, String primaryLabel, String shiftLabel,
                                            String altGrLabel, String kanaLabel) {
        return kb(hidCode, primaryLabel, shiftLabel, altGrLabel, kanaLabel);
    }

    /**
     * Key with a shift layer and a kana hint (no AltGr layer).
     */
    private static KeyBinding kbKana(int hidCode, String primaryLabel, String shiftLabel,
                                      String kanaLabel) {
        return kb(hidCode, primaryLabel, shiftLabel, null, kanaLabel);
    }

    // ==================== Abstract methods ====================

    /**
     * Get the key bindings for the number row (`~!@#$%^&*()_+` and backspace).
     * @return Array of key bindings for the number row
     */
    public abstract @NonNull KeyBinding[] getNumberRowMappings();

    /**
     * Get the key bindings for the first QWERTY row (Tab, Q-P, [, ], \).
     * @return Array of key bindings for the first QWERTY row
     */
    public abstract @NonNull KeyBinding[] getQwertyRow1Mappings();

    /**
     * Get the key bindings for the second QWERTY row (A-L, ;, ', Enter).
     * @return Array of key bindings for the second QWERTY row
     */
    public abstract @NonNull KeyBinding[] getQwertyRow2Mappings();

    /**
     * Get the key bindings for the third QWERTY row (Shift, Z-M, ,, ., /, Shift).
     * @return Array of key bindings for the third QWERTY row
     */
    public abstract @NonNull KeyBinding[] getQwertyRow3Mappings();

    /**
     * Get the key bindings for the bottom row (modifier keys, space, arrow keys).
     * @return Array of key bindings for the bottom row
     */
    public abstract @NonNull KeyBinding[] getBottomRowMappings();
}