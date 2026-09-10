package com.openterface.keymod.prefs;

import static org.junit.Assert.*;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Unit tests for {@link KmProTouchpadPrefs}.
 *
 * <p>Covers:
 * <ul>
 *   <li>{@code clampMode} pure function (boundary values)</li>
 *   <li>Mode read/write round-trip via SharedPreferences</li>
 *   <li>Derived queries (isHybridMode, showsMouseKeyStrip, etc.)</li>
 *   <li>Scroll strip enabled toggle</li>
 *   <li>Strip scroll sensitivity clamping (20–200)</li>
 * </ul>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KmProTouchpadPrefsTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("AppPrefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    // ── clampMode pure function ──────────────────────────────────────────

    @Test
    public void clampMode_validValues() {
        assertEquals(0, KmProTouchpadPrefs.clampMode(0));
        assertEquals(1, KmProTouchpadPrefs.clampMode(1));
        assertEquals(2, KmProTouchpadPrefs.clampMode(2));
    }

    @Test
    public void clampMode_negative_returnsGesturesOnly() {
        assertEquals(0, KmProTouchpadPrefs.clampMode(-1));
    }

    @Test
    public void clampMode_tooHigh_returnsGesturesOnly() {
        assertEquals(0, KmProTouchpadPrefs.clampMode(3));
        assertEquals(0, KmProTouchpadPrefs.clampMode(99));
    }

    @Test
    public void clampMode_integerMin_returnsGesturesOnly() {
        assertEquals(0, KmProTouchpadPrefs.clampMode(Integer.MIN_VALUE));
    }

    // ── Mode read/write ──────────────────────────────────────────────────

    @Test
    public void readMode_default_returnsGesturesOnly() {
        assertEquals(KmProTouchpadPrefs.MODE_GESTURES_ONLY, KmProTouchpadPrefs.readMode(context));
    }

    @Test
    public void writeMode_thenReadMode_roundtrip() {
        KmProTouchpadPrefs.writeMode(context, 1);
        assertEquals(1, KmProTouchpadPrefs.readMode(context));

        KmProTouchpadPrefs.writeMode(context, 2);
        assertEquals(2, KmProTouchpadPrefs.readMode(context));
    }

    @Test
    public void writeMode_invalidValue_clampsOnRead() {
        // writeMode itself calls clampMode, so writing 99 stores 0
        KmProTouchpadPrefs.writeMode(context, 99);
        assertEquals(0, KmProTouchpadPrefs.readMode(context));
    }

    // ── Derived queries ──────────────────────────────────────────────────

    @Test
    public void isHybridMode_trueWhenMode2() {
        KmProTouchpadPrefs.writeMode(context, KmProTouchpadPrefs.MODE_HYBRID);
        assertTrue(KmProTouchpadPrefs.isHybridMode(context));
    }

    @Test
    public void isHybridMode_falseWhenMode0() {
        KmProTouchpadPrefs.writeMode(context, KmProTouchpadPrefs.MODE_GESTURES_ONLY);
        assertFalse(KmProTouchpadPrefs.isHybridMode(context));
    }

    @Test
    public void showsMouseKeyStrip_mode1And2() {
        KmProTouchpadPrefs.writeMode(context, KmProTouchpadPrefs.MODE_MOUSE_KEYS_BASIC);
        assertTrue(KmProTouchpadPrefs.showsMouseKeyStrip(context));

        KmProTouchpadPrefs.writeMode(context, KmProTouchpadPrefs.MODE_HYBRID);
        assertTrue(KmProTouchpadPrefs.showsMouseKeyStrip(context));
    }

    @Test
    public void showsMouseKeyStrip_falseForGesturesOnly() {
        KmProTouchpadPrefs.writeMode(context, KmProTouchpadPrefs.MODE_GESTURES_ONLY);
        assertFalse(KmProTouchpadPrefs.showsMouseKeyStrip(context));
    }

    @Test
    public void isPadPlusMouseKeysNoTouchClickGestures_mode1Only() {
        KmProTouchpadPrefs.writeMode(context, KmProTouchpadPrefs.MODE_MOUSE_KEYS_BASIC);
        assertTrue(KmProTouchpadPrefs.isPadPlusMouseKeysNoTouchClickGestures(context));

        KmProTouchpadPrefs.writeMode(context, KmProTouchpadPrefs.MODE_HYBRID);
        assertFalse(KmProTouchpadPrefs.isPadPlusMouseKeysNoTouchClickGestures(context));

        KmProTouchpadPrefs.writeMode(context, KmProTouchpadPrefs.MODE_GESTURES_ONLY);
        assertFalse(KmProTouchpadPrefs.isPadPlusMouseKeysNoTouchClickGestures(context));
    }

    // ── Scroll strip enabled ─────────────────────────────────────────────

    @Test
    public void scrollStripEnabled_defaultTrue() {
        assertTrue(KmProTouchpadPrefs.isScrollStripEnabled(context));
    }

    @Test
    public void writeScrollStripEnabled_roundtrip() {
        KmProTouchpadPrefs.writeScrollStripEnabled(context, false);
        assertFalse(KmProTouchpadPrefs.isScrollStripEnabled(context));

        KmProTouchpadPrefs.writeScrollStripEnabled(context, true);
        assertTrue(KmProTouchpadPrefs.isScrollStripEnabled(context));
    }

    // ── Strip scroll sensitivity ─────────────────────────────────────────

    @Test
    public void stripScrollSensitivity_default100() {
        assertEquals(100, KmProTouchpadPrefs.getStripScrollSensitivityPercent(context));
    }

    @Test
    public void stripScrollSensitivity_clamped_low() {
        KmProTouchpadPrefs.writeStripScrollSensitivityPercent(context, 5);
        assertEquals(20, KmProTouchpadPrefs.getStripScrollSensitivityPercent(context));
    }

    @Test
    public void stripScrollSensitivity_clamped_high() {
        KmProTouchpadPrefs.writeStripScrollSensitivityPercent(context, 500);
        assertEquals(200, KmProTouchpadPrefs.getStripScrollSensitivityPercent(context));
    }

    @Test
    public void stripScrollSensitivity_roundtrip() {
        KmProTouchpadPrefs.writeStripScrollSensitivityPercent(context, 150);
        assertEquals(150, KmProTouchpadPrefs.getStripScrollSensitivityPercent(context));
    }
}
