package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertEquals;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden values for the Danish table. The three extra letters own the end of the symbol row and
 * five accents are armed rather than typed, which is what makes the Swedish and German vowels
 * reachable from a Danish keyboard.
 */
public class LayoutTableDanishGoldenTest {

    private final LayoutTable dk = LayoutTableDK.table();

    @Test
    public void theThreeDanishLettersHaveTheirOwnKeys() {
        assertStrokes(dk, 'å', new KeyStroke(0, 0x2F));
        assertStrokes(dk, 'Å', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(dk, 'æ', new KeyStroke(0, 0x33));
        assertStrokes(dk, 'Æ', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(dk, 'ø', new KeyStroke(0, 0x34));
        assertStrokes(dk, 'Ø', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
    }

    @Test
    public void plusAndTheQuestionMarkLeadTheSymbolRow() {
        assertStrokes(dk, '+', new KeyStroke(0, 0x2D));
        assertStrokes(dk, '?', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
        assertStrokes(dk, '½', new KeyStroke(0, 0x35));
        assertStrokes(dk, '§', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
        assertStrokes(dk, '¤', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x21));
    }

    @Test
    public void altGrCarriesCurrencyAndBrackets() {
        assertStrokes(dk, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x1F));
        assertStrokes(dk, '£', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x20));
        assertStrokes(dk, '$', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x21));
        assertStrokes(dk, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x22));
        assertStrokes(dk, '{', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x24));
        assertStrokes(dk, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x25));
        assertStrokes(dk, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x26));
        assertStrokes(dk, '}', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x27));
        assertStrokes(dk, '\\', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x64));
    }

    @Test
    public void fiveAccentsAreArmedRatherThanTyped() {
        assertEquals(5, dk.deadKeyAccents().size());
        assertStrokes(dk, 'ä', new KeyStroke(0, 0x30), new KeyStroke(0, 0x04));
        assertStrokes(dk, 'ö', new KeyStroke(0, 0x30), new KeyStroke(0, 0x12));
        assertStrokes(dk, 'á', new KeyStroke(0, 0x2E), new KeyStroke(0, 0x04));
        assertStrokes(dk, 'à', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E),
                new KeyStroke(0, 0x04));
        assertStrokes(dk, '~', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30),
                new KeyStroke(0, LayoutTable.HID_SPACE));
        assertStrokes(dk, '^', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x30),
                new KeyStroke(0, LayoutTable.HID_SPACE));
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(dk, "æÆøØåÅäÄöÖ€$@£{}[]~¤½§|\\");
        assertResolves(dk, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertResolves(dk, "!\"#%&'()*+,-./0123456789:;<=>?");
    }
}
