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
 * Golden values for the Japanese JIS table. The letter block is ANSI; the punctuation row is not.
 * Kana and the Japanese punctuation are the host IME's business, so they are asserted as
 * unsupported rather than silently mapped onto some key.
 */
public class LayoutTableJPGoldenTest {

    private final LayoutTable jp = LayoutTableJP.table();

    @Test
    public void theLetterBlockIsAnsi() {
        assertStrokes(jp, 'a', new KeyStroke(0, 0x04));
        assertStrokes(jp, 'm', new KeyStroke(0, 0x10));
        assertStrokes(jp, 'A', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04));
    }

    @Test
    public void thePunctuationRowIsRearranged() {
        assertStrokes(jp, '-', new KeyStroke(0, 0x2D));
        assertStrokes(jp, '=', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
        assertStrokes(jp, '^', new KeyStroke(0, 0x2E));
        assertStrokes(jp, '~', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E));
        assertStrokes(jp, '@', new KeyStroke(0, 0x2F));
        assertStrokes(jp, '`', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2F));
        assertStrokes(jp, '[', new KeyStroke(0, 0x30));
        assertStrokes(jp, '{', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x30));
        assertStrokes(jp, ']', new KeyStroke(0, 0x32));
        assertStrokes(jp, '}', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x32));
        assertStrokes(jp, ';', new KeyStroke(0, 0x33));
        assertStrokes(jp, '+', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x33));
        assertStrokes(jp, ':', new KeyStroke(0, 0x34));
        assertStrokes(jp, '*', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
    }

    @Test
    public void parenthesesSitOneKeyLeftOfTheUsPositions() {
        assertStrokes(jp, '(', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x25));
        assertStrokes(jp, ')', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x26));
        assertStrokes(jp, '0', new KeyStroke(0, 0x27));
    }

    @Test
    public void theJisOnlyUsagesAreDeclared() {
        assertStrokes(jp, '¥', new KeyStroke(0, 0x89));
        assertStrokes(jp, '|', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x89));
        assertStrokes(jp, '\\', new KeyStroke(0, 0x87));
        assertStrokes(jp, '_', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x87));
    }

    @Test
    public void kanaPunctuationBelongsToTheHostIme() {
        // 、 。 ・ are what the host IME makes of , . / in kana mode, and 〜 「 」 ＋ ＊ （ ）
        // come out of conversion, so none of them is a keyboard position and none is guessed.
        assertNotProduced(jp, "、。・〜「」＋＊（）");
        assertEquals(0, jp.deadKeyAccents().size());
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(jp, "¥|\\_@`[{]};+:*,<>/?-^~0");
        assertResolves(jp, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
        assertResolves(jp, "!\"#$%&'()");
    }
}
