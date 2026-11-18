package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden values for the British table. The letters are the ones a UK host produces on the key
 * positions a US keyboard also has; the differences are all in the top and bottom rows.
 */
public class LayoutTableUKGoldenTest {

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
}
