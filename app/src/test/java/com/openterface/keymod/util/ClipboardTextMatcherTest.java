package com.openterface.keymod.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClipboardTextMatcherTest {

    @Test
    public void exactMatch_isPaste() {
        assertTrue(ClipboardTextMatcher.matches("TxaGuest2026", "TxaGuest2026"));
    }

    @Test
    public void trailingLineBreaksOnClipboard_areIgnored() {
        assertTrue(ClipboardTextMatcher.matches("secret", "secret\n"));
        assertTrue(ClipboardTextMatcher.matches("secret", "secret\r\n"));
        assertTrue(ClipboardTextMatcher.matches("secret\n", "secret"));
    }

    @Test
    public void differentText_isNotPaste() {
        assertFalse(ClipboardTextMatcher.matches("hello", "world"));
        assertFalse(ClipboardTextMatcher.matches("secret", "secret "));
        assertFalse(ClipboardTextMatcher.matches("sec", "secret"));
    }

    @Test
    public void nullOrEmpty_isNotPaste() {
        assertFalse(ClipboardTextMatcher.matches(null, "secret"));
        assertFalse(ClipboardTextMatcher.matches("secret", null));
        assertFalse(ClipboardTextMatcher.matches("", ""));
        assertFalse(ClipboardTextMatcher.matches("\n", "\n"));
    }
}
