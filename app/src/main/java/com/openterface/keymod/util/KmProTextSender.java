package com.openterface.keymod.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.keymap.LayoutTable;
import com.openterface.keymod.keymap.LayoutTableRegistry;
import com.openterface.keymod.keymap.TargetOs;
import com.openterface.keymod.keymap.UnicodePolicy;
import com.openterface.keymod.keymap.sender.HidKeySink;
import com.openterface.keymod.keymap.sender.ReportPlayer;
import com.openterface.keymod.keymap.sender.TextSender;
import com.openterface.keymod.prefs.LayoutSettings;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * KM Pro's Context-aware entry to {@link TextSender}: resolves the layout and target OS from
 * {@link LayoutSettings} so no call site re-reads a preference or picks a table itself.
 *
 * <p>Only KM Pro paths use this. KM Basic keeps {@link HidTextKeystrokeSender}, because its
 * layout is {@code BasicKeyboardLayout} rather than a {@link LayoutTable} and mixing the two
 * would make one product line's change regress the other.
 */
public final class KmProTextSender {

    private KmProTextSender() {
    }

    /**
     * Resolves the current layout, then translates and plays {@code text}.
     *
     * @param policy   whether a character the layout cannot type may go through the host's
     *                 Unicode sequence; see {@link UnicodePolicy}
     * @param cancel   polled between steps; cancelling releases the keys first
     * @param progress optional unit-level progress callback
     */
    @NonNull
    public static TextSender.Result send(@NonNull String text,
                                         @NonNull ConnectionManager cm,
                                         @NonNull Context ctx,
                                         @NonNull UnicodePolicy policy,
                                         @Nullable AtomicBoolean cancel,
                                         @Nullable ReportPlayer.ProgressListener progress)
            throws InterruptedException {
        LayoutSettings.Resolved resolved = LayoutSettings.resolve(ctx);
        return TextSender.send(text, new HidKeySink(cm, cancel), resolved.table, resolved.targetOs,
                policy, cancel, progress);
    }

    /**
     * {@link #send} with an explicit layout and OS, for callers whose host OS comes from their
     * own setting (the Agent keeps its own target-OS override).
     */
    @NonNull
    public static TextSender.Result send(@NonNull String text,
                                         @NonNull ConnectionManager cm,
                                         @NonNull LayoutTable table,
                                         @NonNull TargetOs targetOs,
                                         @NonNull UnicodePolicy policy,
                                         @Nullable AtomicBoolean cancel,
                                         @Nullable ReportPlayer.ProgressListener progress)
            throws InterruptedException {
        return TextSender.send(text, new HidKeySink(cm, cancel), table, targetOs, policy, cancel, progress);
    }

    /**
     * Layout from {@code ctx}, host OS from a caller-owned preference value. Used by the Agent,
     * which has its own {@code agent_target_os} but must still type through the current layout.
     * Without a Context the US table is used, which is the same fallback
     * {@link LayoutSettings} applies to a blank preference.
     */
    @NonNull
    public static TextSender.Result send(@NonNull String text,
                                         @NonNull ConnectionManager cm,
                                         @Nullable Context ctx,
                                         @NonNull String targetOsPref,
                                         @NonNull UnicodePolicy policy,
                                         @Nullable AtomicBoolean cancel,
                                         @Nullable ReportPlayer.ProgressListener progress)
            throws InterruptedException {
        LayoutTable table = ctx != null
                ? LayoutSettings.resolve(ctx).table
                : LayoutTableRegistry.table(null);
        return TextSender.send(text, new HidKeySink(cm, cancel), table, TargetOs.fromPref(targetOsPref),
                policy, cancel, progress);
    }
}
