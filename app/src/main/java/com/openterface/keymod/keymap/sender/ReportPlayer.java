package com.openterface.keymod.keymap.sender;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.keymap.KeyPlan;
import com.openterface.keymod.keymap.KeyStroke;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Executes a {@link KeyPlan}: press, hold, release, wait.
 *
 * <p>This is the only place that knows about timing. Everything above it is data, so the
 * tempo can be shortened to zero in tests and the same assertions still hold.
 *
 * <p>Two rules make the progress reporting trustworthy:
 * <ul>
 *   <li>progress advances only on an action whose {@code endsUnit} flag is set, so a dead-key
 *       pair still reports one step and {@code completed} can never exceed {@code total};</li>
 *   <li>cancellation releases the keys before returning, so a cancelled send never leaves a
 *       modifier stuck on the host.</li>
 * </ul>
 */
public final class ReportPlayer {

    /** How long a key stays pressed. */
    public static final int DEFAULT_HOLD_MS = 30;
    /** Pause between two strokes. */
    public static final int DEFAULT_GAP_MS = 20;
    /** Pause after an all-keys-released report. */
    public static final int DEFAULT_RELEASE_SETTLE_MS = 20;

    /** Receives progress on the playing thread, once per completed unit. */
    @FunctionalInterface
    public interface ProgressListener {
        /**
         * @param completed units finished so far, in {@code 1..total}
         * @param total     {@link KeyPlan#units()}
         */
        void onProgress(int completed, int total);
    }

    public enum Outcome {
        COMPLETED,
        CANCELLED,
        /** The sink detected a stalled link and stopped accepting reports. */
        STALLED,
    }

    /** Press/release timings; {@link #IMMEDIATE} is for tests. */
    public static final class Tempo {
        public static final Tempo DEFAULT =
                new Tempo(DEFAULT_HOLD_MS, DEFAULT_GAP_MS, DEFAULT_RELEASE_SETTLE_MS);
        public static final Tempo IMMEDIATE = new Tempo(0, 0, 0);

        public final int holdMs;
        public final int gapMs;
        public final int releaseSettleMs;

        public Tempo(int holdMs, int gapMs, int releaseSettleMs) {
            this.holdMs = Math.max(0, holdMs);
            this.gapMs = Math.max(0, gapMs);
            this.releaseSettleMs = Math.max(0, releaseSettleMs);
        }
    }

    private final KeySink sink;
    private final Tempo tempo;

    public ReportPlayer(@NonNull KeySink sink) {
        this(sink, Tempo.DEFAULT);
    }

    public ReportPlayer(@NonNull KeySink sink, @NonNull Tempo tempo) {
        this.sink = sink;
        this.tempo = tempo;
    }

    @NonNull
    public KeySink sink() {
        return sink;
    }

    /**
     * Plays the whole plan.
     *
     * @param cancel   polled between steps; when it turns true the keys are released and
     *                 {@link Outcome#CANCELLED} is returned
     * @param progress optional unit-level progress callback
     */
    @NonNull
    public Outcome play(@NonNull KeyPlan plan,
                        @Nullable AtomicBoolean cancel,
                        @Nullable ProgressListener progress) throws InterruptedException {
        final List<KeyPlan.Action> actions = plan.actions();
        final int total = plan.units();
        int completed = 0;

        for (KeyPlan.Action action : actions) {
            if (isCancelled(cancel)) {
                sink.releaseKeys();
                sleep(tempo.releaseSettleMs);
                return Outcome.CANCELLED;
            }

            switch (action.kind) {
                case DELAY:
                    sleep(action.delayMs);
                    break;
                case RELEASE_ALL:
                    sink.releaseKeys();
                    sleep(tempo.releaseSettleMs);
                    break;
                case STROKE:
                default:
                    playStroke(action);
                    break;
            }

            if (sink.isStalled()) {
                // The sink already dropped/queued whatever it could not deliver. Do not keep
                // playing more strokes or advance progress as if they were sent.
                return Outcome.STALLED;
            }

            if (action.endsUnit) {
                completed++;
                if (progress != null && total > 0) {
                    progress.onProgress(Math.min(completed, total), total);
                }
            }
        }
        return Outcome.COMPLETED;
    }

    private void playStroke(@NonNull KeyPlan.Action action) throws InterruptedException {
        KeyStroke stroke = action.stroke;
        if (stroke == null) {
            return;
        }
        sink.sendKey(stroke.modifiers, stroke.hid);
        sleep(tempo.holdMs);
        if (action.keepModifiers) {
            // Release the key but keep the modifier asserted: hosts that watch for a held
            // modifier (macOS Option-hex, Windows Alt codes) need this.
            sink.sendKey(stroke.modifiers, 0);
        } else {
            sink.releaseKeys();
        }
        sleep(tempo.gapMs);
    }

    private static boolean isCancelled(@Nullable AtomicBoolean cancel) {
        return cancel != null && cancel.get();
    }

    private static void sleep(int millis) throws InterruptedException {
        if (millis > 0) {
            Thread.sleep(millis);
        }
    }
}
