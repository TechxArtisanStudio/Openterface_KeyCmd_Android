package com.openterface.keymod.prefs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.TargetOs;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

/**
 * Unit tests for {@link LayoutSettings}.
 *
 * <p>Covers the two things callers rely on: the pure resolution contract (layout string +
 * target-OS string in, table + enum out, with fallbacks that never throw) and the cache
 * being dropped whenever either preference is written by anyone in the process.
 */
@RunWith(RobolectricTestRunner.class)
public class LayoutSettingsTest {

    private Context context;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        prefs = context.getSharedPreferences(LayoutSettings.PREFS, Context.MODE_PRIVATE);
        prefs.edit().clear().commit();
        LayoutSettings.invalidate();
    }

    // ── Pure resolution ──────────────────────────────────────────────────

    @Test
    public void resolve_knownLayoutAndOs_mapsToTableAndEnum() {
        LayoutSettings.Resolved resolved = LayoutSettings.resolve("us", "macos");

        assertEquals(LayoutId.US, resolved.id);
        assertEquals(LayoutId.US, resolved.table.id());
        assertEquals(TargetOs.MACOS, resolved.targetOs);
        assertTrue(resolved.hasOwnTable());
    }

    @Test
    public void resolve_legacyAliasesMapToTheSameLayout() {
        assertEquals(LayoutId.DE, LayoutSettings.resolve("de-de", "windows").id);
        assertEquals(LayoutId.UK, LayoutSettings.resolve("en-GB", "linux").id);
        assertEquals(LayoutId.FR, LayoutSettings.resolve("fr_fr", "macos").id);
        assertEquals(LayoutId.US, LayoutSettings.resolve("de_de_CH", "macos").id);
    }

    @Test
    public void resolve_unknownOrBlank_fallsBackInsteadOfThrowing() {
        LayoutSettings.Resolved blank = LayoutSettings.resolve("", "beos");
        assertEquals(LayoutId.US, blank.id);
        assertEquals(TargetOs.MACOS, blank.targetOs);

        LayoutSettings.Resolved unknown = LayoutSettings.resolve("klingon", "solaris");
        assertEquals(LayoutId.US, unknown.id);
        assertEquals(TargetOs.MACOS, unknown.targetOs);
    }

    @Test
    public void resolve_osAliases() {
        assertEquals(TargetOs.WINDOWS, LayoutSettings.resolve("us", "win32").targetOs);
        assertEquals(TargetOs.LINUX, LayoutSettings.resolve("us", "Unix").targetOs);
    }

    // ── Preference-backed path ───────────────────────────────────────────

    @Test
    public void resolve_emptyPrefs_defaultsToUsOnMacos() {
        LayoutSettings.Resolved resolved = LayoutSettings.resolve(context);

        assertEquals(LayoutId.US, resolved.id);
        assertEquals(TargetOs.MACOS, resolved.targetOs);
    }

    @Test
    public void resolve_isCachedUntilAPreferenceChanges() {
        LayoutSettings.Resolved first = LayoutSettings.resolve(context);
        assertSame(first, LayoutSettings.resolve(context));

        LayoutSettings.setLayout(context, LayoutId.DE);
        LayoutSettings.Resolved afterLayout = LayoutSettings.resolve(context);
        assertNotSame(first, afterLayout);
        assertEquals(LayoutId.DE, afterLayout.id);

        LayoutSettings.setTargetOs(context, TargetOs.WINDOWS);
        LayoutSettings.Resolved afterOs = LayoutSettings.resolve(context);
        assertNotSame(afterLayout, afterOs);
        assertEquals(LayoutId.DE, afterOs.id);
        assertEquals(TargetOs.WINDOWS, afterOs.targetOs);
    }

    @Test
    public void resolve_seesWritesFromOtherCallers() {
        assertEquals(LayoutId.US, LayoutSettings.resolve(context).id);

        // A writer that does not go through LayoutSettings, e.g. the settings screen.
        prefs.edit().putString(LayoutSettings.KEY_LAYOUT, LayoutId.JP.prefId()).commit();

        assertEquals(LayoutId.JP, LayoutSettings.resolve(context).id);
        assertEquals(LayoutId.JP, LayoutSettings.layout(context));
    }

    @Test
    public void setTargetOs_string_isNormalisedOnWrite() {
        LayoutSettings.setTargetOs(context, "  Windows  ");

        assertEquals(TargetOs.WINDOWS.prefId(), LayoutSettings.targetOsPref(context));
        assertEquals(TargetOs.WINDOWS, LayoutSettings.targetOs(context));
    }

    @Test
    public void lastProbeTime_defaultsToZeroAndRoundTrips() {
        assertEquals(0L, LayoutSettings.lastProbeTime(context));

        LayoutSettings.setLastProbeTime(context, 1_700_000_000_000L);
        assertEquals(1_700_000_000_000L, LayoutSettings.lastProbeTime(context));
    }
}
