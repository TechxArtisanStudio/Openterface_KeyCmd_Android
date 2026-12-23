package com.openterface.keymod.input;

import androidx.annotation.NonNull;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Process-wide mutual exclusion between automated text injection and manual key input.
 *
 * <p>Text injection sends press/release reports as an ordered stream. A manual key or macro
 * report arriving in the middle of that stream is queued on the same HID connection and
 * interleaves with the stream, corrupting the typed text and possibly leaving a modifier
 * asserted. While at least one injection session is open, manual keyboard reports are ignored.
 * Mouse reports are not touched, and the injection thread itself stays allowed so its own
 * reports pass through the gate.
 *
 * <p>Manual input is dropped rather than queued: the keyboard lives on the UI thread, so
 * waiting for the injection to finish would freeze the keyboard, and replaying stale key
 * presses after the send would type into the host unexpectedly.
 */
public final class InputInjectionGate {

    private static final AtomicInteger ACTIVE_SESSIONS = new AtomicInteger(0);
    private static final ThreadLocal<Integer> THREAD_DEPTH = new ThreadLocal<>();

    private InputInjectionGate() {
    }

    /**
     * Opens an injection session on the calling thread. Close it in a {@code finally} block (or
     * try-with-resources) when the injection finishes, is cancelled or fails.
     */
    @NonNull
    public static Session begin() {
        ACTIVE_SESSIONS.incrementAndGet();
        Integer depth = THREAD_DEPTH.get();
        THREAD_DEPTH.set(depth == null ? 1 : depth + 1);
        return new Session();
    }

    /** True while any text injection is running anywhere in the process. */
    public static boolean isActive() {
        return ACTIVE_SESSIONS.get() > 0;
    }

    /** True when the current thread is inside an injection session. */
    public static boolean isInjectionThread() {
        Integer depth = THREAD_DEPTH.get();
        return depth != null && depth > 0;
    }

    /**
     * True for a manual-input caller that must drop its keyboard report right now: an
     * injection session is active and this is not the injection thread.
     */
    public static boolean blocksManualInput() {
        return isActive() && !isInjectionThread();
    }

    /** One open session; closing twice is harmless. */
    public static final class Session implements AutoCloseable {
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private Session() {
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            Integer depth = THREAD_DEPTH.get();
            if (depth == null || depth <= 1) {
                THREAD_DEPTH.remove();
            } else {
                THREAD_DEPTH.set(depth - 1);
            }
            ACTIVE_SESSIONS.decrementAndGet();
        }
    }
}
