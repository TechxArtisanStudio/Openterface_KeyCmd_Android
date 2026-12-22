package com.openterface.keymod.keymap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keymap.tables.LayoutTableBE;
import com.openterface.keymod.keymap.tables.LayoutTableDE;
import com.openterface.keymod.keymap.tables.LayoutTableFR;
import com.openterface.keymod.keymap.tables.LayoutTableJP;
import com.openterface.keymod.keymap.tables.LayoutTableUS;

import org.junit.Test;

import java.util.List;

/**
 * The cap model is what the user sees; the table is what the host receives. These tests pin the
 * two together, including the rule that every long-press candidate must be sendable.
 */
public class KeyCapModelTest {

    private final LayoutTable us = LayoutTableUS.table();
    private final LayoutTable fr = LayoutTableFR.table();
    private final LayoutTable de = LayoutTableDE.table();
    private final LayoutTable be = LayoutTableBE.table();
    private final LayoutTable jp = LayoutTableJP.table();

    @Test
    public void usNumberRowKeyFoldsDigitAndShiftSymbolTogether() {
        KeyCapModel m = KeyCapModel.forHid(us, 0x14);
        assertNotNull(m);
        assertEquals("q", m.label);
        assertEquals("Q", m.shiftLabel);
        assertEquals("1", m.cornerHint);
        assertEquals("the folded digit must lead", "1", m.candidates.get(0));
        assertTrue("the Shift symbol belongs to the same key as its digit, got " + m.candidates,
                m.candidates.contains("!"));
        // A US table has no AltGr layer, so a currency symbol has no stroke behind it. The
        // candidate list only carries what the layout can type; everything else is typed
        // through the OS Unicode fallback rather than offered as a long press that some hosts
        // would silently drop.
        assertFalse(m.candidates.contains("€"));
    }

    @Test
    public void usSlashOffersItsShiftQuestionMark() {
        KeyCapModel m = KeyCapModel.forHid(us, 0x38);
        assertNotNull(m);
        assertTrue(m.candidates.contains("?"));
        assertFalse("backslash and pipe follow the punctuation row, not the slash key",
                m.candidates.contains("\\") || m.candidates.contains("|"));
    }

    @Test
    public void usPunctuationMovedOffTheNumberRowAlphabetKeys() {
        KeyCapModel s = KeyCapModel.forHid(us, 0x16);
        KeyCapModel d = KeyCapModel.forHid(us, 0x07);
        assertNotNull(s);
        assertNotNull(d);
        assertTrue("backslash rides on s, got " + s.candidates, s.candidates.contains("\\"));
        assertTrue("pipe rides on d, got " + d.candidates, d.candidates.contains("|"));
    }

    @Test
    public void frenchLetterBlockFollowsAzerty() {
        KeyCapModel a = KeyCapModel.forHid(fr, 0x14);
        assertNotNull(a);
        assertEquals("a", a.label);
        assertEquals("A", a.shiftLabel);

        KeyCapModel q = KeyCapModel.forHid(fr, 0x04);
        assertNotNull(q);
        assertEquals("q", q.label);
    }

    @Test
    public void frenchZeroKeyOffersTheAltGrAtSign() {
        KeyCapModel m = KeyCapModel.forHid(fr, 0x27);
        assertNotNull(m);
        assertEquals("à", m.label);
        assertEquals("AltGr is exposed as its own hint, not only as a candidate", "@", m.altGrHint);
        assertTrue("AltGr characters are the ones touch users cannot otherwise reach",
                m.candidates.contains("@"));
        assertTrue(m.candidates.contains("0"));
    }

    @Test
    public void frenchLetterOffersItsAccentedVariants() {
        KeyCapModel m = KeyCapModel.forHid(fr, 0x08);
        assertNotNull(m);
        assertTrue(m.candidates.contains("3"));
        assertTrue("precomposed form printed on the 2 key", m.candidates.contains("é"));
        assertTrue("dead-key composition with ^", m.candidates.contains("ê"));
        assertTrue("dead-key composition with ¨", m.candidates.contains("ë"));
    }

    @Test
    public void frenchFoldedLetterMKeepsItsCapital() {
        // 0x33 has no cap on the phone frame, so m and M both ride on the l key. The centre cell
        // of that key derives from the label `l`, so the capital has to be listed by hand.
        KeyCapModel m = KeyCapModel.forHid(fr, 0x0F);
        assertNotNull(m);
        assertEquals("the cap is still the l key", "l", m.label);
        assertEquals("the folded m still leads", "m", m.candidates.get(0));
        assertTrue("the folded m lost its capital, got " + m.candidates, m.candidates.contains("M"));
    }

    @Test
    public void foldedDigitLeadsEveryFrenchLetterKey() {
        // The frame has no number row, so the folded digit is the only way in and the corner
        // hint already promises it. Every letter carrying a digit must therefore put it in the
        // first slot instead of pushing it behind the accents.
        assertDigitsLead(fr, new int[] {0x08, 0x0C, 0x12, 0x13, 0x14, 0x15, 0x17, 0x18, 0x1A, 0x1C});
    }

