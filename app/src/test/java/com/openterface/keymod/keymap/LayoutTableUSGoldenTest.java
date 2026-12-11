package com.openterface.keymod.keymap;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.tables.LayoutTableUS;

import org.junit.Test;

/**
 * Golden fixture for the US table. These expectations are the HID Report Descriptor's own
 * usage ids, so a mismatch means the table - not the test - is wrong.
 */
public class LayoutTableUSGoldenTest {

    private final LayoutTable table = LayoutTableUS.table();

    @Test
    public void tableIdentifiesItselfAsUs() {
        assertEquals(LayoutId.US, table.id());
        assertTrue(table.duplicateCharacters().toString(), table.duplicateCharacters().isEmpty());
    }

    @Test
    public void everyLetterMapsToItsHidUsageWithoutShift() {
        for (int i = 0; i < 26; i++) {
            char lower = (char) ('a' + i);
            char upper = (char) ('A' + i);
            assertStrokes(table.resolve(lower), new KeyStroke(0, 0x04 + i));
            assertStrokes(table.resolve(upper), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04 + i));
        }
    }

    @Test
    public void numberRowAndShiftSymbols() {
        char[] base = {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'};
        char[] shift = {'!', '@', '#', '$', '%', '^', '&', '*', '(', ')'};
        for (int i = 0; i < base.length; i++) {
            assertStrokes(table.resolve(base[i]), new KeyStroke(0, 0x1E + i));
            assertStrokes(table.resolve(shift[i]), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1E + i));
        }
    }

    @Test
    public void punctuationRow() {
        assertStrokes(table.resolve('-'), new KeyStroke(0, 0x2D));
        assertStrokes(table.resolve('_'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
        assertStrokes(table.resolve('='), new KeyStroke(0, 0x2E));
        assertStrokes(table.resolve('+'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
        assertStrokes(table.resolve('['), new KeyStroke(0, 0x2F));
        assertStrokes(table.resolve('{'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(table.resolve(']'), new KeyStroke(0, 0x30));
        assertStrokes(table.resolve('}'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x30));
        assertStrokes(table.resolve('\\'), new KeyStroke(0, 0x31));
        assertStrokes(table.resolve('|'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x31));
        assertStrokes(table.resolve(';'), new KeyStroke(0, 0x33));
        assertStrokes(table.resolve(':'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(table.resolve('\''), new KeyStroke(0, 0x34));
        assertStrokes(table.resolve('"'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
        assertStrokes(table.resolve('`'), new KeyStroke(0, 0x35));
        assertStrokes(table.resolve('~'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
        assertStrokes(table.resolve(','), new KeyStroke(0, 0x36));
        assertStrokes(table.resolve('<'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x36));
        assertStrokes(table.resolve('.'), new KeyStroke(0, 0x37));
        assertStrokes(table.resolve('>'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x37));
        assertStrokes(table.resolve('/'), new KeyStroke(0, 0x38));
        assertStrokes(table.resolve('?'), new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x38));
    }

    @Test
    public void usHasNoAltGrLayerAndNoDeadKeys() {
        assertTrue(table.deadKeyAccents().isEmpty());
        for (LayoutCell cell : table.cells()) {
            assertFalse("0x" + Integer.toHexString(cell.hid) + " should not need AltGr",
                    cell.hasAltGrLayer());
        }
    }

    @Test
    public void charactersOutsideTheAnsiLayoutAreNotResolved() {
        assertNull(table.resolve('€'));
        assertNull(table.resolve('ß'));
        assertNull(table.resolve('é'));
        assertNull(table.resolve('£'));
    }

    @Test
    public void ansiFrameHasNoIsoKey() {
        assertNull(table.cell(0x64));
        assertNotNull(table.cell(0x31));
    }

    @Test
    public void cellCountMatchesTheAnsiKeySet() {
        // 26 letters + 10 digits + 11 symbol positions.
        assertEquals(47, table.cellCount());
    }

    private static void assertStrokes(KeyStroke[] actual, KeyStroke... expected) {
        assertNotNull(actual);
        assertArrayEquals(expected, actual);
    }
}
