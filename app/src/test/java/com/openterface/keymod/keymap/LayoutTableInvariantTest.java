package com.openterface.keymod.keymap;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.openterface.keymod.keyboard.Modifier;

import org.junit.Test;

/**
 * Table-level invariants. These are the rules that keep the on-screen key cap and the bytes
 * sent to the host in agreement, so they are asserted against a synthetic table rather than
 * against one language's data.
 */
public class LayoutTableInvariantTest {

    private static LayoutTable.Builder base() {
        return LayoutTable.builder(LayoutId.US)
                .cell(0x04, 'a', 'A')
                .cell(0x05, 'b', 'B')
                .cell(0x2F, '^', '¨')
                .cell(0x34, '`', '~')
                .cell(0x2C, '\u0000', '\u0000');
    }

    @Test
    public void duplicateHidPositionIsRejected() {
        try {
            LayoutTable.builder(LayoutId.US)
                    .cell(0x04, 'a', 'A')
                    .cell(0x04, 'b', 'B');
            fail("expected duplicate HID to be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("0x4"));
        }
    }

    @Test
    public void deadKeyOnUndefinedPositionIsRejected() {
        try {
            LayoutTable.builder(LayoutId.US).dead(0x2F, LayoutCell.LEVEL_BASE, '^');
            fail("expected dead key on undefined position to be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("undefined"));
        }
    }

    @Test
    public void deadKeyAccentMustMatchKeyCap() {
        try {
            base().dead(0x2F, LayoutCell.LEVEL_BASE, '~');
            fail("expected accent mismatch to be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("does not match"));
        }
    }

    @Test
    public void duplicateDeadKeyAccentIsRejected() {
        try {
            LayoutTable.builder(LayoutId.US)
                    .cell(0x2F, '^', '[')
                    .cell(0x30, '^', ']')
                    .dead(0x2F, LayoutCell.LEVEL_BASE, '^')
                    .dead(0x30, LayoutCell.LEVEL_BASE, '^');
            fail("expected duplicate accent to be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("duplicate"));
        }
    }

    @Test
    public void directLevelsUseTheDocumentedModifierBytes() {
        LayoutTable table = base().build();
        assertStrokes(table.directStrokes('a'), new KeyStroke(0, 0x04));
        assertStrokes(table.directStrokes('A'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04));
    }

    @Test
    public void deadKeyPositionIsNotIndexedAsADirectCharacter() {
        LayoutTable table = base().dead(0x2F, LayoutCell.LEVEL_BASE, '^').build();
        assertNull("the ^ position is a dead key, it must not be sent as a literal",
                table.directStrokes('^'));
        assertTrue(table.isDeadKeyLevel(0x2F, LayoutCell.LEVEL_BASE));
        assertFalse(table.isDeadKeyLevel(0x2F, LayoutCell.LEVEL_SHIFT));
    }

    @Test
    public void compositionUsesTheDeadKeyThenTheBaseKey() {
        LayoutTable table = base().dead(0x2F, LayoutCell.LEVEL_BASE, '^').build();
        KeyStroke[] strokes = table.resolve('â');
        assertNotNull(strokes);
        assertEquals(2, strokes.length);
        assertEquals(new KeyStroke(0, 0x2F), strokes[0]);
        assertEquals(new KeyStroke(0, 0x04), strokes[1]);
    }

    @Test
    public void compositionCarriesTheShiftOfTheBaseCharacter() {
        LayoutTable table = base().dead(0x2F, LayoutCell.LEVEL_BASE, '^').build();
        KeyStroke[] strokes = table.compose('Â');
        assertNotNull(strokes);
        assertEquals(2, strokes.length);
        assertEquals(new KeyStroke(0, 0x2F), strokes[0]);
        assertEquals(new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04), strokes[1]);
    }

    @Test
    public void compositionOfAnUnknownAccentYieldsNothing() {
        LayoutTable table = base().dead(0x2F, LayoutCell.LEVEL_BASE, '^').build();
        // 'ø' has no canonical decomposition, and 'ã' needs a tilde dead key that this
        // synthetic table does not declare.
        assertNull(table.compose('ø'));
        assertNull(table.compose('ã'));
    }

    @Test
    public void charactersThatAreNeitherPrintedNorComposableResolveToNull() {
        LayoutTable table = base().build();
        assertNull(table.resolve('€'));
        assertNull(table.resolve('\u4e2d'));
    }

    @Test
    public void tablesAreImmutableAfterBuild() {
        LayoutTable table = base().build();
        KeyStroke[] first = table.directStrokes('a');
        first[0] = new KeyStroke(Modifier.LEFT_CTRL.mask, 0x99);
        assertStrokes(table.directStrokes('a'), new KeyStroke(0, 0x04));
        assertEquals(5, table.cellCount());
    }

    @Test
    public void duplicatesAreReportedButKeepTheFirstDeclaration() {
        LayoutTable table = LayoutTable.builder(LayoutId.US)
                .cell(0x2E, '=', '+')
                .cell(0x64, '<', '>')
                .cell(0x36, ',', '<')
                .build();
        assertEquals(1, table.duplicateCharacters().size());
        assertEquals(Character.valueOf('<'), table.duplicateCharacters().get(0));
        // 0x64 is declared before 0x36, so it owns the character and wins.
        assertStrokes(table.directStrokes('<'), new KeyStroke(0, 0x64));
    }

    private static void assertStrokes(KeyStroke[] actual, KeyStroke... expected) {
        assertNotNull(actual);
        assertArrayEquals(expected, actual);
    }
}
