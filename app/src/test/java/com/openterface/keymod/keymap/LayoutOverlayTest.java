package com.openterface.keymod.keymap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keymap.tables.LayoutTableFR;
import com.openterface.keymod.keymap.tables.LayoutTableUS;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * The overlay is what the user sees; the table is what the host receives. These tests pin the
 * two together, including the rule that every long-press candidate must be sendable.
 */
public class LayoutOverlayTest {

    private final LayoutTable us = LayoutTableUS.table();
    private final LayoutTable fr = LayoutTableFR.table();

    @Test
    public void usLetterKeepsItsFrameCandidates() {
        LayoutOverlay.Presentation p = LayoutOverlay.forHid(us, 0x07);
        assertNotNull(p);
        assertEquals("d", p.label);
        assertEquals("D", p.symbolLabel);
        assertEquals("$", p.cornerHint);
        List<String> tokens = tokens(p.alternates);
        assertEquals("the folded keypad must not be reordered", "$", tokens.get(0));
        // A US table has no AltGr layer, so a currency symbol has no stroke behind it. The
        // candidate list only carries what the layout can type; everything else is typed
        // through the OS Unicode fallback rather than offered as a long press that some hosts
        // would silently drop.
        assertFalse(tokens.contains("€"));
    }

    @Test
    public void usSlashStillOffersBackslashAndPipe() {
        LayoutOverlay.Presentation p = LayoutOverlay.forHid(us, 0x38);
        assertNotNull(p);
        List<String> tokens = tokens(p.alternates);
        assertTrue(tokens.contains("\\"));
        assertTrue(tokens.contains("|"));
    }

    @Test
    public void frenchLetterBlockFollowsAzerty() {
        LayoutOverlay.Presentation p = LayoutOverlay.forHid(fr, 0x14);
        assertNotNull(p);
        assertEquals("a", p.label);
        assertEquals("A", p.symbolLabel);

        LayoutOverlay.Presentation q = LayoutOverlay.forHid(fr, 0x04);
        assertNotNull(q);
        assertEquals("q", q.label);
    }

    @Test
    public void frenchZeroKeyOffersTheAltGrAtSign() {
        LayoutOverlay.Presentation p = LayoutOverlay.forHid(fr, 0x27);
        assertNotNull(p);
        assertEquals("à", p.label);
        List<String> tokens = tokens(p.alternates);
        assertTrue("AltGr characters are the ones touch users cannot otherwise reach",
                tokens.contains("@"));
        assertTrue(tokens.contains("0"));
    }

    @Test
    public void frenchLetterOffersItsAccentedVariants() {
        LayoutOverlay.Presentation p = LayoutOverlay.forHid(fr, 0x08);
        assertNotNull(p);
        List<String> tokens = tokens(p.alternates);
        assertTrue(tokens.contains("3"));
        assertTrue("precomposed form printed on the 2 key", tokens.contains("é"));
        assertTrue("dead-key composition with ^", tokens.contains("ê"));
        assertTrue("dead-key composition with ¨", tokens.contains("ë"));
    }

    @Test
    public void frenchDeadKeyOffersWhatItComposes() {
        LayoutOverlay.Presentation p = LayoutOverlay.forHid(fr, 0x2F);
        assertNotNull(p);
        assertEquals("^", p.label);
        assertEquals("¨", p.symbolLabel);
        List<String> tokens = tokens(p.alternates);
        assertTrue("circumflex compositions, got " + tokens, tokens.contains("â"));
        assertTrue("diaeresis compositions, got " + tokens, tokens.contains("ü"));
    }

    @Test
    public void nonCharacterPositionsProduceNoPresentation() {
        assertNull("modifiers are not table cells", LayoutOverlay.forHid(us, 0xE1));
        assertNull("space is not a cell", LayoutOverlay.forHid(fr, 0x2C));
    }

    @Test
    public void everyCandidateOnEveryTableCanBeSent() {
        for (LayoutTable table : LayoutTableRegistry.registered().values()) {
            for (LayoutCell cell : table.cells()) {
                LayoutOverlay.Presentation p = LayoutOverlay.forHid(table, cell.hid);
                if (p == null || p.alternates == null) {
                    continue;
                }
                for (String token : tokens(p.alternates)) {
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
                LayoutOverlay.Presentation p = LayoutOverlay.forHid(table, cell.hid);
                if (p == null || p.alternates == null) {
                    continue;
                }
                assertTrue(table.id() + " cell 0x" + Integer.toHexString(cell.hid)
                                + " exceeds the long-press grid",
                        tokens(p.alternates).size() <= LayoutOverlay.MAX_CANDIDATES);
            }
        }
    }

    private static List<String> tokens(String joined) {
        List<String> out = new ArrayList<>();
        if (joined == null) {
            return out;
        }
        for (String token : joined.split(",", -1)) {
            if (!token.isEmpty()) {
                out.add(token);
            }
        }
        return out;
    }
}
