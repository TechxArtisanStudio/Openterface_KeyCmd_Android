package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertNotProduced;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertEquals;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden values for the Italian table. The accented vowels own whole positions, so this layout
 * needs no dead keys at all; the brackets move to AltGr to make room for them.
 */
public class LayoutTableITGoldenTest {

    private final LayoutTable it = LayoutTableIT.table();

    @Test
    public void theAccentedVowelsHaveTheirOwnKeys() {
        assertStrokes(it, 'à', new KeyStroke(0, 0x34));
        assertStrokes(it, 'è', new KeyStroke(0, 0x2F));
        assertStrokes(it, 'é', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(it, 'ì', new KeyStroke(0, 0x2E));
        assertStrokes(it, 'ò', new KeyStroke(0, 0x33));
        assertStrokes(it, 'ù', new KeyStroke(0, 0x32));
        assertStrokes(it, 'ç', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
    }

    @Test
    public void bracketsAndTheAtSignAreAltGrCharacters() {
        assertStrokes(it, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2F));
        assertStrokes(it, '{', new KeyStroke(Modifier.RIGHT_ALT.mask | Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(it, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30));
        assertStrokes(it, '}', new KeyStroke(Modifier.RIGHT_ALT.mask | Modifier.LEFT_SHIFT.mask, 0x30));
        assertStrokes(it, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x33));
        assertStrokes(it, '#', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x34));
        assertStrokes(it, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
        assertStrokes(it, '\\', new KeyStroke(0, 0x35));
        assertStrokes(it, '|', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x35));
    }

    @Test
    public void thereAreNoDeadKeysToArm() {
        assertEquals(0, it.deadKeyAccents().size());
        assertStrokes(it, '^', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(it, "àèéìòù€#[]{}@\\|°ç§");
        assertResolves(it, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertResolves(it, "!\"$%&'()*+,-./0123456789:;<=>?");
    }

    @Test
    public void theTwoCharactersAnItalianKeyboardCannotType() {
        // Neither the grave accent nor the tilde has a position on it-IT; they are typed here
        // through the OS Unicode fallback rather than guessed onto a neighbouring key.
        assertNotProduced(it, "`~");
    }
}
