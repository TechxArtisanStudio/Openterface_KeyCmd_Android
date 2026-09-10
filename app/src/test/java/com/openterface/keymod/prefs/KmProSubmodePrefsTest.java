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
 * Unit tests for {@link KmProSubmodePrefs}.
 *
 * <p>Covers:
 * <ul>
 *   <li>Submode get/set (keyboard, numpad, compose)</li>
 *   <li>Portrait IME surface toggle</li>
 *   <li>Landscape layout (full / split)</li>
 * </ul>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class KmProSubmodePrefsTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("AppPrefs", Context.MODE_PRIVATE).edit().clear().commit();
    }

    // ── Submode ──────────────────────────────────────────────────────────

    @Test
    public void getSubmode_default_keyboard() {
        assertEquals("keyboard", KmProSubmodePrefs.getSubmode(context));
    }

    @Test
    public void setSubmode_thenGet_roundtrip() {
        KmProSubmodePrefs.setSubmode(context, "numpad");
        assertEquals("numpad", KmProSubmodePrefs.getSubmode(context));
    }

    @Test
    public void setSubmode_compose_roundtrip() {
        KmProSubmodePrefs.setSubmode(context, "compose");
        assertEquals("compose", KmProSubmodePrefs.getSubmode(context));
    }

    // ── Portrait IME surface ─────────────────────────────────────────────

    @Test
    public void isPortraitImeSurface_defaultFalse() {
        assertFalse(KmProSubmodePrefs.isPortraitImeSurface(context));
    }

    @Test
    public void setPortraitInputSurface_ime_thenTrue() {
        KmProSubmodePrefs.setPortraitInputSurface(context, true);
        assertTrue(KmProSubmodePrefs.isPortraitImeSurface(context));
    }

    @Test
    public void setPortraitInputSurface_builtIn_thenFalse() {
        KmProSubmodePrefs.setPortraitInputSurface(context, false);
        assertFalse(KmProSubmodePrefs.isPortraitImeSurface(context));
    }

    // ── Landscape layout ─────────────────────────────────────────────────

    @Test
    public void getLandscapeLayoutKey_defaultFull() {
        assertEquals("full", KmProSubmodePrefs.getLandscapeLayoutKey(context));
    }

    @Test
    public void setLandscapeLayoutKey_split_roundtrip() {
        KmProSubmodePrefs.setLandscapeLayoutKey(context, "split");
        assertEquals("split", KmProSubmodePrefs.getLandscapeLayoutKey(context));
    }

    @Test
    public void isLandscapeSplit_defaultFalse() {
        assertFalse(KmProSubmodePrefs.isLandscapeSplit(context));
    }

    @Test
    public void isLandscapeSplit_trueAfterSetSplit() {
        KmProSubmodePrefs.setLandscapeLayoutKey(context, "split");
        assertTrue(KmProSubmodePrefs.isLandscapeSplit(context));
    }

    @Test
    public void isLandscapeSplit_falseAfterSetFull() {
        KmProSubmodePrefs.setLandscapeLayoutKey(context, "full");
        assertFalse(KmProSubmodePrefs.isLandscapeSplit(context));
    }
}
