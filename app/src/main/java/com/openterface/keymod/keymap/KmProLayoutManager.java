package com.openterface.keymod.keymap;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;

import com.openterface.keymod.prefs.KmProKeyboardLayoutPrefs;

/**
 * The single entry point that turns the two user preferences into the data the rest of the
 * pipeline needs.
 *
 * <p>Inputs (both written by the user through the settings UI, never probed):
 * <ul>
 *   <li>{@code AppPrefs/km_pro_keyboard_layout} - one of the ten {@link LayoutId} values;</li>
 *   <li>{@code AppPrefs/target_os} - {@code macos}, {@code windows} or {@code linux}.</li>
 * </ul>
 *
 * <p>Output: an immutable {@link Resolved} that is cached and rebuilt whenever either
 * preference string changes, so a settings change is picked up by the next lookup without an
 * explicit invalidation call.
 */
public final class KmProLayoutManager {

    private static final String TAG = "KmProLayoutManager";
    private static final String PREFS = "AppPrefs";
    private static final String KEY_TARGET_OS = "target_os";
    private static final String DEFAULT_TARGET_OS = TargetOs.MACOS.prefId();

    private static String cachedLayoutPref;
    private static String cachedOsPref;
    private static Resolved cached;

    private KmProLayoutManager() {
    }

    /** Immutable resolution result: everything downstream needs, and nothing else. */
    public static final class Resolved {
        @NonNull public final LayoutId id;
        @NonNull public final LayoutTable table;
        @NonNull public final TargetOs targetOs;

        Resolved(@NonNull LayoutId id, @NonNull LayoutTable table, @NonNull TargetOs targetOs) {
            this.id = id;
            this.table = table;
            this.targetOs = targetOs;
        }

        /** True when this layout has real data instead of the US fallback table. */
        public boolean hasOwnTable() {
            return LayoutTableRegistry.isImplemented(id);
        }
    }

    /** Raw persisted layout value, before fallback. */
    @NonNull
    public static String readLayoutPref(@NonNull Context ctx) {
        return KmProKeyboardLayoutPrefs.getLayout(ctx);
    }

    /** Raw persisted target OS value, before fallback. */
    @NonNull
    public static String readTargetOsPref(@NonNull Context ctx) {
        SharedPreferences prefs =
                ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String value = prefs.getString(KEY_TARGET_OS, DEFAULT_TARGET_OS);
        return value != null ? value : DEFAULT_TARGET_OS;
    }

    /** Resolves layout + target OS, reusing the previous result while neither pref changed. */
    @NonNull
    public static synchronized Resolved resolve(@NonNull Context ctx) {
        String layoutPref = readLayoutPref(ctx);
        String osPref = readTargetOsPref(ctx);
        if (cached != null && layoutPref.equals(cachedLayoutPref) && osPref.equals(cachedOsPref)) {
            return cached;
        }
        Resolved resolved = resolve(layoutPref, osPref);
        cachedLayoutPref = layoutPref;
        cachedOsPref = osPref;
        cached = resolved;
        return resolved;
    }

    /**
     * Pure overload used by unit tests and by callers that already hold both strings.
     * Never returns {@code null} and never throws: an unknown layout degrades to US, an
     * unknown OS to macOS.
     */
    @NonNull
    public static Resolved resolve(String layoutPref, String osPref) {
        LayoutId id = LayoutId.fromPref(layoutPref);
        LayoutTable table = LayoutTableRegistry.table(id);
        if (!table.id().equals(id)) {
            Log.w(TAG, "layout '" + layoutPref + "' has no table yet, using " + table.id().prefId());
        }
        TargetOs os = TargetOs.fromPref(osPref);
        return new Resolved(id, table, os);
    }

    /** Drops the cached resolution; call after writing either preference directly. */
    public static synchronized void invalidate() {
        cachedLayoutPref = null;
        cachedOsPref = null;
        cached = null;
    }
}
