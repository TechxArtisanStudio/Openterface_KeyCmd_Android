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
 * Golden values for the Japanese JIS table. The letter block is ANSI; the punctuation row is not.
 * Kana and the Japanese punctuation are the host IME's business, so they are asserted as
 * unsupported rather than silently mapped onto some key.
 */
public class LayoutTableJPGoldenTest {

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

    private final LayoutTable jp = LayoutTableJP.table();

    @Test
    public void theLetterBlockIsAnsi() {
        assertStrokes(jp, 'a', new KeyStroke(0, 0x04));
        assertStrokes(jp, 'm', new KeyStroke(0, 0x10));
        assertStrokes(jp, 'A', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04));
    }

    @Test
    public void thePunctuationRowIsRearranged() {
        assertStrokes(jp, '-', new KeyStroke(0, 0x2D));
        assertStrokes(jp, '=', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
        assertStrokes(jp, '^', new KeyStroke(0, 0x2E));
        assertStrokes(jp, '~', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
        assertStrokes(jp, '@', new KeyStroke(0, 0x2F));
        assertStrokes(jp, '`', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(jp, '[', new KeyStroke(0, 0x30));
        assertStrokes(jp, '{', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x30));
        assertStrokes(jp, ']', new KeyStroke(0, 0x32));
        assertStrokes(jp, '}', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x32));
        assertStrokes(jp, ';', new KeyStroke(0, 0x33));
        assertStrokes(jp, '+', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(jp, ':', new KeyStroke(0, 0x34));
        assertStrokes(jp, '*', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
    }

    @Test
    public void parenthesesSitOneKeyLeftOfTheUsPositions() {
        assertStrokes(jp, '(', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x25));
        assertStrokes(jp, ')', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x26));
        assertStrokes(jp, '0', new KeyStroke(0, 0x27));
    }

    @Test
    public void theJisOnlyUsagesAreDeclared() {
        assertStrokes(jp, '¥', new KeyStroke(0, 0x89));
        assertStrokes(jp, '|', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x89));
        assertStrokes(jp, '\\', new KeyStroke(0, 0x87));
        assertStrokes(jp, '_', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x87));
    }

    @Test
    public void kanaPunctuationBelongsToTheHostIme() {
        // 、 。 ・ are what the host IME makes of , . / in kana mode, and 〜 「 」 ＋ ＊ （ ）
        // come out of conversion, so none of them is a keyboard position and none is guessed.
        assertNotProduced(jp, "、。・〜「」＋＊（）");
        assertEquals(0, jp.deadKeyAccents().size());
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(jp, "¥|\\_@`[{]};+:*,<>/?-^~0");
        assertResolves(jp, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertResolves(jp, "!\"#$%&'()");
    }

    @Test
    public void topLetterRowFoldsEachNumberRowPairTogether() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shiftSymbols = {'!', '"', '#', '$', '%', '&', '\'', '(', ')', 0};
        for (int i = 0; i < TOP_LETTER_ROW.length; i++) {
            int hid = TOP_LETTER_ROW[i];
            KeyCapModel m = KeyCapModel.forHid(jp, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertEquals(where, String.valueOf(digits[i]), m.candidates.get(0));
            if (shiftSymbols[i] != 0) {
                assertEquals(where, String.valueOf(shiftSymbols[i]), m.candidates.get(1));
            }
            assertEquals("the corner badge still promises the digit",
                    String.valueOf(digits[i]), m.cornerHint);
        }
    }

    @Test
    public void everyCharacterIsVisiblyOnAPhoneFrameCap() {
        Set<Character> shown = new HashSet<>();
        for (int hid : PHONE_FRAME) {
            LayoutCell cell = jp.cell(hid);
            assertNotNull("0x" + Integer.toHexString(hid), cell);
            shown.add(cell.base);
            shown.add(cell.shift);
            KeyCapModel m = KeyCapModel.forHid(jp, hid);
            assertNotNull(m);
            for (String token : m.candidates) {
                if (token.length() == 1) {
                    shown.add(token.charAt(0));
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (Character c : jp.characters()) {
            if (!shown.contains(c)) {
                missing.append(c);
            }
        }
        assertEquals("characters with no way in on the phone frame", "", missing.toString());
    }

    @Test
    public void everyFrameKeyOffersAtLeastOneCandidate() {
        for (int hid : PHONE_FRAME) {
            KeyCapModel m = KeyCapModel.forHid(jp, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            int visible = 0;
            for (String token : m.candidates) {
                if (!token.equalsIgnoreCase(m.label)) {
                    visible++;
                }
            }
            assertTrue("0x" + Integer.toHexString(hid) + " has no candidate at all",
                    visible >= 1);
            assertTrue("0x" + Integer.toHexString(hid) + " shows " + visible
                    + " candidates: " + m.candidates, visible <= 6);
        }
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        Map<Character, Integer> home = new HashMap<>();
        for (LayoutCell cell : jp.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 2);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", jp.resolve(c));
                Integer previous = home.put(c, cell.hid);
                if (previous != null) {
                    throw new AssertionError("'" + c + "' is offered by both 0x"
                            + Integer.toHexString(previous) + " and 0x"
                            + Integer.toHexString(cell.hid));
                }
            }
        }
    }
}
