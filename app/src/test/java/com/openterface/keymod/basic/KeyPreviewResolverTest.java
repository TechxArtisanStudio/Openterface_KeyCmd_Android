package com.openterface.keymod.basic;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * Locks the press-preview priority rules: AltGr label, then Shift label, then letter case, then the
 * primary label. Level 4 (Shift+AltGr) is deliberately not modelled.
 */
public class KeyPreviewResolverTest {

    private static String resolve(String primary, String shift, String altGr,
                                  boolean altGrActive, boolean shiftActive, boolean letterUpperCase) {
        return KeyPreviewResolver.resolve(
                primary, shift, altGr, altGrActive, shiftActive, letterUpperCase);
    }

    @Test
    public void noModifiersShowsPrimaryLabel() {
        assertEquals("5", resolve("5", "%", "€", false, false, false));
        assertEquals("e", resolve("E", null, "€", false, false, false));
    }

    @Test
    public void shiftShowsShiftLabel() {
        assertEquals("%", resolve("5", "%", "€", false, true, false));
    }

    @Test
    public void altGrShowsAltGrLabel() {
        assertEquals("€", resolve("5", "%", "€", true, false, false));
        assertEquals("€", resolve("E", null, "€", true, false, false));
        assertEquals("@", resolve("Q", null, "@", true, false, false));
    }

    @Test
    public void altGrWinsOverShiftAndCapsLock() {
        assertEquals("€", resolve("5", "%", "€", true, true, false));
        assertEquals("€", resolve("E", null, "€", true, true, false));
        assertEquals("€", resolve("E", null, "€", true, true, true));
    }

    @Test
    public void altGrWithoutLabelFallsBackToShiftThenPrimary() {
        assertEquals("!", resolve("1", "!", null, true, true, false));
        assertEquals("1", resolve("1", "!", null, true, false, false));
        assertEquals("1", resolve("1", null, null, false, true, false));
    }

    @Test
    public void emptyAltGrLabelIsIgnored() {
        assertEquals("5", resolve("5", "%", "", true, false, false));
    }

    @Test
    public void lettersUseTheUpperDecisionComputedByTheSendPath() {
        assertEquals("e", resolve("E", null, null, false, false, false));
        assertEquals("E", resolve("E", null, null, false, false, true));
        assertEquals("e", resolve("E", null, null, false, true, false));
        assertEquals("E", resolve("E", null, null, false, true, true));
    }

    @Test
    public void shiftLabelWinsOverCaseFolding() {
        // Italian "è" prints "é" on the Shift layer; French "é" prints "2".
        assertEquals("é", resolve("è", "é", "[", false, true, false));
        assertEquals("2", resolve("é", "2", "~", false, true, false));
        assertEquals("[", resolve("è", "é", "[", true, true, false));
    }

    @Test
    public void germanSharpSKeepsItsPrintedLabel() {
        // "ß".toUpperCase() is "SS" (two chars), so it must not go through the case toggle.
        assertEquals("ß", resolve("ß", "?", "\\", false, false, true));
        assertEquals("?", resolve("ß", "?", "\\", false, true, false));
        assertEquals("\\", resolve("ß", "?", "\\", true, false, false));
    }
}
