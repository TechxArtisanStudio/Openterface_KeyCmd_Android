package com.openterface.keymod.prefs;

import android.content.Context;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutId;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * KM Pro keyboard layout selection, expressed in terms of {@link LayoutId}.
 *
 * <p>This class deliberately does not repeat the layout identifiers: {@link LayoutId#prefId()}
 * and {@link LayoutId#displayNameResId()} are the single source of truth, so a layout added to
 * the enum shows up in the picker without touching this file. The persisted key and its fallback
 * live in {@link LayoutSettings}, which is also what the input pipeline reads.
 *
 * <p>Localized names are resolved here rather than on {@link LayoutId}, so the {@code keymap}
 * package keeps zero Android dependencies.
 */
public final class KmProKeyboardLayoutPrefs {

    private KmProKeyboardLayoutPrefs() {
    }

    /**
     * Get the current keyboard layout identifier.
     * @return layout ID (e.g. {@code "us"}, {@code "de"})
     */
    @NonNull
    public static String getLayout(@NonNull Context ctx) {
        return LayoutSettings.layoutPref(ctx);
    }

    /**
     * Set the keyboard layout.
     * @param layout layout ID (must be one of {@link LayoutId#prefId()})
     */
    public static void setLayout(@NonNull Context ctx, @NonNull String layout) {
        String wanted = layout.trim();
        for (LayoutId id : LayoutId.ordered()) {
            if (id.prefId().equals(wanted)) {
                LayoutSettings.setLayout(ctx, id);
                return;
            }
        }
        throw new IllegalArgumentException("Invalid keyboard layout: " + layout);
    }

    /**
     * Check if the current layout is UK.
     */
    public static boolean isUkLayout(@NonNull Context ctx) {
        return LayoutId.fromPref(getLayout(ctx)) == LayoutId.UK;
    }

    /**
     * Get the localized display name for a layout.
     */
    @NonNull
    public static String getLayoutDisplayName(@NonNull Context ctx, @NonNull String layout) {
        return ctx.getString(LayoutId.fromPref(layout).displayNameResId());
    }

    /**
     * Get all valid layout identifiers in display order.
     */
    @NonNull
    public static String[] getLayoutOrder() {
        LayoutId[] ids = LayoutId.ordered();
        List<String> out = new ArrayList<>(ids.length);
        for (LayoutId id : ids) {
            out.add(id.prefId());
        }
        return out.toArray(new String[0]);
    }

    /**
     * Kept for callers that used to iterate the old constant set.
     */
    @NonNull
    public static List<String> validLayouts() {
        return Arrays.asList(getLayoutOrder());
    }
}
