package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertNotProduced;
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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Golden values for the Italian table. The accented vowels own whole positions, so this layout
 * needs no dead keys at all; the brackets move to AltGr to make room for them.
 */
public class LayoutTableITGoldenTest {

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

    private final LayoutTable it = LayoutTableIT.table();

    @Test
    public void theAccentedVowelsHaveTheirOwnKeys() {
        assertStrokes(it, 'à', new KeyStroke(0, 0x34));
        assertStrokes(it, 'è', new KeyStroke(0, 0x2F));
        assertStrokes(it, 'é', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(it, 'ì', new KeyStroke(0, 0x2E));
        assertStrokes(it, 'ò', new KeyStroke(0, 0x33));
        assertStrokes(it, 'ù', new KeyStroke(0, 0x32));
        assertStrokes(it, 'ç', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
    }

    @Test
    public void bracketsAndTheAtSignAreAltGrCharacters() {
        assertStrokes(it, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2F));
        assertStrokes(it, '{', new KeyStroke(Modifier.RIGHT_ALT.mask | Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(it, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30));
        assertStrokes(it, '}', new KeyStroke(Modifier.RIGHT_ALT.mask | Modifier.LEFT_SHIFT.mask, 0x30));
        assertStrokes(it, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x33));
        assertStrokes(it, '#', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x34));
        assertStrokes(it, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
        assertStrokes(it, '\\', new KeyStroke(0, 0x35));
        assertStrokes(it, '|', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
    }

    @Test
    public void thereAreNoDeadKeysToArm() {
        assertEquals(0, it.deadKeyAccents().size());
        assertStrokes(it, '^', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(it, "àèéìòù€#[]{}@\\|°ç§");
        assertResolves(it, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertResolves(it, "!\"$%&'()*+,-./0123456789:;<=>?");
    }

    @Test
    public void theTwoCharactersAnItalianKeyboardCannotType() {
        // Neither the grave accent nor the tilde has a position on it-IT; they are typed here
        // through the OS Unicode fallback rather than guessed onto a neighbouring key.
        assertNotProduced(it, "`~");
    }

    @Test
    public void topLetterRowFoldsEachNumberRowPairTogether() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shiftSymbols = {'!', '"', '£', '$', '%', '&', '/', '(', ')', '='};
        for (int i = 0; i < TOP_LETTER_ROW.length; i++) {
            int hid = TOP_LETTER_ROW[i];
            KeyCapModel m = KeyCapModel.forHid(it, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertEquals(where, String.valueOf(digits[i]), m.candidates.get(0));
            assertEquals(where, String.valueOf(shiftSymbols[i]), m.candidates.get(1));
            assertEquals("the corner badge still promises the digit",
                    String.valueOf(digits[i]), m.cornerHint);
        }
        assertTrue("e keeps its AltGr € and derived è/é",
                KeyCapModel.forHid(it, 0x08).candidates.contains("€"));
        assertTrue("a derives à from the table",
                KeyCapModel.forHid(it, 0x04).candidates.contains("à"));
        assertTrue("c derives ç from the table",
                KeyCapModel.forHid(it, 0x06).candidates.contains("ç"));
        assertTrue("u derives ù from the table",
                KeyCapModel.forHid(it, 0x18).candidates.contains("ù"));
    }

    @Test
    public void everyCharacterIsVisiblyOnAPhoneFrameCap() {
        Set<Character> shown = new HashSet<>();
        for (int hid : PHONE_FRAME) {
            LayoutCell cell = it.cell(hid);
            assertNotNull("0x" + Integer.toHexString(hid), cell);
            shown.add(cell.base);
            shown.add(cell.shift);
            KeyCapModel m = KeyCapModel.forHid(it, hid);
            assertNotNull(m);
            for (String token : m.candidates) {
                if (token.length() == 1) {
                    shown.add(token.charAt(0));
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (Character c : it.characters()) {
            if (!shown.contains(c)) {
                missing.append(c);
            }
        }
        assertEquals("characters with no way in on the phone frame", "", missing.toString());
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        Map<Character, Integer> home = new HashMap<>();
        for (LayoutCell cell : it.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 2);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", it.resolve(c));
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
    public void noFrameKeyExceedsTheSixSlotGrid() {
        for (int hid : PHONE_FRAME) {
            KeyCapModel m = KeyCapModel.forHid(it, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            int visible = 0;
            for (String token : m.candidates) {
                if (!token.equalsIgnoreCase(m.label)) {
                    visible++;
                }
            }
            assertTrue("0x" + Integer.toHexString(hid) + " shows " + visible
                    + " candidates: " + m.candidates, visible <= 6);
        }
    }
}
