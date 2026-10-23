package com.openterface.keymod.prefs;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * Shared preferences for KM Basic (KeyboardMouseFragment) submode tabs: keyboard, touchpad, numpad.
 * Persists the last selected submode so switching away and back restores the user's choice.
 */
public final class KmBasicSubmodePrefs {

    private static final String PREFS = "AppPrefs";
    private static final String KEY_SUBMODE = "km_basic_submode";

    private static final String DEFAULT_SUBMODE = "touchpad";

    private KmBasicSubmodePrefs() {}

    private static SharedPreferences prefs(@NonNull Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @NonNull
    public static String getSubmode(@NonNull Context ctx) {
        return prefs(ctx).getString(KEY_SUBMODE, DEFAULT_SUBMODE);
    }

    public static void setSubmode(@NonNull Context ctx, @NonNull String submode) {
        if (!"keyboard".equals(submode) && !"touchpad".equals(submode) && !"numpad".equals(submode)) {
            throw new IllegalArgumentException("Invalid submode: " + submode);
        }
        prefs(ctx).edit().putString(KEY_SUBMODE, submode).apply();
    }
}
