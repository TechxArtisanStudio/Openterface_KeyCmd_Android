package com.openterface.keymod.basic;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Resolves the text shown in the press preview bubble for a single key cap.
 * <p>
 * Priority (highest first):
 * <ol>
 *   <li>AltGr label when the layer-3 modifier is latched/held — level 3 wins over Shift, matching
 *       Windows / xkb behaviour where a layout without a level-4 definition ignores Shift.</li>
 *   <li>Shift label when Shift is latched/held, for keys that print a distinct shifted character
 *       (e.g. Italian "è" prints "é", French "é" prints "2"). This branch only matters for the
 *       few letters whose Shift layer prints a different character; letters without a shift label
 *       fall through to the case toggle below.</li>
 *   <li>Case toggle for letters whose upper/lower mappings are both single characters, using the
 *       caller's upper-case decision so the bubble matches the HID send. This is what carries Shift
 *       for ordinary letters, which have no shift label of their own.</li>
 *   <li>Primary label.</li>
 * </ol>
 * Level 4 (Shift+AltGr) is not modelled: the data layer has only three character slots, so the
 * AltGr label is also shown when both modifiers are active.
 */
public final class KeyPreviewResolver {

    private KeyPreviewResolver() {
    }

    @NonNull
    public static String resolve(
            @NonNull String primaryLabel,
            @Nullable String shiftLabel,
            @Nullable String altGrLabel,
            boolean altGrActive,
            boolean shiftActive,
            boolean letterUpperCase) {
        if (altGrActive && hasText(altGrLabel)) {
            return altGrLabel;
        }
        if (shiftActive && hasText(shiftLabel)) {
            return shiftLabel;
        }
        if (primaryLabel.length() == 1 && Character.isLetter(primaryLabel.charAt(0))) {
            String upper = primaryLabel.toUpperCase(Locale.ROOT);
            String lower = primaryLabel.toLowerCase(Locale.ROOT);
            // Skip letters whose case mapping is not a single character (e.g. "ß" -> "SS").
            if (upper.length() == 1 && lower.length() == 1) {
                return letterUpperCase ? upper : lower;
            }
        }
        return primaryLabel;
    }

    private static boolean hasText(@Nullable String s) {
        return s != null && !s.isEmpty();
    }
}
