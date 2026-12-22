package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertEquals;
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
 * Golden values for the Danish table. The three extra letters own the end of the symbol row and
 * five accents are armed rather than typed, which is what makes the Swedish and German vowels
 * reachable from a Danish keyboard.
 */
public class LayoutTableDanishGoldenTest {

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

    private final LayoutTable dk = LayoutTableDK.table();

    @Test
    public void theThreeDanishLettersHaveTheirOwnKeys() {
        assertStrokes(dk, 'å', new KeyStroke(0, 0x2F));
        assertStrokes(dk, 'Å', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(dk, 'æ', new KeyStroke(0, 0x33));
        assertStrokes(dk, 'Æ', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(dk, 'ø', new KeyStroke(0, 0x34));
        assertStrokes(dk, 'Ø', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
    }

    @Test
    public void plusAndTheQuestionMarkLeadTheSymbolRow() {
        assertStrokes(dk, '+', new KeyStroke(0, 0x2D));
        assertStrokes(dk, '?', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
        assertStrokes(dk, '½', new KeyStroke(0, 0x35));
        assertStrokes(dk, '§', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
        assertStrokes(dk, '¤', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x21));
    }

    @Test
    public void altGrCarriesCurrencyAndBrackets() {
        assertStrokes(dk, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1F));
        assertStrokes(dk, '£', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x20));
        assertStrokes(dk, '$', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x21));
        assertStrokes(dk, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x22));
        assertStrokes(dk, '{', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x24));
        assertStrokes(dk, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x25));
        assertStrokes(dk, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x26));
        assertStrokes(dk, '}', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x27));
        assertStrokes(dk, '\\', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x64));
    }

    @Test
    public void fiveAccentsAreArmedRatherThanTyped() {
        assertEquals(5, dk.deadKeyAccents().size());
        assertStrokes(dk, 'ä', new KeyStroke(0, 0x30), new KeyStroke(0, 0x04));
        assertStrokes(dk, 'ö', new KeyStroke(0, 0x30), new KeyStroke(0, 0x12));
        assertStrokes(dk, 'á', new KeyStroke(0, 0x2E), new KeyStroke(0, 0x04));
        assertStrokes(dk, 'à', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E),
                new KeyStroke(0, 0x04));
        assertStrokes(dk, '~', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30),
                new KeyStroke(0, LayoutTable.HID_SPACE));
        assertStrokes(dk, '^', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x30),
                new KeyStroke(0, LayoutTable.HID_SPACE));
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(dk, "æÆøØåÅäÄöÖ€$@£{}[]~¤½§|\\");
        assertResolves(dk, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertResolves(dk, "!\"#%&'()*+,-./0123456789:;<=>?");
    }

    @Test
    public void topLetterRowFoldsEachNumberRowPairWithItsAltGr() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shiftSymbols = {'!', '"', '#', '¤', '%', '&', '/', '(', ')', '='};
        for (int i = 0; i < TOP_LETTER_ROW.length; i++) {
            int hid = TOP_LETTER_ROW[i];
            KeyCapModel m = KeyCapModel.forHid(dk, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertEquals(where, String.valueOf(digits[i]), m.candidates.get(0));
            assertEquals(where, String.valueOf(shiftSymbols[i]), m.candidates.get(1));
            assertEquals("the corner badge still promises the digit",
                    String.valueOf(digits[i]), m.cornerHint);
        }
        assertTrue(KeyCapModel.forHid(dk, 0x1A).candidates.contains("@"));
        assertTrue(KeyCapModel.forHid(dk, 0x08).candidates.contains("£"));
        assertTrue(KeyCapModel.forHid(dk, 0x15).candidates.contains("$"));
        assertTrue(KeyCapModel.forHid(dk, 0x17).candidates.contains("€"));
        assertTrue(KeyCapModel.forHid(dk, 0x18).candidates.contains("{"));
        assertTrue(KeyCapModel.forHid(dk, 0x0C).candidates.contains("["));
        assertTrue(KeyCapModel.forHid(dk, 0x12).candidates.contains("]"));
        assertTrue(KeyCapModel.forHid(dk, 0x13).candidates.contains("}"));
        assertTrue("n derives ñ through the tilde dead key",
                KeyCapModel.forHid(dk, 0x11).candidates.contains("ñ"));
        assertTrue("m keeps µ on its AltGr level",
                KeyCapModel.forHid(dk, 0x10).candidates.contains("µ"));
    }

    @Test
    public void everyCharacterIsVisiblyOnAPhoneFrameCap() {
        Set<Character> shown = new HashSet<>();
        for (int hid : PHONE_FRAME) {
            LayoutCell cell = dk.cell(hid);
            assertNotNull("0x" + Integer.toHexString(hid), cell);
            shown.add(cell.base);
            shown.add(cell.shift);
            KeyCapModel m = KeyCapModel.forHid(dk, hid);
            assertNotNull(m);
            for (String token : m.candidates) {
                if (token.length() == 1) {
                    shown.add(token.charAt(0));
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (Character c : dk.characters()) {
            if (!shown.contains(c)) {
                missing.append(c);
            }
        }
        assertEquals("characters with no way in on the phone frame", "", missing.toString());
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        Map<Character, Integer> home = new HashMap<>();
        for (LayoutCell cell : dk.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 3);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", dk.resolve(c));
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
    public void accentedVowelsStayWithinTheSixSlotGrid() {
        int[] vowelKeys = {0x04, 0x08, 0x0C, 0x12, 0x18, 0x1C};
        char[] acutes = {'á', 'é', 'í', 'ó', 'ú', 'ý'};
        for (int i = 0; i < vowelKeys.length; i++) {
            KeyCapModel m = KeyCapModel.forHid(dk, vowelKeys[i]);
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
}
