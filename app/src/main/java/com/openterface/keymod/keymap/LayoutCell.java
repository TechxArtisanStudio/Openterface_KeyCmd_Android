package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.keyboard.Modifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// KM Basic and KM Pro both build their keys through this one enum, so a modifier is defined
// once for both product lines; CH9329MSKBMap is only the raw CH9329 frame table.

/**
 * One physical key position inside a {@link LayoutTable}.
 *
 * <p>Levels follow the standard four-level model of modern PC layouts:
 * <ol>
 *   <li>0 = base (no modifier)</li>
 *   <li>1 = Shift</li>
 *   <li>2 = AltGr (right Alt / Option)</li>
 *   <li>3 = Shift + AltGr</li>
 * </ol>
 *
 * <p>A level of {@code 0} means "this key produces nothing on that level".
 */
public final class LayoutCell {

    public static final int LEVEL_BASE = 0;
    public static final int LEVEL_SHIFT = 1;
    public static final int LEVEL_ALTGR = 2;
    public static final int LEVEL_ALTGR_SHIFT = 3;

    public final int hid;
    public final char base;
    public final char shift;
    public final char altGr;
    public final char altGrShift;
    /**
     * Long-press candidates in popup order. A list rather than a comma-separated string because
     * the comma itself is a legitimate candidate on German layouts.
     */
    @NonNull public final List<String> alternates;
    /** Small corner glyph shown on the key cap. */
    @Nullable public final String cornerHint;

    public LayoutCell(int hid, char base, char shift, char altGr, char altGrShift,
                      @Nullable List<String> alternates, @Nullable String cornerHint) {
        this.hid = hid;
        this.base = base;
        this.shift = shift;
        this.altGr = altGr;
        this.altGrShift = altGrShift;
        this.alternates = alternates == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(alternates));
        this.cornerHint = cornerHint;
    }

    /**
     * Splits the compact {@code "1,!,@"} form used by table declarations. Empty segments are
     * dropped: the popup fills slots in order, so a compact list reads the same.
     */
    @NonNull
    public static List<String> parseAlternates(@Nullable String alternates) {
        if (alternates == null || alternates.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<>();
        int start = 0;
        for (int i = 0; i <= alternates.length(); i++) {
            if (i == alternates.length() || alternates.charAt(i) == ',') {
                String token = alternates.substring(start, i).trim();
                if (!token.isEmpty()) {
                    out.add(token);
                }
                start = i + 1;
            }
        }
        return Collections.unmodifiableList(out);
    }

    public char charAt(int level) {
        switch (level) {
            case LEVEL_BASE:
                return base;
            case LEVEL_SHIFT:
                return shift;
            case LEVEL_ALTGR:
                return altGr;
            case LEVEL_ALTGR_SHIFT:
                return altGrShift;
            default:
                return 0;
        }
    }

    /** True when this key produces something beyond the base/Shift pair. */
    public boolean hasAltGrLayer() {
        return altGr != 0 || altGrShift != 0;
    }

    /** Modifier byte that must be held while pressing this key on {@code level}. */
    public static int modifiersForLevel(int level) {
        switch (level) {
            case LEVEL_SHIFT:
                return Modifier.LEFT_SHIFT.mask;
            case LEVEL_ALTGR:
                return Modifier.RIGHT_ALT.mask;
            case LEVEL_ALTGR_SHIFT:
                return Modifier.LEFT_SHIFT.mask | Modifier.RIGHT_ALT.mask;
            case LEVEL_BASE:
            default:
                return 0;
        }
    }
}
