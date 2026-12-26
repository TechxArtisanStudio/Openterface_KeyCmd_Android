package com.openterface.keymod.voice;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for {@link LocalActionExecutor} token parsing logic.
 *
 * <p>These tests verify the regex pattern and text-stripping behavior
 * without needing a real device (no actual action execution).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LocalActionExecutorUnitTest {

    // -----------------------------------------------------------------------
    // Pattern matching
    // -----------------------------------------------------------------------

    @Test
    public void containsLocalToken_simpleAction() {
        assertTrue(LocalActionExecutor.containsLocalToken("<LOCAL:volume_up>"));
    }

    @Test
    public void containsLocalToken_withParam() {
        assertTrue(LocalActionExecutor.containsLocalToken("<LOCAL:open_app:camera>"));
    }

    @Test
    public void containsLocalToken_mixedWithHidTokens() {
        assertTrue(LocalActionExecutor.containsLocalToken(
                "<LOCAL:volume_up><CMD>s</CMD>"));
    }

    @Test
    public void containsLocalToken_noLocalToken() {
        assertFalse(LocalActionExecutor.containsLocalToken("<CMD>s</CMD>"));
    }

    @Test
    public void containsLocalToken_plainText() {
        assertFalse(LocalActionExecutor.containsLocalToken("hello world"));
    }

    @Test
    public void containsLocalToken_null() {
        assertFalse(LocalActionExecutor.containsLocalToken(null));
    }

    @Test
    public void containsLocalToken_empty() {
        assertFalse(LocalActionExecutor.containsLocalToken(""));
    }

    // -----------------------------------------------------------------------
    // Pattern structure
    // -----------------------------------------------------------------------

    @Test
    public void pattern_matchesAllSupportedActions() {
        String[] actions = {
                "volume_up", "volume_down",
                "brightness_up", "brightness_down",
                "open_app", "flashlight",
                "settings", "wifi_settings",
                "bluetooth_settings", "display_settings"
        };
        for (String action : actions) {
            assertTrue("Pattern should match <LOCAL:" + action + ">",
                    LocalActionExecutor.LOCAL_TOKEN_PATTERN.matcher("<LOCAL:" + action + ">").find());
        }
    }

    @Test
    public void pattern_matchesActionWithParam() {
        java.util.regex.Matcher m = LocalActionExecutor.LOCAL_TOKEN_PATTERN
                .matcher("<LOCAL:open_app:camera>");
        assertTrue(m.find());
        assertEquals("open_app", m.group(1));
        assertEquals("camera", m.group(2));
    }

    @Test
    public void pattern_matchesActionWithoutParam() {
        java.util.regex.Matcher m = LocalActionExecutor.LOCAL_TOKEN_PATTERN
                .matcher("<LOCAL:volume_up>");
        assertTrue(m.find());
        assertEquals("volume_up", m.group(1));
        assertNull("Param should be null for no-param actions", m.group(2));
    }

    @Test
    public void pattern_doesNotMatchHidTokens() {
        assertFalse(LocalActionExecutor.LOCAL_TOKEN_PATTERN
                .matcher("<CMD>s</CMD>").find());
        assertFalse(LocalActionExecutor.LOCAL_TOKEN_PATTERN
                .matcher("<CTRL>a</CTRL>").find());
    }

    @Test
    public void pattern_doesNotMatchMalformedTokens() {
        assertFalse(LocalActionExecutor.LOCAL_TOKEN_PATTERN
                .matcher("<LOCAL:>").find());
        assertFalse(LocalActionExecutor.LOCAL_TOKEN_PATTERN
                .matcher("<LOCAL:VOLUME_UP>").find()); // uppercase not matched
        assertFalse(LocalActionExecutor.LOCAL_TOKEN_PATTERN
                .matcher("LOCAL:volume_up").find()); // no angle brackets
    }
}
