package com.openterface.keymod.keymap;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.tables.LayoutTableUS;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Golden fixture for the US table. These expectations are the HID Report Descriptor's own
 * usage ids, so a mismatch means the table - not the test - is wrong.
 */
public class LayoutTableUSGoldenTest {

    /** The 27 character positions a phone frame draws: 26 letters plus the slash key. */
    private static final int[] PHONE_FRAME = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13,
            0x04, 0x16, 0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F,
            0x1D, 0x1B, 0x06, 0x19, 0x05, 0x11, 0x10, 0x38
    };

    /** The QWERTY top letter row that carries the folded number row, left to right. */
    private static final int[] TOP_LETTER_ROW = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13
    };

    private final LayoutTable table = LayoutTableUS.table();

    @Test
    public void tableIdentifiesItselfAsUs() {
        assertEquals(LayoutId.US, table.id());
        assertTrue(table.duplicateCharacters().toString(), table.duplicateCharacters().isEmpty());
    }

    @Test
    public void everyLetterMapsToItsHidUsageWithoutShift() {
        for (int i = 0; i < 26; i++) {
            char lower = (char) ('a' + i);
            char upper = (char) ('A' + i);
            assertStrokes(table.resolve(lower), new KeyStroke(0, 0x04 + i));
            assertStrokes(table.resolve(upper), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04 + i));
        }
    }

    @Test
    public void numberRowAndShiftSymbols() {
        char[] base = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shift = {'!', '@', '#', '$', '%', '^', '&', '*', '(', ')'};
        for (int i = 0; i < base.length; i++) {
            assertStrokes(table.resolve(base[i]), new KeyStroke(0, 0x1E + i));
            assertStrokes(table.resolve(shift[i]), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1E + i));
        }
    }

    @Test
    public void punctuationRow() {
        assertStrokes(table.resolve('-'), new KeyStroke(0, 0x2D));
        assertStrokes(table.resolve('_'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
        assertStrokes(table.resolve('='), new KeyStroke(0, 0x2E));
        assertStrokes(table.resolve('+'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
        assertStrokes(table.resolve('['), new KeyStroke(0, 0x2F));
        assertStrokes(table.resolve('{'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(table.resolve(']'), new KeyStroke(0, 0x30));
        assertStrokes(table.resolve('}'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x30));
        assertStrokes(table.resolve('\\'), new KeyStroke(0, 0x31));
        assertStrokes(table.resolve('|'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x31));
        assertStrokes(table.resolve(';'), new KeyStroke(0, 0x33));
        assertStrokes(table.resolve(':'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(table.resolve('\''), new KeyStroke(0, 0x34));
        assertStrokes(table.resolve('"'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
        assertStrokes(table.resolve('`'), new KeyStroke(0, 0x35));
        assertStrokes(table.resolve('~'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
        assertStrokes(table.resolve(','), new KeyStroke(0, 0x36));
        assertStrokes(table.resolve('<'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x36));
        assertStrokes(table.resolve('.'), new KeyStroke(0, 0x37));
        assertStrokes(table.resolve('>'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x37));
        assertStrokes(table.resolve('/'), new KeyStroke(0, 0x38));
        assertStrokes(table.resolve('?'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x38));
    }

    @Test
    public void usHasNoAltGrLayerAndNoDeadKeys() {
        assertTrue(table.deadKeyAccents().isEmpty());
        for (LayoutCell cell : table.cells()) {
            assertFalse("0x" + Integer.toHexString(cell.hid) + " should not need AltGr",
                    cell.hasAltGrLayer());
        }
    }

    @Test
    public void charactersOutsideTheAnsiLayoutAreNotResolved() {
        assertNull(table.resolve('€'));
        assertNull(table.resolve('ß'));
        assertNull(table.resolve('é'));
        assertNull(table.resolve('£'));
    }

    @Test
    public void ansiFrameHasNoIsoKey() {
        assertNull(table.cell(0x64));
        assertNotNull(table.cell(0x31));
    }

    @Test
    public void cellCountMatchesTheAnsiKeySet() {
        // 26 letters + 10 digits + 11 symbol positions.
        assertEquals(47, table.cellCount());
    }

    @Test
    public void topLetterRowFoldsEachNumberRowPairTogether() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shiftSymbols = {'!', '@', '#', '$', '%', '^', '&', '*', '(', ')'};
        for (int i = 0; i < TOP_LETTER_ROW.length; i++) {
            int hid = TOP_LETTER_ROW[i];
            KeyCapModel m = KeyCapModel.forHid(table, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertEquals(where, String.valueOf(digits[i]), m.candidates.get(0));
            assertEquals(where, String.valueOf(shiftSymbols[i]), m.candidates.get(1));
            assertEquals("the corner badge still promises the digit",
                    String.valueOf(digits[i]), m.cornerHint);
        }
    }

    @Test
    public void everyCharacterIsVisiblyOnAPhoneFrameCap() {
        Set<Character> shown = new HashSet<>();
        for (int hid : PHONE_FRAME) {
            LayoutCell cell = table.cell(hid);
            assertNotNull("0x" + Integer.toHexString(hid), cell);
            shown.add(cell.base);
            shown.add(cell.shift);
            KeyCapModel m = KeyCapModel.forHid(table, hid);
            assertNotNull(m);
            for (String token : m.candidates) {
                if (token.length() == 1) {
                    shown.add(token.charAt(0));
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (Character c : table.characters()) {
            if (!shown.contains(c)) {
                missing.append(c);
            }
        }
        assertEquals("characters with no way in on the phone frame", "", missing.toString());
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        Map<Character, Integer> home = new HashMap<>();
        for (LayoutCell cell : table.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 2);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", table.resolve(c));
                Integer previous = home.put(c, cell.hid);
                if (previous != null) {
                    throw new AssertionError("'" + c + "' is offered by both 0x"
                            + Integer.toHexString(previous) + " and 0x"
                            + Integer.toHexString(cell.hid));
                }
            }
        }
    }

    @Test
    public void noFrameKeyOffersMoreThanTwoVisibleCandidates() {
        for (int hid : PHONE_FRAME) {
            KeyCapModel m = KeyCapModel.forHid(table, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            int visible = 0;
            for (String token : m.candidates) {
                if (!token.equalsIgnoreCase(m.label)) {
                    visible++;
                }
            }
            assertTrue("0x" + Integer.toHexString(hid) + " shows " + visible
                    + " candidates: " + m.candidates, visible <= 2);
        }
    }

    private static void assertStrokes(KeyStroke[] actual, KeyStroke... expected) {
        assertNotNull(actual);
        assertArrayEquals(expected, actual);
    }
}
