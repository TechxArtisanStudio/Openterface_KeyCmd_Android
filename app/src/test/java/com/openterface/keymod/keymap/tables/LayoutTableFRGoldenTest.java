package com.openterface.keymod.keymap.tables;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyCapModel;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden values for the French table. These are the characters a fr-FR host actually produces,
 * so a regression here is a user typing the wrong letter on the remote machine.
 */
public class LayoutTableFRGoldenTest {

    private final LayoutTable fr = LayoutTableFR.table();

    @Test
    public void azertyLetterBlockIsWhereTheUserExpectsIt() {
        assertEquals('a', fr.cell(0x14).base);
        assertEquals('q', fr.cell(0x04).base);
        assertEquals('z', fr.cell(0x1A).base);
        assertEquals('w', fr.cell(0x1D).base);
        assertEquals('m', fr.cell(0x33).base);
        assertEquals(',', fr.cell(0x10).base);
        assertEquals('?', fr.cell(0x10).shift);
    }

    @Test
    public void digitsSitOnTheShiftLevelBehindTheSymbols() {
        assertEquals('&', fr.cell(0x1E).base);
        assertEquals('1', fr.cell(0x1E).shift);
        assertEquals('é', fr.cell(0x1F).base);
        assertEquals('2', fr.cell(0x1F).shift);
        assertEquals('à', fr.cell(0x27).base);
        assertEquals('0', fr.cell(0x27).shift);
    }

    @Test
    public void symbolsSitOnTheAltGrLayer() {
        assertEquals('@', fr.cell(0x27).altGr);
        assertEquals('#', fr.cell(0x20).altGr);
        assertEquals('{', fr.cell(0x21).altGr);
        assertEquals('}', fr.cell(0x2E).altGr);
        assertEquals('[', fr.cell(0x22).altGr);
        assertEquals(']', fr.cell(0x2D).altGr);
        assertEquals('|', fr.cell(0x23).altGr);
        assertEquals('\\', fr.cell(0x25).altGr);
        assertEquals('€', fr.cell(0x08).altGr);
    }

    @Test
    public void fourDeadKeysAreDeclared() {
        assertTrue(fr.isDeadKeyLevel(0x2F, LayoutCell.LEVEL_BASE));
        assertTrue(fr.isDeadKeyLevel(0x2F, LayoutCell.LEVEL_SHIFT));
        assertTrue(fr.isDeadKeyLevel(0x1F, LayoutCell.LEVEL_ALTGR));
        assertTrue(fr.isDeadKeyLevel(0x24, LayoutCell.LEVEL_ALTGR));
        assertEquals(4, fr.deadKeyAccents().size());
    }

