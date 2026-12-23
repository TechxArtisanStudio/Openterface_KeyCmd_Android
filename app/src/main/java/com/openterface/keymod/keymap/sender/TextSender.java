package com.openterface.keymod.keymap.sender;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.keymap.KeyPlan;
import com.openterface.keymod.keymap.KeyReportTranslator;
import com.openterface.keymod.keymap.LayoutTable;
import com.openterface.keymod.keymap.TargetOs;
import com.openterface.keymod.input.InputInjectionGate;
import com.openterface.keymod.keymap.UnicodePolicy;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The KM Pro text door: text plus a layout becomes reports on a {@link KeySink}.
 *
 * <p>Composition of {@link KeyReportTranslator} (text to plan) and {@link ReportPlayer}
 * (plan to reports) with nothing else added. Call sites hand in the layout in use, so the
 * same text produces different reports for US, DE and JP instead of every caller assuming
 * US keys.
 *
 * <p>KM Basic keeps using {@code HidTextKeystrokeSender} unchanged: its layout is a
 * different model, so sharing one sender would mean one product line deciding for the other.
 */
public final class TextSender {

    /** Why {@link #send} stopped. */
    public enum Outcome {
        COMPLETED,
        CANCELLED,
        /** No report was sent because the sink had no connection when the send started. */
        NOT_CONNECTED,
        /** The link stopped responding mid-send; remaining characters were not typed. */
        LINK_STALLED,
    }

    /** What happened, plus the plan so callers can report skipped characters. */
    public static final class Result {
        @NonNull public final Outcome outcome;
        @NonNull public final KeyPlan plan;

        Result(@NonNull Outcome outcome, @NonNull KeyPlan plan) {
            this.outcome = outcome;
            this.plan = plan;
        }

        public int units() {
            return plan.units();
        }

        /** Characters the layout and the host could not produce, in input order. */
        @NonNull
        public List<KeyPlan.Skipped> skipped() {
            return plan.skipped();
        }
    }

    private TextSender() {
    }

    /** The plan for {@code text}; useful for previews and unit counting without sending. */
    @NonNull
    public static KeyPlan plan(@NonNull String text,
                               @NonNull LayoutTable table,
                               @NonNull TargetOs os,
                               @NonNull UnicodePolicy policy) {
        return KeyReportTranslator.translate(text, table, os, policy);
    }

    /** Number of progress units {@link #send} would report for {@code text}. */
    public static int countUnits(@NonNull String text,
                                 @NonNull LayoutTable table,
                                 @NonNull TargetOs os,
                                 @NonNull UnicodePolicy policy) {
        return plan(text, table, os, policy).units();
    }

    /**
     * Translates and plays {@code text}.
     *
     * @param sink     where the reports go; a disconnected sink yields
     *                 {@link Outcome#NOT_CONNECTED} without sending anything
     * @param cancel   polled between steps; cancelling releases the keys first
     * @param progress optional unit-level progress callback
     */
    @NonNull
    public static Result send(@NonNull String text,
                              @NonNull KeySink sink,
                              @NonNull LayoutTable table,
                              @NonNull TargetOs os,
                              @NonNull UnicodePolicy policy,
                              @Nullable AtomicBoolean cancel,
                              @Nullable ReportPlayer.ProgressListener progress)
            throws InterruptedException {
        KeyPlan plan = plan(text, table, os, policy);
        if (!sink.isConnected()) {
            return new Result(Outcome.NOT_CONNECTED, plan);
        }
        if (plan.actions().isEmpty()) {
            return new Result(Outcome.COMPLETED, plan);
        }
        // Keep manual keys from interleaving with the ordered press/release stream.
        try (InputInjectionGate.Session ignored = InputInjectionGate.begin()) {
            ReportPlayer.Outcome played = new ReportPlayer(sink).play(plan, cancel, progress);
            Outcome outcome;
            if (played == ReportPlayer.Outcome.CANCELLED) {
                outcome = Outcome.CANCELLED;
            } else if (played == ReportPlayer.Outcome.STALLED) {
                outcome = Outcome.LINK_STALLED;
            } else {
                outcome = Outcome.COMPLETED;
            }
            return new Result(outcome, plan);
        }
    }
}
