package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.keyboard.Modifier;

// KM Basic and KM Pro both build their keys through this one enum, so a modifier is defined
// once for both product lines; CH9329MSKBMap is only the raw CH9329 frame table.

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * OS-specific "type an arbitrary code point" sequences.
 *
 * <p>Used only when a layout genuinely has no way to produce a character. The rules are the
 * ones each host actually implements:
 *
 * <ul>
 *   <li><b>macOS</b> - hold Option while typing four hex digits (Unicode Hex Input);</li>
 *   <li><b>Linux</b> - Ctrl+Shift+U, the hex digits, then Enter;</li>
 *   <li><b>Windows</b> - Alt plus the decimal code on the numeric keypad. This only works up
 *       to {@code 0xFF}; anything above that is reported as unsupported rather than typed
 *       as the wrong character.</li>
 * </ul>
 *
 * <p>Every sequence is expressed as plain {@link KeyStroke}s, so the player stays generic and
 * the sequences can be asserted in unit tests.
 */
public final class UnicodeEntry {

    /** Highest code point Windows Alt codes can express. */
    public static final int WINDOWS_ALT_CODE_MAX = 0xFF;

    /** Hex entry is four digits by definition, so the BMP is the hard ceiling there. */
    private static final int HEX_ENTRY_MAX = 0xFFFF;

    private static final int HID_U = 0x18;
    private static final int HID_ENTER = 0x28;

    /**
     * One ordered sequence.
     *
     * <p>{@code keepModifiers} is what makes Alt codes and Option-hex work: the modifier has to
     * stay asserted across several key reports, so the player must not send an
     * all-keys-released report between the strokes.
     */
    public static final class Sequence {
        @NonNull public final List<KeyStroke> strokes;
        public final boolean keepModifiers;
        public final boolean releaseAtEnd;
        public final int trailingDelayMs;

        Sequence(@NonNull List<KeyStroke> strokes, boolean keepModifiers, boolean releaseAtEnd,
                 int trailingDelayMs) {
            this.strokes = Collections.unmodifiableList(strokes);
            this.keepModifiers = keepModifiers;
            this.releaseAtEnd = releaseAtEnd;
            this.trailingDelayMs = trailingDelayMs;
        }

        /** Appends this sequence as exactly one progress unit. */
        public void appendTo(@NonNull KeyPlan.Builder plan) {
            for (int i = 0; i < strokes.size(); i++) {
                boolean last = i == strokes.size() - 1;
                KeyStroke stroke = strokes.get(i);
                if (keepModifiers) {
                    if (last) {
                        // The last key press is what closes the progress unit; releaseAtEnd only
                        // decides whether the modifier is dropped right afterwards.
                        plan.endUnitHeld(stroke);
                    } else {
                        plan.chord(stroke);
                    }
                } else if (last) {
                    plan.endUnit(stroke);
                } else {
                    plan.stroke(stroke);
                }
            }
            if (releaseAtEnd) {
                plan.releaseAll();
            }
            plan.delay(trailingDelayMs);
        }
    }

    private UnicodeEntry() {
    }

    /**
     * Builds the sequence for {@code codePoint} on {@code os}.
     *
     * @return the sequence, or {@code null} when this OS cannot type that code point at all
     */
    @Nullable
    public static Sequence forCodePoint(int codePoint, @NonNull TargetOs os) {
        if (codePoint < 0x20 || codePoint > 0x10FFFF) {
            return null;
        }
        switch (os) {
            case WINDOWS:
                return windows(codePoint);
            case LINUX:
                return linux(codePoint);
            case MACOS:
            default:
                return macOs(codePoint);
        }
    }

    private static Sequence macOs(int codePoint) {
        if (codePoint > HEX_ENTRY_MAX) {
            return null;
        }
        List<KeyStroke> strokes = new ArrayList<>();
        // Option is asserted from the first digit onwards and only released at the end, which
        // is how Unicode Hex Input recognises the sequence.
        strokes.add(new KeyStroke(Modifier.LEFT_ALT, 0));
        for (char digit : hexDigits(codePoint)) {
            int hid = hexCharToHidCode(digit);
            if (hid < 0) {
                return null;
            }
            strokes.add(new KeyStroke(Modifier.LEFT_ALT, hid));
        }
        return new Sequence(strokes, true, true, 0);
    }

    private static Sequence linux(int codePoint) {
        if (codePoint > HEX_ENTRY_MAX) {
            return null;
        }
        List<KeyStroke> strokes = new ArrayList<>();
        strokes.add(new KeyStroke(Modifier.LEFT_CTRL.mask | Modifier.LEFT_SHIFT.mask, HID_U));
        for (char digit : hexDigits(codePoint)) {
            int hid = hexCharToHidCode(digit);
            if (hid < 0) {
                return null;
            }
            strokes.add(KeyStroke.of(hid));
        }
        strokes.add(KeyStroke.of(HID_ENTER));
        // Give the input method a moment to commit before the next unit starts.
        return new Sequence(strokes, false, false, 80);
    }

    private static Sequence windows(int codePoint) {
        if (codePoint > WINDOWS_ALT_CODE_MAX) {
            return null;
        }
        // Alt+0ddd: the leading zero selects the code page 1252 interpretation, which is
        // where the accented Latin characters live. The first report already contains the
        // first digit, so Windows never sees a bare Alt press (that would open the menu bar).
        String decimal = String.format(Locale.ROOT, "%04d", codePoint);
        List<KeyStroke> strokes = new ArrayList<>();
        for (char digit : decimal.toCharArray()) {
            int hid = numpadKeyCode(digit);
            if (hid < 0) {
                return null;
            }
            strokes.add(new KeyStroke(Modifier.LEFT_ALT, hid));
        }
        return new Sequence(strokes, true, true, 120);
    }

    @NonNull
    private static char[] hexDigits(int codePoint) {
        return String.format(Locale.ROOT, "%04x", codePoint).toCharArray();
    }

    /** HID usages for the digit row, used by macOS and Linux hex entry. */
    static int hexCharToHidCode(char c) {
        switch (c) {
            case '0':
                return 0x27;
            case '1':
                return 0x1E;
            case '2':
                return 0x1F;
            case '3':
                return 0x20;
            case '4':
                return 0x21;
            case '5':
                return 0x22;
            case '6':
                return 0x23;
            case '7':
                return 0x24;
            case '8':
                return 0x25;
            case '9':
                return 0x26;
            case 'a':
                return 0x04;
            case 'b':
                return 0x05;
            case 'c':
                return 0x06;
            case 'd':
                return 0x07;
            case 'e':
                return 0x08;
            case 'f':
                return 0x09;
            default:
                return -1;
        }
    }

    /** HID usages for the numeric keypad, required by Windows Alt codes. */
    static int numpadKeyCode(char c) {
        switch (c) {
            case '0':
                return 0x62;
            case '1':
                return 0x59;
            case '2':
                return 0x5A;
            case '3':
                return 0x5B;
            case '4':
                return 0x5C;
            case '5':
                return 0x5D;
            case '6':
                return 0x5E;
            case '7':
                return 0x5F;
            case '8':
                return 0x60;
            case '9':
                return 0x61;
            default:
                return -1;
        }
    }
}
