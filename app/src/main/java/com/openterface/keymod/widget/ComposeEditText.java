package com.openterface.keymod.widget;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.util.AttributeSet;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.TextAttribute;
import android.widget.EditText;

import androidx.annotation.Nullable;

import com.openterface.keymod.util.ClipboardTextMatcher;

import java.lang.ref.WeakReference;

/**
 * Compose editor that reports text inserted from the clipboard, so the host can mask it by default.
 *
 * <p>Two insertion paths are covered:
 * <ul>
 *     <li>The text context menu / action mode "Paste" (and Ctrl+V via
 *     {@link #onTextContextMenuItem(int)}).</li>
 *     <li>An IME's own clipboard suggestion, which commits text directly through the input
 *     connection. A multi-character commit with no active composing text that equals the current
 *     clipboard content is treated as a clipboard paste.</li>
 * </ul>
 */
public class ComposeEditText extends EditText {

    public interface OnClipboardPasteListener {
        /** Called after clipboard text has been inserted into the editor. */
        void onClipboardPaste();
    }

    @Nullable private OnClipboardPasteListener clipboardPasteListener;
    /** {@code android.R.id.pasteAsPlainText}, resolved at runtime; 0 when unavailable. */
    private final int pasteAsPlainTextId;

    public ComposeEditText(Context context) {
        this(context, null);
    }

    public ComposeEditText(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, android.R.attr.editTextStyle);
    }

    public ComposeEditText(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        pasteAsPlainTextId = getResources().getIdentifier("pasteAsPlainText", "id", "android");
    }

    public void setOnClipboardPasteListener(@Nullable OnClipboardPasteListener listener) {
        clipboardPasteListener = listener;
    }

    private void notifyClipboardPaste() {
        if (clipboardPasteListener != null) {
            clipboardPasteListener.onClipboardPaste();
        }
    }

    @Override
    public boolean onTextContextMenuItem(int id) {
        boolean isPaste =
                id == android.R.id.paste
                        || (pasteAsPlainTextId != 0 && id == pasteAsPlainTextId);
        boolean handled = super.onTextContextMenuItem(id);
        if (isPaste && handled) {
            notifyClipboardPaste();
        }
        return handled;
    }

    @Nullable
    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        InputConnection target = super.onCreateInputConnection(outAttrs);
        if (target == null) {
            return null;
        }
        return new PasteDetectingInputConnection(target, this);
    }

    void onImeCommittedText(@Nullable CharSequence committed, boolean hadComposingText) {
        // A single character is ordinary key input and a commit that finishes a composing word is
        // IME text prediction / swipe typing; neither is a clipboard paste.
        if (committed == null
                || hadComposingText
                || committed.length() < ClipboardTextMatcher.MIN_IME_PASTE_LENGTH) {
            return;
        }
        if (!ClipboardTextMatcher.matches(committed, readClipboardText())) {
            return;
        }
        notifyClipboardPaste();
    }

    @Nullable
    private CharSequence readClipboardText() {
        Context context = getContext();
        if (context == null) {
            return null;
        }
        ClipboardManager clipboard =
                (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null || !clipboard.hasPrimaryClip()) {
            return null;
        }
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            return null;
        }
        return clip.getItemAt(0).coerceToText(context);
    }

    private static final class PasteDetectingInputConnection extends InputConnectionWrapper {

        private final WeakReference<ComposeEditText> editorRef;
        private boolean composing;

        PasteDetectingInputConnection(InputConnection target, ComposeEditText editor) {
            super(target, false);
            editorRef = new WeakReference<>(editor);
        }

        @Override
        public boolean setComposingText(CharSequence text, int newCursorPosition) {
            composing = text != null && text.length() > 0;
            return super.setComposingText(text, newCursorPosition);
        }

        @Override
        public boolean finishComposingText() {
            composing = false;
            return super.finishComposingText();
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            boolean hadComposingText = composing;
            composing = false;
            boolean handled = super.commitText(text, newCursorPosition);
            if (handled) {
                reportCommit(text, hadComposingText);
            }
            return handled;
        }

        @Override
        public boolean commitText(
                CharSequence text, int newCursorPosition, TextAttribute textAttribute) {
            boolean hadComposingText = composing;
            composing = false;
            boolean handled = super.commitText(text, newCursorPosition, textAttribute);
            if (handled) {
                reportCommit(text, hadComposingText);
            }
            return handled;
        }

        private void reportCommit(CharSequence text, boolean hadComposingText) {
            ComposeEditText editor = editorRef.get();
            if (editor != null) {
                editor.onImeCommittedText(text, hadComposingText);
            }
        }
    }
}