    @Test
    public void circumflexComposesThroughTheDeadKeyThenTheLetter() {
        KeyStroke[] lower = fr.resolve('â');
        assertNotNull(lower);
        assertEquals(2, lower.length);
        assertEquals(new KeyStroke(0, 0x2F), lower[0]);
        assertEquals(new KeyStroke(0, 0x14), lower[1]);

        KeyStroke[] upper = fr.resolve('Â');
        assertNotNull(upper);
        assertEquals(new KeyStroke(0, 0x2F), upper[0]);
        assertEquals(new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x14), upper[1]);
    }

    @Test
    public void diaeresisLivesOnTheShiftLevelOfTheSameKey() {
        KeyStroke[] strokes = fr.resolve('ü');
        assertNotNull(strokes);
        assertEquals(2, strokes.length);
        assertEquals(new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F), strokes[0]);
        assertEquals(new KeyStroke(0, 0x18), strokes[1]);
    }

    @Test
    public void aLoneAccentIsCommittedWithSpace() {
        KeyStroke[] tilde = fr.resolve('~');
        assertNotNull(tilde);
        assertEquals(new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1F), tilde[0]);
        assertEquals(new KeyStroke(0, LayoutTable.HID_SPACE), tilde[1]);

        KeyStroke[] diaeresis = fr.resolve('¨');
        assertNotNull(diaeresis);
        assertEquals(new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F), diaeresis[0]);
        assertEquals(new KeyStroke(0, LayoutTable.HID_SPACE), diaeresis[1]);
    }

    /** Seen on a device as G1: `^` sent as AltGr+9 leaves the host armed and eats the next key. */
    @Test
    public void circumflexIsCommittedWithSpaceToo() {
        KeyStroke[] circumflex = fr.resolve('^');
        assertNotNull(circumflex);
        assertEquals(2, circumflex.length);
        assertEquals(new KeyStroke(0, 0x2F), circumflex[0]);
        assertEquals(new KeyStroke(0, LayoutTable.HID_SPACE), circumflex[1]);
    }

    /** Seen on a device as G2: `~` and `²` never showed up in the long-press row. */
    @Test
    public void thePunctuationCandidatesFitTheWrappedPopup() {
        KeyCapModel comma = KeyCapModel.forHid(fr, 0x10);
        assertNotNull(comma);
        assertTrue("the comma key offers ~", comma.candidates.contains("~"));
        assertTrue("the comma key offers ²", comma.candidates.contains("²"));
        assertTrue("the popup cannot draw " + comma.candidates.size() + " candidates",
                comma.candidates.size() <= KeyCapModel.MAX_CANDIDATES);

        KeyCapModel bang = KeyCapModel.forHid(fr, 0x38);
        assertNotNull(bang);
        assertTrue("the ! key offers $", bang.candidates.contains("$"));
        assertTrue("the ! key offers the grave symbol", bang.candidates.contains("`"));
    }

    @Test
    public void everyCharactersTheUserNeedsResolves() {
        String required = "éèàçùâêîôûëïü€@#{}[]|\\~¨&\"'()-_+/*!§²¤<>=,;:.?0123456789"
                + "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
        for (char c : required.toCharArray()) {
            assertNotNull("fr-FR cannot produce '" + c + "'", fr.resolve(c));
        }
    }

    @Test
    public void everyLetterHasACapOnAPhoneFrame() {
        // The frames carry the 26 ANSI letter positions plus the punctuation at 0x36-0x38.
        // AZERTY reaches 'm' at 0x33, which no frame has, so the letter is folded onto a
        // neighbouring cell. Without that fold a French user cannot type 'm' at all.
        StringBuilder unreachable = new StringBuilder();
        for (char letter = 'a'; letter <= 'z'; letter++) {
            if (!isOnAVisibleCell(letter) && !isOnAVisibleCell(Character.toUpperCase(letter))) {
                unreachable.append(letter);
            }
        }
        assertEquals("letters with no cap on a phone frame", "", unreachable.toString());
    }

    private boolean isOnAVisibleCell(char wanted) {
        for (int hid = 0x04; hid <= 0x1D; hid++) {
            if (isOnCell(hid, wanted)) {
                return true;
            }
        }
        for (int hid : new int[] {0x36, 0x37, 0x38}) {
            if (isOnCell(hid, wanted)) {
                return true;
            }
        }
        return false;
    }

    private boolean isOnCell(int hid, char wanted) {
        LayoutCell cell = fr.cell(hid);
        if (cell == null) {
            return false;
        }
        if (cell.base == wanted || cell.shift == wanted
                || cell.altGr == wanted || cell.altGrShift == wanted) {
            return true;
        }
        if (cell.alternates.isEmpty()) {
            return false;
        }
        for (String token : cell.alternates) {
            if (token.length() == 1 && token.charAt(0) == wanted) {
                return true;
            }
        }
        return false;
    }

    @Test
    public void foldedCandidatesResolveToAzertyStrokes() {
        // A candidate must never be assumed ANSI: a fr-FR host puts the digit on Shift and the
        // symbol on AltGr, and `m` exists only at usage 0x33. These four are the cases the phone
        // frame folds onto letter keys, so they are also the ones easiest to get wrong.
        assertArrayEquals(new KeyStroke[] {new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1E)}, fr.resolve('1'));
        assertArrayEquals(new KeyStroke[] {new KeyStroke(Modifier.RIGHT_ALT.mask, 0x27)}, fr.resolve('@'));
        assertArrayEquals(new KeyStroke[] {new KeyStroke(0, 0x33)}, fr.resolve('m'));
        assertArrayEquals(new KeyStroke[] {new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33)},
                fr.resolve('M'));
        assertArrayEquals(new KeyStroke[] {new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x36)}, fr.resolve('.'));
    }

    @Test
    public void ligatureOeIsNotInTheTableAndNeedsUnicodeEntry() {
        // Known limit: the layout has no ligature key, so 'œ' only works through OS Unicode
        // entry. Documented rather than silently mapped to an o-e sequence.
        assertNull(fr.resolve('œ'));
    }

    @Test
    public void noCharacterIsDeclaredOnTwoDifferentPositions() {
        assertEquals(java.util.Collections.emptyList(), fr.duplicateCharacters());
    }
}
