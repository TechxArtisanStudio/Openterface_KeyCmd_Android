package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertNotProduced;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyCapModel;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Golden values for the Portuguese table: the top row is the ANSI letter block, but the number
 * row shifts to Portuguese punctuation and the five accents are dead keys.
 */
public class LayoutTablePTGoldenTest {

    /** The 27 character positions a phone frame draws: 26 letters plus the 0x38 key. */
    private static final int[] PHONE_FRAME = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13,
            0x04, 0x16, 0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F,
            0x1D, 0x1B, 0x06, 0x19, 0x05, 0x11, 0x10, 0x38
    };

    /** The QWERTY top letter row that carries the folded number row, left to right. */
    private static final int[] TOP_LETTER_ROW = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13
    };

    private final LayoutTable pt = LayoutTablePT.table();

    @Test
    public void portuguesePositionsAreWhereTheHostPrintsThem() {
        assertStrokes(pt, 'ç', new KeyStroke(0, 0x33));
        assertStrokes(pt, 'Ç', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(pt, '«', new KeyStroke(0, 0x2E));
        assertStrokes(pt, '»', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
        assertStrokes(pt, 'º', new KeyStroke(0, 0x34));
        assertStrokes(pt, 'ª', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
        assertStrokes(pt, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1F));
        assertStrokes(pt, '£', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x20));
        assertStrokes(pt, '§', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x21));
        assertStrokes(pt, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
        assertStrokes(pt, '\\', new KeyStroke(0, 0x35));
        assertStrokes(pt, '|', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
        assertStrokes(pt, '<', new KeyStroke(0, 0x64));
        assertStrokes(pt, '>', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x64));
    }

    @Test
    public void fiveAccentsAreArmedRatherThanTyped() {
        assertEquals(5, pt.deadKeyAccents().size());
        assertStrokes(pt, 'á', new KeyStroke(0, 0x30), new KeyStroke(0, 0x04));
        assertStrokes(pt, 'à', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x30),
                new KeyStroke(0, 0x04));
        assertStrokes(pt, 'ã', new KeyStroke(0, 0x31), new KeyStroke(0, 0x04));
        assertStrokes(pt, 'â', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x31),
                new KeyStroke(0, 0x04));
        assertStrokes(pt, 'ä', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2F),
                new KeyStroke(0, 0x04));
        assertStrokes(pt, '^', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x31),
                new KeyStroke(0, LayoutTable.HID_SPACE));
        assertStrokes(pt, '¨', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2F),
                new KeyStroke(0, LayoutTable.HID_SPACE));
    }

    @Test
    public void charactersThePortugueseHostMustProduce() {
        assertResolves(pt, "!\"#$%&'()*+,-./0123456789:;<=>?@");
        assertResolves(pt, "ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`");
        assertResolves(pt, "abcdefghijklmnopqrstuvwxyz{|}~");
        assertResolves(pt, "€£§«»ºªçÇ¨´");
        assertResolves(pt, "áàâãäéèêëíìîïóòôõöúùûü");
        assertResolves(pt, "ÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜ");
    }

    /** The duplicate € alias on AltGr+5 is not guessed separately: e already sends it. */
    @Test
    public void euroIsOnlyDeclaredOnTheKeyThatSendsIt() {
        LayoutCell five = pt.cell(0x22);
        assertNotNull(five);
        assertEquals((char) 0, five.altGr);
        assertTrue(KeyCapModel.forHid(pt, 0x08).candidates.contains("€"));
    }

    @Test
    public void topLetterRowFoldsEachNumberRowPairWithItsAltGr() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shiftSymbols = {'!', '"', '#', '$', '%', '&', '/', '(', ')', '='};
        String[] altGrSymbols = {null, "@", "£", "§", null, null, "{", "[", "]", "}"};
        for (int i = 0; i < TOP_LETTER_ROW.length; i++) {
            int hid = TOP_LETTER_ROW[i];
            KeyCapModel m = KeyCapModel.forHid(pt, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertEquals(where, String.valueOf(digits[i]), m.candidates.get(0));
            assertEquals(where, String.valueOf(shiftSymbols[i]), m.candidates.get(1));
            if (altGrSymbols[i] != null) {
                assertTrue(where, m.candidates.contains(altGrSymbols[i]));
            }
            assertEquals("the corner badge still promises the digit",
                    String.valueOf(digits[i]), m.cornerHint);
        }
        assertTrue("e keeps its AltGr €",
                KeyCapModel.forHid(pt, 0x08).candidates.contains("€"));
    }

    @Test
    public void everyCharacterIsVisiblyOnAPhoneFrameCap() {
        Set<Character> shown = new HashSet<>();
        for (int hid : PHONE_FRAME) {
            LayoutCell cell = pt.cell(hid);
            assertNotNull("0x" + Integer.toHexString(hid), cell);
            shown.add(cell.base);
            shown.add(cell.shift);
            KeyCapModel m = KeyCapModel.forHid(pt, hid);
            assertNotNull(m);
            for (String token : m.candidates) {
                if (token.length() == 1) {
                    shown.add(token.charAt(0));
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (Character c : pt.characters()) {
            if (!shown.contains(c)) {
                missing.append(c);
            }
        }
        assertEquals("characters with no way in on the phone frame", "", missing.toString());
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        Map<Character, Integer> home = new HashMap<>();
        for (LayoutCell cell : pt.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 3);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", pt.resolve(c));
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
    public void everyFrameKeyOffersACandidate() {
        for (int hid : PHONE_FRAME) {
            KeyCapModel m = KeyCapModel.forHid(pt, hid);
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
            KeyCapModel m = KeyCapModel.forHid(pt, vowelKeys[i]);
            assertNotNull("0x" + Integer.toHexString(vowelKeys[i]), m);
            List<String> visible = new ArrayList<>();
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

    @Test
    public void everythingTheLayoutCannotSendIsNotGuessed() {
        // The table is complete for printable ASCII and Portuguese accents; nothing outside
        // those sets is claimed, so the pipeline sends it through the Unicode fallback.
        assertNotProduced(pt, "œŒ");
        assertFalse(pt.characters().contains('œ'));
    }
}
