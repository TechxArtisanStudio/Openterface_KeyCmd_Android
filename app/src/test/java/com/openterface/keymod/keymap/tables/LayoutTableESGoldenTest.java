package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertEquals;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden values for the Spanish (es-ES) table. Spain puts {@code ñ} where US keeps the semicolon,
 * gives the inverted marks a whole key and hides the Unicode symbols behind AltGr.
 */
public class LayoutTableESGoldenTest {

    private final LayoutTable es = LayoutTableES.table();

    @Test
    public void enyeSitsOnTheSemicolonPosition() {
        assertStrokes(es, 'ñ', new KeyStroke(0, 0x33));
        assertStrokes(es, 'Ñ', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(es, 'ç', new KeyStroke(0, 0x31));
    }

    @Test
    public void theInvertedMarksHaveTheirOwnKey() {
        assertStrokes(es, '¡', new KeyStroke(0, 0x2E));
        assertStrokes(es, '¿', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
        assertStrokes(es, '\'', new KeyStroke(0, 0x2D));
        assertStrokes(es, '?', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
    }

    @Test
    public void fourDeadKeysComposeTheAccentedVowels() {
        assertEquals(4, es.deadKeyAccents().size());
        assertStrokes(es, 'á', new KeyStroke(0, 0x34), new KeyStroke(0, 0x04));
        assertStrokes(es, 'é', new KeyStroke(0, 0x34), new KeyStroke(0, 0x08));
        assertStrokes(es, 'ü', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34),
                new KeyStroke(0, 0x18));
        assertStrokes(es, 'â', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F),
                new KeyStroke(0, 0x04));
        assertStrokes(es, 'à', new KeyStroke(0, 0x2F), new KeyStroke(0, 0x04));
    }

    @Test
    public void altGrCarriesTheSymbolsTheLayoutHides() {
        assertStrokes(es, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1F));
        assertStrokes(es, '#', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x20));
        assertStrokes(es, '|', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1E));
        assertStrokes(es, '~', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x21));
        assertStrokes(es, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
        assertStrokes(es, '\\', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x35));
        assertStrokes(es, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2F));
        assertStrokes(es, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30));
        assertStrokes(es, 'º', new KeyStroke(0, 0x35));
        assertStrokes(es, 'ª', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(es, "ñÑáéíóúü¿¡€#[]{}@\\|~ºªç");
        assertResolves(es, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertResolves(es, "!\"$%&'()*+,-./0123456789:;<=>?`^");
    }
}