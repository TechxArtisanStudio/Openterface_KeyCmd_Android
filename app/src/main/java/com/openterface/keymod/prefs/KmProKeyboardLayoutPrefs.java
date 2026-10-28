package com.openterface.keymod.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Shared preferences for KM Pro keyboard layout selection.
 * Supports 10 keyboard layouts: US, UK, IT, ES (LatAm), ES (Spain), DE, FR, BE, JP, DK.
 */
public final class KmProKeyboardLayoutPrefs {

    private static final String PREFS = "AppPrefs";
    private static final String KEY_LAYOUT = "km_pro_keyboard_layout";

    /** Available keyboard layout identifiers */
    public static final String LAYOUT_US = "us";
    public static final String LAYOUT_UK = "uk";
    public static final String LAYOUT_IT = "it";
    public static final String LAYOUT_ES_LATAM = "es_latam";
    public static final String LAYOUT_ES_SPAIN = "es_spain";
    public static final String LAYOUT_DE = "de";
    public static final String LAYOUT_FR = "fr";
    public static final String LAYOUT_BE = "be";
    public static final String LAYOUT_JP = "jp";
    public static final String LAYOUT_DK = "dk";

    private static final String DEFAULT_LAYOUT = LAYOUT_US;

    /** All valid layout identifiers (insertion-ordered) */
    public static final Set<String> VALID_LAYOUTS = Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            LAYOUT_US, LAYOUT_UK, LAYOUT_IT, LAYOUT_ES_LATAM, LAYOUT_ES_SPAIN,
            LAYOUT_DE, LAYOUT_FR, LAYOUT_BE, LAYOUT_JP, LAYOUT_DK
    )));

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
        if (!VALID_LAYOUTS.contains(layout)) {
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
            case LAYOUT_US:
                return "US (ANSI)";
            case LAYOUT_UK:
                return "UK (ISO)";
            case LAYOUT_IT:
                return "IT QWERTY";
            case LAYOUT_ES_LATAM:
                return "ES (Latin America)";
            case LAYOUT_ES_SPAIN:
                return "ES (Spain)";
            case LAYOUT_DE:
                return "DE QWERTZ";
            case LAYOUT_FR:
                return "FR AZERTY";
            case LAYOUT_BE:
                return "BE AZERTY";
            case LAYOUT_JP:
                return "JP JIS";
            case LAYOUT_DK:
                return "DK QWERTY";
            default:
                return "US (ANSI)";
        }
    }

    /**
     * Get all valid layout identifiers in display order.
     */
    @NonNull
    public static String[] getLayoutOrder() {
        return VALID_LAYOUTS.toArray(new String[0]);
    }
}