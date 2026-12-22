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
 * Golden values for the Spanish (es-ES) table. Spain puts {@code ñ} where US keeps the semicolon,
 * gives the inverted marks a whole key and hides the Unicode symbols behind AltGr.
 */
public class LayoutTableESGoldenTest {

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

    private final LayoutTable es = LayoutTableES.table();

    @Test
    public void enyeSitsOnTheSemicolonPosition() {
        assertStrokes(es, 'ñ', new KeyStroke(0, 0x33));
        assertStrokes(es, 'Ñ', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(es, 'ç', new KeyStroke(0, 0x31));
    }

    @Test
    public void theInvertedMarksHaveTheirOwnKey() {
        assertStrokes(es, '¡', new KeyStroke(0, 0x2E));
        assertStrokes(es, '¿', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
        assertStrokes(es, '\'', new KeyStroke(0, 0x2D));
        assertStrokes(es, '?', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
    }

    @Test
    public void fourDeadKeysComposeTheAccentedVowels() {
        assertEquals(4, es.deadKeyAccents().size());
        assertStrokes(es, 'á', new KeyStroke(0, 0x34), new KeyStroke(0, 0x04));
        assertStrokes(es, 'é', new KeyStroke(0, 0x34), new KeyStroke(0, 0x08));
        assertStrokes(es, 'ü', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34),
                new KeyStroke(0, 0x18));
        assertStrokes(es, 'â', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F),
                new KeyStroke(0, 0x04));
        assertStrokes(es, 'à', new KeyStroke(0, 0x2F), new KeyStroke(0, 0x04));
    }

    @Test
    public void altGrCarriesTheSymbolsTheLayoutHides() {
        assertStrokes(es, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1F));
        assertStrokes(es, '#', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x20));
        assertStrokes(es, '|', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1E));
        assertStrokes(es, '~', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x21));
        assertStrokes(es, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
        assertStrokes(es, '\\', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x35));
        assertStrokes(es, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2F));
        assertStrokes(es, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30));
        assertStrokes(es, 'º', new KeyStroke(0, 0x35));
        assertStrokes(es, 'ª', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(es, "ñÑáéíóúü¿¡€#[]{}@\\|~ºªç");
        assertResolves(es, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertResolves(es, "!\"$%&'()*+,-./0123456789:;<=>?`^");
    }

    @Test
    public void topLetterRowFoldsEachNumberRowPairTogether() {
        char[] digits = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shiftSymbols = {'!', '"', '·', '$', '%', '&', '/', '(', ')', '='};
        for (int i = 0; i < TOP_LETTER_ROW.length; i++) {
            int hid = TOP_LETTER_ROW[i];
            KeyCapModel m = KeyCapModel.forHid(es, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            String where = "0x" + Integer.toHexString(hid) + " candidates " + m.candidates;
            assertEquals(where, String.valueOf(digits[i]), m.candidates.get(0));
            assertEquals(where, String.valueOf(shiftSymbols[i]), m.candidates.get(1));
            assertEquals("the corner badge still promises the digit",
                    String.valueOf(digits[i]), m.cornerHint);
        }
        assertTrue("e keeps its AltGr €",
                KeyCapModel.forHid(es, 0x08).candidates.contains("€"));
        assertTrue("n derives ñ and Ñ without an explicit candidate",
                KeyCapModel.forHid(es, 0x11).candidates.contains("ñ")
                        && KeyCapModel.forHid(es, 0x11).candidates.contains("Ñ"));
        assertTrue("c derives ç and Ç without an explicit candidate",
                KeyCapModel.forHid(es, 0x06).candidates.contains("ç")
                        && KeyCapModel.forHid(es, 0x06).candidates.contains("Ç"));
    }

    @Test
    public void everyCharacterIsVisiblyOnAPhoneFrameCap() {
        Set<Character> shown = new HashSet<>();
        for (int hid : PHONE_FRAME) {
            LayoutCell cell = es.cell(hid);
            assertNotNull("0x" + Integer.toHexString(hid), cell);
            shown.add(cell.base);
            shown.add(cell.shift);
            KeyCapModel m = KeyCapModel.forHid(es, hid);
            assertNotNull(m);
            for (String token : m.candidates) {
                if (token.length() == 1) {
                    shown.add(token.charAt(0));
                }
            }
        }
        StringBuilder missing = new StringBuilder();
        for (Character c : es.characters()) {
            if (!shown.contains(c)) {
                missing.append(c);
            }
        }
        assertEquals("characters with no way in on the phone frame", "", missing.toString());
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        Map<Character, Integer> home = new HashMap<>();
        for (LayoutCell cell : es.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 2);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", es.resolve(c));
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
        int[] vowelKeys = {0x04, 0x08, 0x0C, 0x12, 0x18};
        char[] acutes = {'á', 'é', 'í', 'ó', 'ú'};
        for (int i = 0; i < vowelKeys.length; i++) {
            KeyCapModel m = KeyCapModel.forHid(es, vowelKeys[i]);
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