    @Test
    public void foldedDigitLeadsEveryGermanLetterKey() {
        // Same rule as French, with the QWERTZ row order: 1..0 ride on q w e r t z u i o p.
        assertDigitsLead(de, new int[] {0x08, 0x0C, 0x12, 0x13, 0x14, 0x15, 0x17, 0x18, 0x1A, 0x1C});
    }

    @Test
    public void foldedDigitLeadsEveryBelgianLetterKey() {
        // Belgian keeps the French letter block, so the digits ride the same AZERTY row. The
        // layout never had a second way in: its digits only exist behind Shift on 0x1E-0x27.
        assertDigitsLead(be, new int[] {0x08, 0x0C, 0x12, 0x13, 0x14, 0x15, 0x17, 0x18, 0x1A, 0x1C});
    }

    private void assertDigitsLead(LayoutTable table, int[] letterKeys) {
        for (int hid : letterKeys) {
            String where = table.id() + " cell 0x" + Integer.toHexString(hid);
            KeyCapModel m = KeyCapModel.forHid(table, hid);
            assertNotNull(m);
            assertNotNull(where + " lost its corner hint", m.cornerHint);
            assertTrue(where + " should carry a folded digit, got '" + m.cornerHint + "'",
                    m.cornerHint.length() == 1 && Character.isDigit(m.cornerHint.charAt(0)));
            assertEquals(where + " puts the digit behind the accents",
                    m.cornerHint, m.candidates.get(0));
        }
    }

    @Test
    public void frenchDeadKeyOffersWhatItComposes() {
        KeyCapModel m = KeyCapModel.forHid(fr, 0x2F);
        assertNotNull(m);
        assertEquals("^", m.label);
        assertEquals("¨", m.shiftLabel);
        assertTrue("circumflex compositions, got " + m.candidates, m.candidates.contains("â"));
        assertTrue("diaeresis compositions, got " + m.candidates, m.candidates.contains("ü"));
    }

    @Test
    public void nonCharacterPositionsProduceNoModel() {
        assertNull("modifiers are not table cells", KeyCapModel.forHid(us, 0xE1));
        assertNull("space is not a cell", KeyCapModel.forHid(fr, 0x2C));
    }

    @Test
    public void kanaIsHostStateAndStaysEmptyUnlessSupplied() {
        KeyCapModel plain = KeyCapModel.forHid(jp, 0x14);
        assertNotNull(plain);
        assertNull("kana is not table data, so nothing is invented", plain.kanaLabel);

        KeyCapModel kana = KeyCapModel.forHid(jp, 0x14, "ち");
        assertNotNull(kana);
        assertEquals("ち", kana.kanaLabel);
        assertEquals("the base label is untouched while kana is active", plain.label, kana.label);
    }

    @Test
    public void everyCandidateOnEveryTableCanBeSent() {
        for (LayoutTable table : LayoutTableRegistry.registered().values()) {
            for (LayoutCell cell : table.cells()) {
                KeyCapModel m = KeyCapModel.forHid(table, cell.hid);
                if (m == null) {
                    continue;
                }
                for (String token : m.candidates) {
                    char c = token.charAt(0);
                    assertTrue(table.id() + " offers '" + c + "' but cannot type it",
                            table.resolve(c) != null);
                }
            }
        }
    }

    @Test
    public void candidatesAreCappedAtTheGridSize() {
        for (LayoutTable table : LayoutTableRegistry.registered().values()) {
            for (LayoutCell cell : table.cells()) {
                KeyCapModel m = KeyCapModel.forHid(table, cell.hid);
                if (m == null) {
                    continue;
                }
                assertTrue(table.id() + " cell 0x" + Integer.toHexString(cell.hid)
                                + " exceeds the long-press grid",
                        m.candidates.size() <= KeyCapModel.MAX_CANDIDATES);
            }
        }
    }

    @Test
    public void cornerHintFallsBackToTheFirstCandidateThatIsNotAlreadyPrinted() {
        for (LayoutTable table : LayoutTableRegistry.registered().values()) {
            for (LayoutCell cell : table.cells()) {
                KeyCapModel m = KeyCapModel.forHid(table, cell.hid);
                if (m == null) {
                    continue;
                }
                String expected = cell.cornerHint;
                if (expected == null) {
                    // Base and Shift are already on the cap; the badge must add something.
                    for (String candidate : m.candidates) {
                        if (!candidate.equalsIgnoreCase(String.valueOf(cell.base))
                                && !candidate.equalsIgnoreCase(String.valueOf(cell.shift))) {
                            expected = candidate;
                            break;
                        }
                    }
                }
                assertEquals(table.id() + " cell 0x" + Integer.toHexString(cell.hid),
                        expected, m.cornerHint);
            }
        }
    }
}