package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertEveryLetterHasACapOnAPhoneFrame;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertNotProduced;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden values for the Belgian table: French AZERTY letters with the symbols on the base level
 * and the digits behind Shift, which is where Belgian and French part company.
 */
public class LayoutTableBEGoldenTest {

    private final LayoutTable be = LayoutTableBE.table();

    @Test
    public void theLetterBlockIsAzerty() {
        assertStrokes(be, 'a', new KeyStroke(0, 0x14));
        assertStrokes(be, 'q', new KeyStroke(0, 0x04));
        assertStrokes(be, 'w', new KeyStroke(0, 0x1D));
        assertStrokes(be, 'z', new KeyStroke(0, 0x1A));
        assertStrokes(be, 'm', new KeyStroke(0, 0x33));
    }

    @Test
    public void mStaysTypeableAlthoughNoFrameHasItsPosition() {
        // 0x33 is outside every phone frame, so the letter is folded onto the l key next to it.
        // Without the fold a Belgian user has no cap that produces m.
        assertEveryLetterHasACapOnAPhoneFrame(be);
        LayoutCell l = be.cell(0x0F);
        assertNotNull(l);
        assertTrue(l.alternates.contains("m"));
    }

    @Test
    public void symbolsStayOnBaseAndDigitsOnShift() {
        assertStrokes(be, '&', new KeyStroke(0, 0x1E));
        assertStrokes(be, '1', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1E));
        assertStrokes(be, 'é', new KeyStroke(0, 0x1F));
        assertStrokes(be, '2', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1F));
        assertStrokes(be, 'ù', new KeyStroke(0, 0x34));
        assertStrokes(be, '²', new KeyStroke(0, 0x35));
        assertStrokes(be, '³', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
    }

    @Test
    public void altGrCarriesTheSymbolsAndTheEuro() {
        assertStrokes(be, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1F));
        assertStrokes(be, '#', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x20));
        assertStrokes(be, '{', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x26));
        assertStrokes(be, '}', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x27));
        assertStrokes(be, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2F));
        assertStrokes(be, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30));
        assertStrokes(be, '\\', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x64));
        assertStrokes(be, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
    }

    @Test
    public void theFrenchDeadKeyPairComposesTheAccents() {
        assertEquals(2, be.deadKeyAccents().size());
        assertStrokes(be, 'â', new KeyStroke(0, 0x2F), new KeyStroke(0, 0x14));
        assertStrokes(be, 'ë', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F),
                new KeyStroke(0, 0x08));
        assertStrokes(be, '^', new KeyStroke(0, 0x2F),
                new KeyStroke(0, LayoutTable.HID_SPACE));
    }

    @Test
    public void theKnownGapsAreReportedRatherThanGuessed() {
        // Belgian Point and Belgian Comma disagree on where ~ lives, so it is not claimed and
        // goes through the OS Unicode fallback instead of typing a neighbouring key.
        assertNotProduced(be, "~");
        assertResolves(be, "éèàçùâêîôûëï@#{}[]|\\€²³&");
        assertResolves(be, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
    }
}
