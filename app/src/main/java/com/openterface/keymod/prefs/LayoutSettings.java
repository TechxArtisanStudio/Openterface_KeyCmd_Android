package com.openterface.keymod.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;
import com.openterface.keymod.keymap.LayoutTableRegistry;
import com.openterface.keymod.keymap.TargetOs;

/**
 * The one place that turns the two layout preferences into the data the input pipeline needs.
 *
 * <p>Why this class exists instead of a static helper inside {@code keymap}:
 * <ul>
 *   <li>the {@code keymap} package stays Android-free - it holds no {@code Context}, no
 *       {@code SharedPreferences} and no {@code android.util.Log}, so every table, the
 *       translator and the player remain testable on a plain JVM;</li>
 *   <li>reading a preference and turning it into a table is exactly one decision, so it is
 *       made in exactly one place.</li>
 * </ul>
 *
 * <p>Writers: the settings picker (layout) and the target-OS selector. The host probe only
 * <em>suggests</em> a layout; it becomes persisted data once the user confirms it, so
 * {@link #setLastProbeTime} records when that happened and nothing else.
 *
 * <p>The cache is dropped by a preference listener rather than by comparing strings on every
 * lookup, so a change written anywhere in the process is visible on the next call.
 */
public final class LayoutSettings {

    /** Preference file that also stores {@code target_os}. */
    public static final String PREFS = "AppPrefs";

    /** Persisted {@link LayoutId#prefId()}; unknown values fall back to US. */
    public static final String KEY_LAYOUT = "km_pro_keyboard_layout";

    /** Persisted {@link TargetOs#prefId()}; unknown values fall back to macOS. */
    public static final String KEY_TARGET_OS = "target_os";

    /** Epoch millis of the last confirmed host probe. Suggestion only, never an input. */
    public static final String KEY_LAST_PROBE = "km_pro_layout_last_probe";

    private static SharedPreferences listenedPrefs;
    private static SharedPreferences.OnSharedPreferenceChangeListener listener;
    private static Resolved cached;

    private LayoutSettings() {
    }

    /** Everything downstream needs, and nothing else. Immutable. */
    public static final class Resolved {
        @NonNull public final LayoutId id;
        @NonNull public final LayoutTable table;
        @NonNull public final TargetOs targetOs;
        @NonNull private final String layoutPref;
        @NonNull private final String osPref;

        Resolved(@NonNull String layoutPref, @NonNull String osPref,
                 @NonNull LayoutId id, @NonNull LayoutTable table, @NonNull TargetOs targetOs) {
            this.layoutPref = layoutPref;
            this.osPref = osPref;
            this.id = id;
            this.table = table;
            this.targetOs = targetOs;
        }

        /** True when this layout has real data instead of the US fallback table. */
        public boolean hasOwnTable() {
            return LayoutTableRegistry.isImplemented(id);
        }

        private boolean matches(@Nullable String layout, @Nullable String os) {
            return layoutPref.equals(layout) && osPref.equals(os);
        }
    }

    private static SharedPreferences prefs(@NonNull Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Layout + table + target OS, rebuilt only when either preference changed. */
    @NonNull
    public static Resolved resolve(@NonNull Context ctx) {
        SharedPreferences prefs = prefs(ctx);
        listen(prefs);
        String layoutPref = prefs.getString(KEY_LAYOUT, LayoutId.US.prefId());
        String osPref = prefs.getString(KEY_TARGET_OS, TargetOs.MACOS.prefId());
        if (layoutPref == null) {
            layoutPref = LayoutId.US.prefId();
        }
        if (osPref == null) {
            osPref = TargetOs.MACOS.prefId();
        }
        Resolved hit = cached;
        if (hit != null && hit.matches(layoutPref, osPref)) {
            return hit;
        }
        Resolved fresh = resolve(layoutPref, osPref);
        cached = fresh;
        return fresh;
    }

    /**
     * Pure overload for tests and for callers that already hold both values. Never throws:
     * an unknown layout degrades to US, an unknown OS to macOS.
     */
    @NonNull
    public static Resolved resolve(@NonNull String layoutPref, @NonNull String osPref) {
        LayoutId id = LayoutId.fromPref(layoutPref);
        return new Resolved(layoutPref, osPref, id, LayoutTableRegistry.table(id),
                TargetOs.fromPref(osPref));
    }

    /** Raw persisted value, before fallback. */
    @NonNull
    public static String layoutPref(@NonNull Context ctx) {
        String value = prefs(ctx).getString(KEY_LAYOUT, LayoutId.US.prefId());
        return value != null ? value : LayoutId.US.prefId();
    }

    /** The selected layout, with the US fallback already applied. */
    @NonNull
    public static LayoutId layout(@NonNull Context ctx) {
        return LayoutId.fromPref(layoutPref(ctx));
    }

    /** Persists the picker selection; blank input is rejected by {@link LayoutId#fromPref}. */
    public static void setLayout(@NonNull Context ctx, @NonNull LayoutId id) {
        prefs(ctx).edit().putString(KEY_LAYOUT, id.prefId()).apply();
    }

    /** Raw persisted target OS, before fallback. String form for label/frame branches. */
    @NonNull
    public static String targetOsPref(@NonNull Context ctx) {
        String value = prefs(ctx).getString(KEY_TARGET_OS, TargetOs.MACOS.prefId());
        return value != null ? value : TargetOs.MACOS.prefId();
    }

    /** The selected target OS, with the macOS fallback already applied. */
    @NonNull
    public static TargetOs targetOs(@NonNull Context ctx) {
        return TargetOs.fromPref(targetOsPref(ctx));
    }

    public static void setTargetOs(@NonNull Context ctx, @NonNull TargetOs os) {
        prefs(ctx).edit().putString(KEY_TARGET_OS, os.prefId()).apply();
    }

    /** Writes whatever the caller has; unknown values fall back to macOS when read back. */
    public static void setTargetOs(@NonNull Context ctx, @NonNull String osPref) {
        prefs(ctx).edit().putString(KEY_TARGET_OS, osPref.trim().toLowerCase(java.util.Locale.ROOT)).apply();
    }

    /** Epoch millis of the last confirmed probe, or {@code 0}. */
    public static long lastProbeTime(@NonNull Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_PROBE, 0L);
    }

    public static void setLastProbeTime(@NonNull Context ctx, long epochMillis) {
        prefs(ctx).edit().putLong(KEY_LAST_PROBE, epochMillis).apply();
    }

    /** Drops the cached resolution; harmless when the listener already did it. */
    public static synchronized void invalidate() {
        cached = null;
    }

    private static synchronized void listen(@NonNull SharedPreferences prefs) {
        if (listener == null) {
            listener = (changedPrefs, key) -> {
                if (KEY_LAYOUT.equals(key) || KEY_TARGET_OS.equals(key)) {
                    invalidate();
                }
            };
        }
        if (prefs == listenedPrefs) {
            return;
        }
        if (listenedPrefs != null) {
            listenedPrefs.unregisterOnSharedPreferenceChangeListener(listener);
        }
        prefs.registerOnSharedPreferenceChangeListener(listener);
        listenedPrefs = prefs;
    }
}
