package com.openterface.keymod.widget;

import android.graphics.Rect;
import android.text.GetChars;
import android.text.method.TransformationMethod;
import android.view.View;

/**
 * Displays every character as a masking dot while preserving the length and the line breaks of the
 * source, so the compose editor keeps its cursor, selection, wrapping and IME behaviour.
 *
 * <p>The backing {@link android.text.Editable} is never modified: Send still types the real text.
 * Masking only hides the text on the phone screen.
 */
public final class MaskTransformationMethod implements TransformationMethod {

    public static final char MASK_CHAR = '\u2022';

    private static final MaskTransformationMethod INSTANCE = new MaskTransformationMethod();

    private MaskTransformationMethod() {}

    public static MaskTransformationMethod getInstance() {
        return INSTANCE;
    }

    @Override
    public CharSequence getTransformation(CharSequence source, View view) {
        return source == null ? null : new MaskedCharSequence(source);
    }

    @Override
    public void onFocusChanged(
            View view,
            CharSequence sourceText,
            boolean focused,
            int direction,
            Rect previouslyFocusedRect) {
        // Masking does not depend on focus.
    }

    private static final class MaskedCharSequence implements CharSequence, GetChars {

        private final CharSequence source;

        MaskedCharSequence(CharSequence source) {
            this.source = source;
        }

        @Override
        public int length() {
            return source.length();
        }

        @Override
        public char charAt(int index) {
            char c = source.charAt(index);
            if (c == '\n' || c == '\r' || c == '\u2029') {
                return c;
            }
            return MASK_CHAR;
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return new MaskedCharSequence(source.subSequence(start, end));
        }

        @Override
        public void getChars(int start, int end, char[] dest, int destoff) {
            for (int i = start; i < end; i++) {
                dest[destoff + i - start] = charAt(i);
            }
        }

        @Override
        public String toString() {
            char[] buf = new char[source.length()];
            getChars(0, buf.length, buf, 0);
            return new String(buf);
        }
    }
}
