package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden values for the German table. The two things a user notices first are asserted here:
 * {@code z} and {@code y} are swapped, and everything a US keyboard prints in plain sight
 * ({@code @ \ { } [ ] ~}) is an AltGr character.
 */
public class LayoutTableDEGoldenTest {

    private final LayoutTable de = LayoutTableDE.table();

    @Test
    public void qwertzSwapsYAndZ() {
        assertStrokes(de, 'z', new KeyStroke(0, 0x1C));
        assertStrokes(de, 'y', new KeyStroke(0, 0x1D));
        assertStrokes(de, 'Z', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1C));
    }

    @Test
    public void umlautsAndSharpSMoveNoFurther() {
        assertStrokes(de, 'ä', new KeyStroke(0, 0x34));
        assertStrokes(de, 'Ä', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
        assertStrokes(de, 'ö', new KeyStroke(0, 0x33));
        assertStrokes(de, 'ü', new KeyStroke(0, 0x2F));
        assertStrokes(de, 'ß', new KeyStroke(0, 0x2D));
        assertStrokes(de, '?', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
    }

    @Test
    public void altGrCarriesWhatAUsKeyboardPrintsPlainly() {
        assertStrokes(de, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x14));
        assertStrokes(de, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
        assertStrokes(de, 'µ', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x10));
        assertStrokes(de, '\\', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2D));
        assertStrokes(de, '|', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x64));
        assertStrokes(de, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x25));
        assertStrokes(de, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x26));
        assertStrokes(de, '{', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x24));
        assertStrokes(de, '}', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x27));
        assertStrokes(de, '~', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30));
    }

    @Test
    public void theCircumflexIsADeadKeyLikeOnAGermanHost() {
        // A German keyboard arms the accent instead of typing it, so the table must send the
        // dead key followed by Space - not a bare keystroke that would leave the host pending.
        assertStrokes(de, '^', new KeyStroke(0, 0x35),
                new KeyStroke(0, LayoutTable.HID_SPACE));
        assertStrokes(de, 'â', new KeyStroke(0, 0x35), new KeyStroke(0, 0x04));
        assertStrokes(de, 'Â', new KeyStroke(0, 0x35),
                new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04));
        assertStrokes(de, 'é', new KeyStroke(0, 0x2E), new KeyStroke(0, 0x08));
        assertStrokes(de, 'à', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E),
                new KeyStroke(0, 0x04));
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(de, "ßäöüÄÖÜ€@\\{}[]~|^°§µ€");
        assertResolves(de, "!\"#$%&'()*+,-./0123456789:;<=>?`");
        assertResolves(de, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
    }
}
