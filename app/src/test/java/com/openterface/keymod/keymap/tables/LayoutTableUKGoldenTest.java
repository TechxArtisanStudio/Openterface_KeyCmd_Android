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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Golden values for the British table. The letters are the ones a UK host produces on the key
 * positions a US keyboard also has; the differences are all in the top and bottom rows.
 */
public class LayoutTableUKGoldenTest {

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

    private final LayoutTable uk = LayoutTableUK.table();

    @Test
    public void topRowDiffersFromUsWhereItMatters() {
        assertStrokes(uk, '2', new KeyStroke(0, 0x1F));
        assertStrokes(uk, '"', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1F));
        assertStrokes(uk, '£', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x20));
        assertStrokes(uk, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x21));
    }

    @Test
    public void hashAndAtHaveTheirOwnKeys() {
        assertStrokes(uk, '#', new KeyStroke(0, 0x32));
        assertStrokes(uk, '~', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x32));
        assertStrokes(uk, '\'', new KeyStroke(0, 0x34));
        assertStrokes(uk, '@', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
    }

    @Test
    public void backslashLivesOnTheIsoKey() {
        assertStrokes(uk, '\\', new KeyStroke(0, 0x64));
        assertStrokes(uk, '|', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x64));
        assertStrokes(uk, '¦', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x35));
        assertStrokes(uk, 'é', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
    }

    @Test
    public void theWholePrintableAsciiRangeIsAvailable() {
        assertResolves(uk, "!\"#$%&'()*+,-./0123456789:;<=>?@"
                + "ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~");
        assertResolves(uk, "£€¦¬");
    }

    @Test
    public void topLetterRowFoldsEachNumberRowPairWithItsAltGr() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shiftSymbols = {'!', '"', '£', '$', '%', '^', '&', '*', '(', ')'};
        for (int i = 0; i < TOP_LETTER_ROW.length; i++) {
            int hid = TOP_LETTER_ROW[i];
            KeyCapModel m = KeyCapModel.forHid(uk, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertEquals(where, String.valueOf(digits[i]), m.candidates.get(0));
            assertEquals(where, String.valueOf(shiftSymbols[i]), m.candidates.get(1));
            assertEquals("the corner badge still promises the digit",
                    String.valueOf(digits[i]), m.cornerHint);
        }
        assertTrue("e keeps its AltGr é",
                KeyCapModel.forHid(uk, 0x08).candidates.contains("é"));
        assertTrue("r carries the € from the 4 key",
                KeyCapModel.forHid(uk, 0x15).candidates.contains("€"));
    }

    @Test
    public void everyCharacterIsVisiblyOnAPhoneFrameCap() {
        Set<Character> shown = new HashSet<>();
        for (int hid : PHONE_FRAME) {
            LayoutCell cell = uk.cell(hid);
            assertNotNull("0x" + Integer.toHexString(hid), cell);
            shown.add(cell.base);
            shown.add(cell.shift);
            KeyCapModel m = KeyCapModel.forHid(uk, hid);
            assertNotNull(m);
            for (String token : m.candidates) {
                if (token.length() == 1) {
                    shown.add(token.charAt(0));
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (Character c : uk.characters()) {
            if (!shown.contains(c)) {
                missing.append(c);
            }
        }
        assertEquals("characters with no way in on the phone frame", "", missing.toString());
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        Map<Character, Integer> home = new HashMap<>();
        for (LayoutCell cell : uk.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 3);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", uk.resolve(c));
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
    public void noFrameKeyOffersMoreThanThreeVisibleCandidates() {
        for (int hid : PHONE_FRAME) {
            KeyCapModel m = KeyCapModel.forHid(uk, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            int visible = 0;
            for (String token : m.candidates) {
                if (!token.equalsIgnoreCase(m.label)) {
                    visible++;
                }
            }
            assertTrue("0x" + Integer.toHexString(hid) + " shows " + visible
                    + " candidates: " + m.candidates, visible <= 3);
        }
    }
}
