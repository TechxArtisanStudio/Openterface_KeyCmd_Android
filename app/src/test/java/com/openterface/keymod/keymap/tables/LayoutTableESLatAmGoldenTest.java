package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertEquals;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden values for the Latin American table. It looks close to Spain but the symbols moved:
 * {@code @} needs AltGr+Q, the braces split across 0x34 and 0x31, and three dead keys are
 * declared ({@code ´ ¨} on 0x2F, {@code ^} on AltGr+0x34).
 */
public class LayoutTableESLatAmGoldenTest {

    private final LayoutTable latam = LayoutTableESLatAm.table();

    @Test
    public void atSignMovedToAltGrQ() {
        assertStrokes(latam, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x14));
        assertStrokes(latam, '|', new KeyStroke(0, 0x35));
        assertStrokes(latam, '#', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x20));
    }

    @Test
    public void enyeAndTheInvertedMarks() {
        assertStrokes(latam, 'ñ', new KeyStroke(0, 0x33));
        assertStrokes(latam, 'Ñ', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(latam, '¿', new KeyStroke(0, 0x2E));
        assertStrokes(latam, '¡', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
    }

    @Test
    public void threeDeadKeysShareTwoPositions() {
        assertEquals(3, latam.deadKeyAccents().size());
        assertStrokes(latam, 'á', new KeyStroke(0, 0x2F), new KeyStroke(0, 0x04));
        assertStrokes(latam, 'é', new KeyStroke(0, 0x2F), new KeyStroke(0, 0x08));
        assertStrokes(latam, 'ü', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F),
                new KeyStroke(0, 0x18));
        assertStrokes(latam, 'â', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x34),
                new KeyStroke(0, 0x04));
    }

    @Test
    public void theLoneCircumflexIsCommittedWithSpace() {
        assertStrokes(latam, '^', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x34),
                new KeyStroke(0, 0x2C));
    }

    @Test
    public void theBracesSplitAcrossTwoPositions() {
        assertStrokes(latam, '{', new KeyStroke(0, 0x34));
        assertStrokes(latam, '[', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
        assertStrokes(latam, '}', new KeyStroke(0, 0x31));
        assertStrokes(latam, ']', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x31));
    }

    @Test
    public void theIsoCornersCarryTheirAltGrCharacters() {
        assertStrokes(latam, '\\', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2D));
        assertStrokes(latam, '~', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30));
        assertStrokes(latam, '°', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
        assertStrokes(latam, '¬', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x35));
    }

    @Test
    public void everyLatinAmericanCharacterResolves() {
        assertResolves(latam, "ñÑáéíóúü¿¡@#{}[]|€_~\\^°¬");
    }
}
