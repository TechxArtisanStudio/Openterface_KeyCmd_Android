package com.openterface.keymod.keymap;

import androidx.annotation.Nullable;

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
    /** Comma-separated long-press candidates, same token format as {@code custom:keyAlternates}. */
    @Nullable public final String alternates;
    /** Small corner glyph shown on the key cap. */
    @Nullable public final String cornerHint;

    public LayoutCell(int hid, char base, char shift, char altGr, char altGrShift,
                      @Nullable String alternates, @Nullable String cornerHint) {
        this.hid = hid;
        this.base = base;
        this.shift = shift;
        this.altGr = altGr;
        this.altGrShift = altGrShift;
        this.alternates = alternates;
        this.cornerHint = cornerHint;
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
                return KeyStroke.MOD_SHIFT;
            case LEVEL_ALTGR:
                return KeyStroke.MOD_ALTGR;
            case LEVEL_ALTGR_SHIFT:
                return KeyStroke.MOD_SHIFT | KeyStroke.MOD_ALTGR;
            case LEVEL_BASE:
            default:
                return 0;
        }
    }
}
