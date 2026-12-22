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
        assertEquals("the comma key keeps only the five visible slots", 5,
                comma.candidates.size() - 1 /* the Shift ? is printed on the cap */);
        assertTrue("the comma key offers its first punctuation", comma.candidates.contains("_"));

        KeyCapModel k = KeyCapModel.forHid(fr, 0x0E);
        assertNotNull(k);
        assertTrue("k offers the ~ dead key", k.candidates.contains("~"));
        KeyCapModel t = KeyCapModel.forHid(fr, 0x17);
        assertNotNull(t);
        assertTrue("t offers ²", t.candidates.contains("²"));

        KeyCapModel bang = KeyCapModel.forHid(fr, 0x38);
        assertNotNull(bang);
        assertTrue("the ! key offers $", bang.candidates.contains("$"));
        assertTrue("the ! key keeps the = + pair together", bang.candidates.contains("=")
                && bang.candidates.contains("+"));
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

    /**
     * A character the table can send from a position the frame does not draw is unreachable for
     * a touch user. The KM Pro frames carry 0x04-0x1D plus 0x38 only, so the number row, the
     * 0x2D-0x37 symbol row and the ISO key all have to be folded onto one of those caps.
     */
    @Test
    public void everyCharacterTheUserNeedsSitsOnAFrameCap() {
        String required = "éèàçùâêîôûëïü€@#{}[]|\\~¨&\"'()-_+/*!§²¤<>=,;:.?0123456789"
                + "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
                + "ÀÂÄÃÈÊËÎÏÌÔÖÕÒÙÛÜŸÑ";
        StringBuilder unreachable = new StringBuilder();
        for (char c : required.toCharArray()) {
            if (!isReachableFromAFrameCap(c)) {
                unreachable.append(c);
            }
        }
        assertEquals("characters KM Pro cannot reach from the frame", "", unreachable.toString());
    }

    /**
     * The capitals of the accents ride on their own letter: {@code a} offers {@code À Â Ä Ã},
     * {@code e} offers {@code È Ê Ë}. {@code É} and {@code Ç} are deliberately absent - fr-FR
     * declares neither an acute nor a cedilla dead key, so those two can only be typed through
     * the OS Unicode entry.
     */
    @Test
    public void capitalsOfTheAccentsRideOnTheirOwnLetter() {
        assertCapitals(0x14, "À", "Â", "Ä", "Ã");
        assertCapitals(0x08, "È", "Ê", "Ë");
        assertCapitals(0x0C, "Î", "Ï", "Ì");
        assertCapitals(0x12, "Ô", "Ö", "Õ", "Ò");
        assertCapitals(0x18, "Ù", "Û", "Ü");
        assertCapitals(0x1C, "Ÿ");
        assertCapitals(0x11, "Ñ");

        assertNull("fr-FR has no acute dead key", fr.resolve('É'));
        assertNull("fr-FR has no cedilla dead key", fr.resolve('Ç'));
    }

    private void assertCapitals(int hid, String... capitals) {
        KeyCapModel cap = KeyCapModel.forHid(fr, hid);
        assertNotNull(cap);
        for (String capital : capitals) {
            assertTrue("the 0x" + Integer.toHexString(hid) + " key offers " + capital,
                    cap.candidates.contains(capital));
        }
        assertTrue("the popup cannot draw " + cap.candidates.size() + " candidates",
                cap.candidates.size() <= KeyCapModel.MAX_CANDIDATES);
    }

    /** Seen on a device as G3: `.` and `¨` had neither a cap nor a long-press slot. */
    @Test
    public void charactersWithoutACapAreFoldedOntoTheKeysTheFrameShows() {
        KeyCapModel b = KeyCapModel.forHid(fr, 0x05);
        KeyCapModel v = KeyCapModel.forHid(fr, 0x19);
        KeyCapModel x = KeyCapModel.forHid(fr, 0x1B);
        assertNotNull(b);
        assertNotNull(v);
        assertNotNull(x);
        assertTrue("b offers .", b.candidates.contains("."));
        assertTrue("v offers /", v.candidates.contains("/"));
        assertTrue("x offers <", x.candidates.contains("<"));
        assertTrue("x offers >", x.candidates.contains(">"));

        KeyCapModel k = KeyCapModel.forHid(fr, 0x0E);
        assertNotNull(k);
        assertTrue("the k key offers the diaeresis dead key", k.candidates.contains("¨"));
        assertArrayEquals(
                new KeyStroke[] {new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F),
                        new KeyStroke(0, LayoutTable.HID_SPACE)},
                fr.resolve('¨'));
    }

    @Test
    public void everyOverflowCandidateIsVisibleWithoutExceedingSixSlots() {
        int[][] hosts = {
                {0x07}, {0x0E}, {0x0F}, {0x15}, {0x17}, {0x1A}, {0x05}, {0x19}, {0x1B}, {0x10}
        };
        for (int[] host : hosts) {
            int hid = host[0];
            KeyCapModel m = KeyCapModel.forHid(fr, hid);
            assertNotNull("0x" + Integer.toHexString(hid), m);
            java.util.List<String> visible = new java.util.ArrayList<>();
            for (String token : m.candidates) {
                if (visible.size() >= 6) {
                    break;
                }
                if (!token.equalsIgnoreCase(m.label)) {
                    visible.add(token);
                }
            }
            if (hid == 0x07) {
                assertTrue("d offers the currency sign within the grid", visible.contains("¤"));
            } else if (hid == 0x0E) {
                assertTrue("k offers all three dead-key symbols", visible.containsAll(
                        java.util.Arrays.asList("^", "¨", "~")));
            } else if (hid == 0x0F) {
                assertTrue("l offers m, M and µ", visible.containsAll(
                        java.util.Arrays.asList("m", "M", "µ")));
            } else if (hid == 0x15) {
                assertTrue("r offers °", visible.contains("°"));
            } else if (hid == 0x17) {
                assertTrue("t offers ²", visible.contains("²"));
            } else if (hid == 0x1A) {
                assertTrue("z offers &", visible.contains("&"));
            } else if (hid == 0x05) {
                assertTrue("b offers .", visible.contains("."));
            } else if (hid == 0x19) {
                assertTrue("v offers /", visible.contains("/"));
            } else if (hid == 0x1B) {
                assertTrue("x offers < and >", visible.containsAll(
                        java.util.Arrays.asList("<", ">")));
            } else if (hid == 0x10) {
                assertTrue("the comma key stays within six visible slots",
                        visible.size() <= 6);
            }
        }
    }

    @Test
    public void alternatesAreUniqueSendableAndNeverTruncated() {
        java.util.Map<Character, Integer> home = new java.util.HashMap<>();
        for (LayoutCell cell : fr.cells()) {
            assertTrue("0x" + Integer.toHexString(cell.hid) + " declares "
                            + cell.alternates.size() + " alternates",
                    cell.alternates.size() <= 6);
            for (String token : cell.alternates) {
                assertEquals("tokens are single characters", 1, token.length());
                char c = token.charAt(0);
                assertNotNull("0x" + Integer.toHexString(cell.hid) + " offers untypeable '"
                        + c + "'", fr.resolve(c));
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
    public void everyLetterHasACapOnAPhoneFrame() {
        // The frames carry the 26 ANSI letter positions plus the punctuation at 0x38.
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

    /** HID positions the KM Pro frames actually draw; everything else must be folded. */
    private static final int[] FRAME_HIDS = {
            0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F,
            0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1A, 0x1B, 0x1C, 0x1D,
            0x38};

    /** True when a frame cap prints {@code wanted} or offers it as a long-press candidate. */
    private boolean isReachableFromAFrameCap(char wanted) {
        String token = String.valueOf(wanted);
        for (int hid : FRAME_HIDS) {
            KeyCapModel cap = KeyCapModel.forHid(fr, hid);
            if (cap == null) {
                continue;
            }
            if (token.equalsIgnoreCase(cap.label) || token.equals(cap.shiftLabel)
                    || token.equals(cap.altGrHint) || cap.candidates.contains(token)) {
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
