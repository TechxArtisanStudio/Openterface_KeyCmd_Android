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

    /**
     * Floor for an adaptive hold. Even when the radio write finishes faster than this, the
     * host's USB HID poll (typically 8-10 ms) still needs to observe the key down before the
     * release report arrives, or the keystroke is lost.
     */
    static final int ADAPTIVE_MIN_HOLD_MS = 12;
    /** Floor for the pause between strokes; the radio paces the reports on top of this. */
    static final int ADAPTIVE_MIN_GAP_MS = 4;
    /** Floor for the settle after an all-keys-released report. */
    static final int ADAPTIVE_MIN_RELEASE_SETTLE_MS = 8;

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

    /**
     * Press/release timings; {@link #IMMEDIATE} is for tests.
     *
     * <p>An adaptive tempo keeps its values as upper bounds and shortens them against the
     * link's measured write time: a fast BLE connection (short connection interval, or USB)
     * does not need the full 30/20 ms pauses, while a slow one still gets the defaults because
     * the acknowledged writes already pace the reports. The floors above keep the host able to
     * see each press before its release.
     */
    public static final class Tempo {
        public static final Tempo DEFAULT =
                new Tempo(DEFAULT_HOLD_MS, DEFAULT_GAP_MS, DEFAULT_RELEASE_SETTLE_MS, true);
        public static final Tempo IMMEDIATE = new Tempo(0, 0, 0);

        public final int holdMs;
        public final int gapMs;
        public final int releaseSettleMs;
        /** True when the player may shorten the pauses to match the link's measured RTT. */
        public final boolean adaptive;

        public Tempo(int holdMs, int gapMs, int releaseSettleMs) {
            this(holdMs, gapMs, releaseSettleMs, false);
        }

        public Tempo(int holdMs, int gapMs, int releaseSettleMs, boolean adaptive) {
            this.holdMs = Math.max(0, holdMs);
            this.gapMs = Math.max(0, gapMs);
            this.releaseSettleMs = Math.max(0, releaseSettleMs);
            this.adaptive = adaptive;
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
     * Tempo for the next step. With adaptive timing and a measured link RTT, pauses shrink
     * toward the floors as the link gets faster; without a measurement (USB, SSH, tests) the
     * base tempo is used unchanged.
     */
    @NonNull
    private Tempo tempoForLink() {
        if (!tempo.adaptive) {
            return tempo;
        }
        return tuneForLink(tempo, sink.linkRttMs());
    }

    /** Pure, package-visible core of the adaptive rule so tests can assert it without sleeping. */
    @NonNull
    static Tempo tuneForLink(@NonNull Tempo base, int rttMs) {
        if (!base.adaptive || rttMs <= 0) {
            return base;
        }
        int hold = clamp((rttMs * 3) / 4, ADAPTIVE_MIN_HOLD_MS, base.holdMs);
        int gap = clamp(rttMs / 4, ADAPTIVE_MIN_GAP_MS, base.gapMs);
        int settle = clamp(rttMs / 2, ADAPTIVE_MIN_RELEASE_SETTLE_MS, base.releaseSettleMs);
        return new Tempo(hold, gap, settle, true);
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) {
            // Base tempo is already below the safety floor; never exceed the caller's maximum.
            return max;
        }
        return Math.max(min, Math.min(max, value));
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
            Tempo stepTempo = tempoForLink();
            if (isCancelled(cancel)) {
                sink.releaseKeys();
                sleep(stepTempo.releaseSettleMs);
                return Outcome.CANCELLED;
            }

            switch (action.kind) {
                case DELAY:
                    sleep(action.delayMs);
                    break;
                case RELEASE_ALL:
                    sink.releaseKeys();
                    sleep(stepTempo.releaseSettleMs);
                    break;
                case STROKE:
                default:
                    playStroke(action, stepTempo);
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

    private void playStroke(@NonNull KeyPlan.Action action, @NonNull Tempo stepTempo)
            throws InterruptedException {
        KeyStroke stroke = action.stroke;
        if (stroke == null) {
            return;
        }
        sink.sendKey(stroke.modifiers, stroke.hid);
        sleep(stepTempo.holdMs);
        if (action.keepModifiers) {
            // Release the key but keep the modifier asserted: hosts that watch for a held
            // modifier (macOS Option-hex, Windows Alt codes) need this.
            sink.sendKey(stroke.modifiers, 0);
        } else {
            sink.releaseKeys();
        }
        sleep(stepTempo.gapMs);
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
