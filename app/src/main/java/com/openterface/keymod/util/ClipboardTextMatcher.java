package com.openterface.keymod.util;

import androidx.annotation.Nullable;

/**
 * Compares text committed by an IME against the current clipboard so the compose editor can
 * recognise clipboard pastes that do not go through the text context menu (for example an IME's
 * own clipboard-suggestion chip).
 */
public final class ClipboardTextMatcher {

    private ClipboardTextMatcher() {}

    /** Minimum length of a committed chunk that may be treated as an IME clipboard paste. */
    public static final int MIN_IME_PASTE_LENGTH = 2;

    /**
     * True when {@code incoming} is the same text as {@code clipboardText}, ignoring trailing
     * line breaks that some apps append when copying.
     */
    public static boolean matches(
            @Nullable CharSequence incoming, @Nullable CharSequence clipboardText) {
        if (incoming == null || clipboardText == null) {
            return false;
        }
        String a = stripTrailingLineBreaks(incoming.toString());
        if (a.isEmpty()) {
            return false;
        }
        String b = stripTrailingLineBreaks(clipboardText.toString());
        return a.equals(b);
    }

    private static String stripTrailingLineBreaks(String s) {
        int end = s.length();
        while (end > 0) {
            char c = s.charAt(end - 1);
            if (c == '\n' || c == '\r') {
                end--;
            } else {
                break;
            }
        }
        return end == s.length() ? s : s.substring(0, end);
    }
}
