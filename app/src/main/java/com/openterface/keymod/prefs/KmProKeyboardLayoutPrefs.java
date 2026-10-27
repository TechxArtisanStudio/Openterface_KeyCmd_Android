package com.openterface.keymod.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * Shared preferences for KM Pro keyboard layout selection.
 * Supports multiple keyboard layouts: US, UK, etc.
 */
public final class KmProKeyboardLayoutPrefs {

    private static final String PREFS = "AppPrefs";
    private static final String KEY_LAYOUT = "km_pro_keyboard_layout";

    /** Available keyboard layout identifiers */
    public static final String LAYOUT_US = "us";
    public static final String LAYOUT_UK = "uk";

    private static final String DEFAULT_LAYOUT = LAYOUT_US;

    private KmProKeyboardLayoutPrefs() {}

    private static SharedPreferences prefs(@NonNull Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Get the current keyboard layout identifier.
     * @return layout ID (e.g., "us", "uk")
     */
    @NonNull
    public static String getLayout(@NonNull Context ctx) {
        return prefs(ctx).getString(KEY_LAYOUT, DEFAULT_LAYOUT);
    }

    /**
     * Set the keyboard layout.
     * @param layout layout ID (must be a valid layout constant)
     */
    public static void setLayout(@NonNull Context ctx, @NonNull String layout) {
        if (!LAYOUT_US.equals(layout) && !LAYOUT_UK.equals(layout)) {
            throw new IllegalArgumentException("Invalid keyboard layout: " + layout);
        }
        prefs(ctx).edit().putString(KEY_LAYOUT, layout).apply();
    }

    /**
     * Check if the current layout is UK.
     */
    public static boolean isUkLayout(@NonNull Context ctx) {
        return LAYOUT_UK.equals(getLayout(ctx));
    }

    /**
     * Get the display name for a layout.
     */
    @NonNull
    public static String getLayoutDisplayName(@NonNull String layout) {
        switch (layout) {
            case LAYOUT_UK:
                return "UK (ISO)";
            case LAYOUT_US:
            default:
                return "US (ANSI)";
        }
    }
}
