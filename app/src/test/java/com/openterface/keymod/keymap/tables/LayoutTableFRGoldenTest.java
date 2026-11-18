package com.openterface.keymod.keymap.tables;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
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
        if (cell.alternates == null) {
            return false;
        }
        for (String token : cell.alternates.split(",")) {
            if (token.length() == 1 && token.charAt(0) == wanted) {
                return true;
            }
        }
        return false;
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
