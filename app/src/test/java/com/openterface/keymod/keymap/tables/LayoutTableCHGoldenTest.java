package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertNotProduced;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyCapModel;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Golden values for the Swiss German table: a QWERTZ letter block whose top row shifts to
 * {@code + " * ç % & / ( ) =} and whose accents sit on five dead keys.
 */
public class LayoutTableCHGoldenTest {

    /** The 27 character positions a phone frame draws: 26 letters plus the 0x38 key. */
    private static final int[] PHONE_FRAME = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13,
            0x04, 0x16, 0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F,
            0x1D, 0x1B, 0x06, 0x19, 0x05, 0x11, 0x10, 0x38
    };

    /** The QWERTZ top letter row that carries the folded number row, left to right. */
    private static final int[] TOP_LETTER_ROW = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13
    };

    private final LayoutTable ch = LayoutTableCH.table();

    @Test
    public void swissPositionsAreWhereTheHostPrintsThem() {
        assertStrokes(ch, 'z', new KeyStroke(0, 0x1C));
        assertStrokes(ch, 'y', new KeyStroke(0, 0x1D));
        // ü ö ä are printed on 0x2F/0x33/0x34 and also compose through the diaeresis dead key;
        // resolve() prefers the composition, so the printed position is checked on directStrokes.
        assertDirect(ch, 'ü', new KeyStroke(0, 0x2F));
        assertDirect(ch, 'Ü', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertDirect(ch, 'ö', new KeyStroke(0, 0x33));
        assertDirect(ch, 'ä', new KeyStroke(0, 0x34));
        assertStrokes(ch, 'ü', new KeyStroke(0, 0x30), new KeyStroke(0, 0x18));
        assertStrokes(ch, 'Ü', new KeyStroke(0, 0x30),
                new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x18));
        assertStrokes(ch, '§', new KeyStroke(0, 0x35));
        assertStrokes(ch, '°', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
        assertStrokes(ch, '$', new KeyStroke(0, 0x31));
        assertStrokes(ch, '£', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x31));
        assertStrokes(ch, '}', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x31));
        assertStrokes(ch, 'µ', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x10));
        assertStrokes(ch, '¦', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1E));
        assertStrokes(ch, '<', new KeyStroke(0, 0x64));
        assertStrokes(ch, '>', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x64));
    }

    @Test
    public void fiveAccentsAreArmedRatherThanTyped() {
        assertEquals(5, ch.deadKeyAccents().size());
        assertStrokes(ch, 'é', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2D),
                new KeyStroke(0, 0x08));
        assertStrokes(ch, 'à', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E),
                new KeyStroke(0, 0x04));
        assertStrokes(ch, 'â', new KeyStroke(0, 0x2E), new KeyStroke(0, 0x04));
        assertStrokes(ch, 'ã', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2E),
                new KeyStroke(0, 0x04));
        assertStrokes(ch, 'ä', new KeyStroke(0, 0x30), new KeyStroke(0, 0x04));
        assertStrokes(ch, '¨', new KeyStroke(0, 0x30),
                new KeyStroke(0, LayoutTable.HID_SPACE));
    }

    @Test
    public void charactersTheSwissHostMustProduce() {
        assertResolves(ch, "!\"#$%&'()*+,-./0123456789:;<=>?@");
        assertResolves(ch, "ABCDEFGHIJKLMNOPQRSTUVWXYZ]^_`");
        assertResolves(ch, "abcdefghijklmnopqrstuvwxyz|}~");
        assertResolves(ch, "üÜöÖäÄ§°$£¦µ¬¢ç");
        assertResolves(ch, "éèêëàâîôûáíóú");
        assertResolves(ch, "ÉÈÊËÀÂÎÔÛÁÍÓÚ");
    }

    /**
     * The Swiss host reference has no position that prints an opening square bracket, an
     * opening curly brace or a backslash - the host layout answers those chords differently -
     * so the table does not guess them and they fall through to the OS Unicode entry path.
     */
    @Test
    public void absentCharactersAreNotGuessed() {
        assertNotProduced(ch, "[{\\");
    }

    @Test
    public void topLetterRowFoldsEachNumberRowPair() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shiftSymbols = {'+', '"', '*', 'ç', '%', '&', '/', '(', ')', '='};
        for (int i = 0; i < TOP_LETTER_ROW.length; i++) {
            int hid = TOP_LETTER_ROW[i];
            KeyCapModel m = KeyCapModel.forHid(ch, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertEquals(where, String.valueOf(digits[i]), m.candidates.get(0));
            assertEquals("the corner badge still promises the digit",
                    String.valueOf(digits[i]), m.cornerHint);
            if (shiftSymbols[i] != 'ç') {
                assertEquals(where, String.valueOf(shiftSymbols[i]), m.candidates.get(1));
            }
        }
        // The ç that shares the 4 key derives onto c instead of being declared twice.
        assertTrue("c offers ç through its direct variant",
                KeyCapModel.forHid(ch, 0x06).candidates.contains("ç"));
        assertTrue("q carries the AltGr ¦ of its number-row key",
                KeyCapModel.forHid(ch, 0x14).candidates.contains("¦"));
    }

    @Test
    public void everyCharacterIsVisiblyOnAPhoneFrameCap() {
        Set<Character> shown = new HashSet<>();
        for (int hid : PHONE_FRAME) {
            LayoutCell cell = ch.cell(hid);
            assertNotNull("0x" + Integer.toHexString(hid), cell);
            shown.add(cell.base);
            shown.add(cell.shift);
            KeyCapModel m = KeyCapModel.forHid(ch, hid);
            assertNotNull(m);
            for (String token : m.candidates) {
                if (token.length() == 1) {
                    shown.add(token.charAt(0));
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (Character c : ch.characters()) {
            if (!shown.contains(c)) {
                missing.append(c);
            }
        }
        assertEquals("characters with no way in on the phone frame", "", missing.toString());
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        Map<Character, Integer> home = new HashMap<>();
        for (LayoutCell cell : ch.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 3);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", ch.resolve(c));
                Integer previous = home.put(c, cell.hid);
                if (previous != null) {
                    throw new AssertionError("'" + c + "' is offered by both 0x"
                            + Integer.toHexString(previous) + " and 0x"
                            + Integer.toHexString(cell.hid));
                }
            }
        }
    }

    /** Asserts the direct stroke of a character, bypassing dead-key composition. */
    private static void assertDirect(LayoutTable table, char c, KeyStroke... expected) {
        KeyStroke[] actual = table.directStrokes(c);
        assertNotNull(table.id().prefId() + " does not print '" + c + "'", actual);
        assertArrayEquals(table.id().prefId() + " prints '" + c + "' elsewhere", expected, actual);
    }

    @Test
    public void everyFrameKeyOffersACandidate() {
        for (int hid : PHONE_FRAME) {
            KeyCapModel m = KeyCapModel.forHid(ch, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            int visible = 0;
            for (String token : m.candidates) {
                if (!token.equalsIgnoreCase(m.label)) {
                    visible++;
                }
            }
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertTrue(where + " shows nothing", visible >= 1);
        }
    }

    @Test
    public void accentedVowelsStayWithinTheSixSlotGrid() {
        int[] vowelKeys = {0x04, 0x08, 0x0C, 0x12, 0x18};
        char[] acutes = {'á', 'é', 'í', 'ó', 'ú'};
        for (int i = 0; i < vowelKeys.length; i++) {
            KeyCapModel m = KeyCapModel.forHid(ch, vowelKeys[i]);
            assertNotNull("0x" + Integer.toHexString(vowelKeys[i]), m);
            java.util.List<String> visible = new java.util.ArrayList<>();
            for (String token : m.candidates) {
                if (visible.size() >= 6) {
                    break;
                }
                if (!token.equalsIgnoreCase(m.label)) {
                    visible.add(token);
                }
            }
            assertTrue("0x" + Integer.toHexString(vowelKeys[i]) + " pushes " + acutes[i]
                    + " out of the six-slot grid: " + visible, visible.contains(
                    String.valueOf(acutes[i])));
        }
    }
}
