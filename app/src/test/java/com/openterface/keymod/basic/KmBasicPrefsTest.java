package com.openterface.keymod.basic;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Unit tests for {@link KmBasicKeyboardPrefs} and {@link KmBasicTouchpadPrefs}.
 *
 * <p>Covers:
 * <ul>
 *   <li>Modifier behavior (momentary chord vs sticky)</li>
 *   <li>Chord sustain HID toggle</li>
 *   <li>Long press behavior (repeat vs hold)</li>
 *   <li>Strip scroll sensitivity clamping (20–200)</li>
 * </ul>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KmBasicPrefsTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit();
    }

    // ── KmBasicKeyboardPrefs ─────────────────────────────────────────────

    @Test
    public void keyboard_defaultIsMomentaryChord() {
        assertTrue("Default should be momentary chord mode",
                KmBasicKeyboardPrefs.isMomentaryChordMode(context));
    }

    @Test
    public void keyboard_setSticky_thenNotMomentary() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit().putString(KmBasicKeyboardPrefs.PREF_KEY, KmBasicKeyboardPrefs.VALUE_STICKY).commit();

        assertFalse(KmBasicKeyboardPrefs.isMomentaryChordMode(context));
    }

    @Test
    public void keyboard_chordSustainHid_defaultTrue() {
        assertTrue(KmBasicKeyboardPrefs.isChordSustainHidEnabled(context));
    }

    @Test
    public void keyboard_longPress_defaultRepeat() {
        assertFalse("Default should be repeat, not hold",
                KmBasicKeyboardPrefs.isLongPressSustainedHoldMode(context));
    }

    @Test
    public void keyboard_longPress_holdMode() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit().putString(KmBasicKeyboardPrefs.PREF_LONG_PRESS_BEHAVIOR,
                KmBasicKeyboardPrefs.VALUE_LONG_PRESS_HOLD).commit();

        assertTrue(KmBasicKeyboardPrefs.isLongPressSustainedHoldMode(context));
    }

    // ── KmBasicTouchpadPrefs ─────────────────────────────────────────────

    @Test
    public void touchpad_stripSensitivity_default100() {
        assertEquals(100, KmBasicTouchpadPrefs.getStripScrollSensitivityPercent(context));
    }

    @Test
    public void touchpad_stripSensitivity_clampedLow() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit().putInt(KmBasicTouchpadPrefs.PREF_STRIP_SCROLL_SENSITIVITY, 5).commit();

        assertEquals(20, KmBasicTouchpadPrefs.getStripScrollSensitivityPercent(context));
    }

    @Test
    public void touchpad_stripSensitivity_clampedHigh() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit().putInt(KmBasicTouchpadPrefs.PREF_STRIP_SCROLL_SENSITIVITY, 500).commit();

        assertEquals(200, KmBasicTouchpadPrefs.getStripScrollSensitivityPercent(context));
    }

    @Test
    public void touchpad_stripSensitivity_normalValue() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(context);
        sp.edit().putInt(KmBasicTouchpadPrefs.PREF_STRIP_SCROLL_SENSITIVITY, 150).commit();

        assertEquals(150, KmBasicTouchpadPrefs.getStripScrollSensitivityPercent(context));
    }
}
