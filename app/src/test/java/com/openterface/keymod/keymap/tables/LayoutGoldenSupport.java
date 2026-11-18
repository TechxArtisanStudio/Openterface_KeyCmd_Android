package com.openterface.keymod.keymap.tables;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutTable;

import java.util.Collections;

/**
 * Assertions the per-language golden tests share.
 *
 * <p>Each language fixture states what its table must produce; the checks here are the ones that
 * apply to every language and would be pure boilerplate to repeat eight times. They are the
 * executable form of the contract in {@code docs/KEYBOARD_LAYOUTS.md}: a character that is on a
 * key cap must be sendable, a character may not be claimed twice, and every letter must have a
 * cap somewhere inside the phone frame.
 */
public final class LayoutGoldenSupport {

    /** HID positions the phone frames show besides the ANSI letter block. */
    private static final int[] FRAME_PUNCTUATION = {0x36, 0x37, 0x38};

    private LayoutGoldenSupport() {
    }

    /** Asserts the exact stroke sequence a language produces for one character. */
    public static void assertStrokes(LayoutTable table, char c, KeyStroke... expected) {
        KeyStroke[] actual = table.resolve(c);
        assertNotNull(table.id().prefId() + " cannot produce '" + c + "'", actual);
        assertArrayEquals(table.id().prefId() + " sends the wrong sequence for '" + c + "'",
                expected, actual);
    }

    /** Asserts that every character of {@code characters} can be typed on this layout. */
    public static void assertResolves(LayoutTable table, String characters) {
        StringBuilder missing = new StringBuilder();
        for (int i = 0; i < characters.length(); i++) {
            char c = characters.charAt(i);
            if (table.resolve(c) == null) {
                missing.append(c);
            }
        }
        assertEquals(table.id().prefId() + ": characters the layout cannot produce",
                "", missing.toString());
    }

    /**
     * Asserts that the table refuses to guess. A character listed here has no confirmed
     * position on this layout, so it must go to the OS Unicode fallback instead of being
     * typed with a key that produces something else on the host.
     */
    public static void assertNotProduced(LayoutTable table, String characters) {
        StringBuilder produced = new StringBuilder();
        for (int i = 0; i < characters.length(); i++) {
            char c = characters.charAt(i);
            if (table.resolve(c) != null) {
                produced.append(c);
            }
        }
        assertEquals(table.id().prefId() + ": characters the table must not guess",
                "", produced.toString());
    }

    public static void assertNoDuplicates(LayoutTable table) {
        assertEquals(table.id().prefId() + ": a character printed on two positions",
                Collections.emptyList(), table.duplicateCharacters());
    }

    /**
     * Everything a long press offers must be typeable. The overlay copies declared candidates
     * verbatim, so a single typo in an {@code alternates} string would paint a glyph that the
     * pipeline then refuses to send.
     */
    public static void assertEveryAlternateIsSendable(LayoutTable table) {
        StringBuilder bad = new StringBuilder();
        for (LayoutCell cell : table.cells()) {
            String declared = cell.alternates;
            if (declared == null) {
                continue;
            }
            for (String token : declared.split(",")) {
                String trimmed = token.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (trimmed.length() != 1 || table.resolve(trimmed.charAt(0)) == null) {
                    if (bad.length() > 0) {
                        bad.append(' ');
                    }
                    bad.append(trimmed);
                }
            }
        }
        assertEquals(table.id().prefId() + ": candidates a long press cannot send",
                "", bad.toString());
    }

    /**
     * Every letter needs a cap the frame actually shows. AZERTY layouts reach {@code m} at
     * 0x33, which no frame has, so the letter has to be folded onto a neighbouring cell;
     * without the fold a French or Belgian user cannot type {@code m} at all.
     */
    public static void assertEveryLetterHasACapOnAPhoneFrame(LayoutTable table) {
        StringBuilder unreachable = new StringBuilder();
        for (char letter = 'a'; letter <= 'z'; letter++) {
            if (!isOnAVisibleCell(table, letter)
                    && !isOnAVisibleCell(table, Character.toUpperCase(letter))) {
                unreachable.append(letter);
            }
        }
        assertEquals(table.id().prefId() + ": letters with no cap on a phone frame",
                "", unreachable.toString());
    }

    private static boolean isOnAVisibleCell(LayoutTable table, char wanted) {
        for (int hid = 0x04; hid <= 0x1D; hid++) {
            if (isOnCell(table, hid, wanted)) {
                return true;
            }
        }
        for (int hid : FRAME_PUNCTUATION) {
            if (isOnCell(table, hid, wanted)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOnCell(LayoutTable table, int hid, char wanted) {
        LayoutCell cell = table.cell(hid);
        if (cell == null) {
            return false;
        }
        if (cell.base == wanted || cell.shift == wanted
                || cell.altGr == wanted || cell.altGrShift == wanted) {
            return true;
        }
        if (cell.alternates == null) {
            return false;
        }
        for (String token : cell.alternates.split(",")) {
            String trimmed = token.trim();
            if (trimmed.length() == 1 && trimmed.charAt(0) == wanted) {
                return true;
            }
        }
        return false;
    }
}
