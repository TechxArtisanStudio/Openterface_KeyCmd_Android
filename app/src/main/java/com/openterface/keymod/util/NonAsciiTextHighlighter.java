package com.openterface.keymod.util;

import android.text.Editable;
import android.text.style.BackgroundColorSpan;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Set;

/**
 * Applies removable highlight spans over non-ASCII code points (or a caller-supplied set of
 * skipped code points) in an {@link Editable}.
 */
public final class NonAsciiTextHighlighter {

    private NonAsciiTextHighlighter() {}

    private static final class NonAsciiHighlightSpan extends BackgroundColorSpan {
        NonAsciiHighlightSpan(@ColorInt int color) {
            super(color);
        }
    }

    /** Highlights every code point above ASCII, the legacy behaviour. */
    public static int apply(@NonNull Editable editable, @ColorInt int highlightColor) {
        return apply(editable, highlightColor, null);
    }

    /**
     * Highlights code points the layout-aware check says will be skipped.
     *
     * @param codePoints when non-null only these code points are highlighted; when null every
     *                   code point above ASCII is highlighted
     */
    public static int apply(@NonNull Editable editable,
                            @ColorInt int highlightColor,
                            @Nullable Set<Integer> codePoints) {
        clear(editable);
        int highlighted = 0;
        for (int i = 0; i < editable.length(); ) {
            int cp = Character.codePointAt(editable, i);
            int next = i + Character.charCount(cp);
            if (codePoints != null ? codePoints.contains(cp) : cp > 127) {
                editable.setSpan(
                        new NonAsciiHighlightSpan(highlightColor),
                        i,
                        next,
                        Editable.SPAN_EXCLUSIVE_EXCLUSIVE);
                highlighted++;
            }
            i = next;
        }
        return highlighted;
    }

    public static void clear(@NonNull Editable editable) {
        NonAsciiHighlightSpan[] spans =
                editable.getSpans(0, editable.length(), NonAsciiHighlightSpan.class);
        for (NonAsciiHighlightSpan span : spans) {
            editable.removeSpan(span);
        }
    }
}
