package com.openterface.keymod;

import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Single background thread that turns a stream of relative mouse deltas into paced
 * CH9329 mouse reports.
 *
 * <p>Why this exists: mouse input arrives as Android {@code MotionEvent}s on the UI
 * thread, at 125–1000 Hz, while every CH9329 frame needs serial time and the old code
 * also slept 10 ms per packet on the caller's thread. Doing that inline meant the UI
 * thread could never keep up, input queued up and the target cursor lagged further
 * behind the longer you moved.
 *
 * <p>This sender is the off-thread endpoint: callers only append to a small accumulator
 * (cheap, non-blocking, safe from the UI thread), and the worker thread merges whatever
 * accumulated into one report every {@value #FRAME_INTERVAL_MS} ms. Coalescing loses
 * nothing — the deltas add up — and button / wheel changes cut the wait short so clicks
 * still feel instant.
 *
 * <p>Large accumulated motions (a fast flick) are split across several frames of at most
 * ±127 instead of being clamped, so the target cursor travels the full distance.
 */
public final class MouseReportSender {

    private static final String TAG = "MouseReportSender";

    /**
     * Minimum spacing between frames on USB: 8 ms ≈ 125 Hz. A CH9329 frame is 11 bytes, which
     * is ~1 ms on the wire at 115200 baud, so this keeps a wide safety margin without making
     * the cursor feel stepped.
     */
    private static final long FRAME_INTERVAL_USB_MS = 8L;

    /**
     * Minimum spacing between frames on BLE: 15 ms ≈ 66 Hz.
     *
     * <p>This used to be 30 ms because every report was an acknowledged GATT write and pacing
     * at USB rates drowned the link. Now that the BLE side gates writes on a single frame being
     * in flight ({@code HID_MOTION_MAX_INFLIGHT}), the link paces itself and this value is only
     * an upper bound: too low costs nothing, too high adds avoidable latency. 15 ms matches a
     * high-priority connection interval, so a fast mouse cannot outrun the radio but a slow one
     * is never made slower than necessary.
     */
    private static final long FRAME_INTERVAL_BLE_MS = 15L;

    /** HID relative axis range for one report. */
    private static final int HID_MIN = -127;
    private static final int HID_MAX = 127;

    private final Object lock = new Object();

    @Nullable private volatile ConnectionManager connectionManager;

    /** Accumulated, not yet sent motion (float keeps the sub-pixel remainder). */
    private float pendingX;
    private float pendingY;
    private int pendingWheel;

    /** Current HID button bitmask (left=1, right=2, middle=4). */
    private int buttons;
    private boolean buttonsDirty;

    /** Set when a button / wheel change should not wait out the frame interval. */
    private boolean flushRequested;

    private boolean running;
    private long lastFrameAt;
    @Nullable private Thread worker;

    /**
     * Diagnostics: consecutive frames that ended with a full HID report' worth of motion still
     * queued. Any value above ~2 means the link drains slower than the hand produces motion, so
     * the target pointer falls behind and only catches up once the user stops — which reads as
     * "the mouse froze". Purely observational; nothing is throttled or dropped because of it.
     */
    private int backlogFrames;
    private long lastBacklogLogAt;

    public MouseReportSender(@Nullable ConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    public void setConnectionManager(@Nullable ConnectionManager manager) {
        this.connectionManager = manager;
    }

    /** Start the worker thread (idempotent). */
    public void start() {
        synchronized (lock) {
            if (running) {
                return;
            }
            running = true;
            lastFrameAt = 0L;
            worker = new Thread(this::loop, "mouse-report-sender");
            worker.setDaemon(true);
            worker.start();
        }
    }

    /**
     * Stop the worker after letting the queued frame go out.
     *
     * <p>Used on shutdown: a pending button release must reach the target, otherwise a drag that
     * was in progress when the activity closed leaves the target's button held down. Bounded,
     * because a dead link would otherwise block for the whole timeout.
     */
    public void drainAndStop(long timeoutMs) {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        while (SystemClock.uptimeMillis() < deadline) {
            boolean busy;
            synchronized (lock) {
                if (!running) {
                    return;
                }
                busy = Math.abs(pendingX) >= 1f || Math.abs(pendingY) >= 1f
                        || pendingWheel != 0 || buttonsDirty;
            }
            if (!busy) {
                // Nothing left to send: give the last frame one interval to leave the link.
                sleepQuietly(FRAME_INTERVAL_USB_MS);
                break;
            }
            sleepQuietly(5L);
        }
        stop();
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Stop the worker thread and drop pending motion. Safe to call repeatedly. */
    public void stop() {
        Thread toJoin;
        synchronized (lock) {
            if (!running) {
                return;
            }
            running = false;
            toJoin = worker;
            worker = null;
            pendingX = 0f;
            pendingY = 0f;
            pendingWheel = 0;
            lock.notifyAll();
        }
        if (toJoin != null) {
            toJoin.interrupt();
        }
    }

    /**
     * Queue relative motion plus the current button state. The caller's thread never blocks.
     *
     * @param dx relative X in raw HID units (fractional values are carried over)
     * @param dy relative Y in raw HID units
     * @param buttons current HID button bitmask
     */
    public void enqueueMove(float dx, float dy, int buttons) {
        synchronized (lock) {
            if (!running) {
                return;
            }
            pendingX += dx;
            pendingY += dy;
            if (buttons != this.buttons) {
                this.buttons = buttons;
                buttonsDirty = true;
                flushRequested = true;
            }
            lock.notifyAll();
        }
    }

    /**
     * Queue wheel notches and horizontal pan.
     *
     * @param wheel vertical notches (positive = up / away from the user)
     * @param pan horizontal pan in pixels, sent as relative X on the following frame
     */
    public void enqueueWheel(int wheel, int pan) {
        synchronized (lock) {
            if (!running) {
                return;
            }
            pendingWheel += wheel;
            pendingX += pan;
            flushRequested = true;
            lock.notifyAll();
        }
    }

    /** Drop queued motion (e.g. on disconnect) without sending it. */
    public void clearPending() {
        synchronized (lock) {
            pendingX = 0f;
            pendingY = 0f;
            pendingWheel = 0;
            buttonsDirty = false;
        }
    }

    private void loop() {
        while (true) {
            int[] frame = awaitFrame();
            if (frame == null) {
                return;
            }
            int dx = frame[0];
            int dy = frame[1];
            int wheel = frame[2];
            int snapshotButtons = frame[3];
            boolean dirty = frame[4] != 0;

            if (dx == 0 && dy == 0 && wheel == 0 && !dirty) {
                continue;
            }
            emit(dx, dy, snapshotButtons, wheel);
            noteBacklog(dx, dy);
        }
    }

    /**
     * Log when motion keeps piling up across frames. Five consecutive backlogged frames plus a
     * one-second log throttle keeps a stuck moment to a handful of lines instead of a flood.
     *
     * <p>Judging by the residual accumulator: if a frame still leaves a full ±127 report
     * unsent, the producer is faster than the link and the cursor is doomed to lag.
     */
    private void noteBacklog(int dx, int dy) {
        float leftX;
        float leftY;
        synchronized (lock) {
            leftX = pendingX;
            leftY = pendingY;
        }

        boolean backlogged = Math.abs(leftX) >= HID_MAX || Math.abs(leftY) >= HID_MAX;
        if (!backlogged) {
            backlogFrames = 0;
            return;
        }
        if (++backlogFrames < 5) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastBacklogLogAt < 1000L) {
            return;
        }
        lastBacklogLogAt = now;

        ConnectionManager manager = connectionManager;
        String link = manager == null ? "none"
                : (isBleLink(manager) ? "ble" : "usb");
        Log.d(TAG, "BACKLOG frames=" + backlogFrames
                + " sent=(" + dx + "," + dy + ")"
                + " pending=(" + (int) leftX + "," + (int) leftY + ")"
                + " interval=" + frameIntervalMs() + "ms link=" + link);
    }

    /**
     * Block until a frame is due, then take and reset the accumulator.
     *
     * @return {dx, dy, wheel, buttons, dirty} or null when the sender was stopped
     */
    @Nullable
    private int[] awaitFrame() {
        synchronized (lock) {
            while (running) {
                // Sub-pixel leftovers alone are not work: they keep accumulating until a whole
                // HID unit is available, otherwise the loop would spin forever on 0.4 px.
                boolean hasWork = Math.abs(pendingX) >= 1f || Math.abs(pendingY) >= 1f
                        || pendingWheel != 0 || buttonsDirty;
                if (!hasWork) {
                    flushRequested = false;
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return null;
                    }
                    continue;
                }

                long now = SystemClock.uptimeMillis();
                long waitMs = frameIntervalMs() - (now - lastFrameAt);
                if (waitMs > 0 && !flushRequested) {
                    // Keep accumulating while waiting; the loop re-checks afterwards, so
                    // events arriving in this window are merged into the same frame.
                    try {
                        lock.wait(waitMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return null;
                    }
                    continue;
                }

                int dx = (int) pendingX;
                pendingX -= dx;
                int dy = (int) pendingY;
                pendingY -= dy;
                int wheel = pendingWheel;
                pendingWheel = 0;
                int snapshotButtons = buttons;
                boolean dirty = buttonsDirty;
                buttonsDirty = false;
                flushRequested = false;
                lastFrameAt = now;
                return new int[]{dx, dy, wheel, snapshotButtons, dirty ? 1 : 0};
            }
            return null;
        }
    }

    /**
     * Split one coalesced frame into HID-sized reports so a fast flick keeps its full
     * travel distance instead of being clamped at ±127.
     *
     * <p>Over BLE only one report is written per frame; the remainder goes back into the
     * accumulator and rides along with the next frame. Each BLE report costs a GATT round
     * trip, so bursting several of them back to back just adds lag.
     */
    private void emit(int dx, int dy, int buttons, int wheel) {
        ConnectionManager manager = connectionManager;
        if (manager == null) {
            return;
        }

        int x = dx;
        int y = dy;
        int w = wheel;

        if (x == 0 && y == 0 && w == 0) {
            // Button-only frame (press or release).
            manager.sendMouseReport(0, 0, buttons, 0);
            return;
        }

        boolean ble = isBleLink(manager);

        while (x != 0 || y != 0 || w != 0) {
            int frameX = clamp(x);
            int frameY = clamp(y);
            int frameWheel = clamp(w);
            manager.sendMouseReport(frameX, frameY, buttons, frameWheel);
            x -= frameX;
            y -= frameY;
            w -= frameWheel;

            if (x != 0 || y != 0 || w != 0) {
                if (ble) {
                    stashRemainder(x, y, w);
                    return;
                }
                try {
                    // Back-to-back frames of one motion burst; the CH9329 needs a moment
                    // between reports, otherwise it merges them into a single step.
                    Thread.sleep(1L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /** Put unsent motion back so the next frame picks it up instead of losing it. */
    private void stashRemainder(int x, int y, int wheel) {
        synchronized (lock) {
            if (!running) {
                return;
            }
            pendingX += x;
            pendingY += y;
            pendingWheel += wheel;
        }
    }

    /** Frame pacing depends on the link: BLE round trips are far slower than USB. */
    private long frameIntervalMs() {
        ConnectionManager manager = connectionManager;
        return manager != null && isBleLink(manager) ? FRAME_INTERVAL_BLE_MS : FRAME_INTERVAL_USB_MS;
    }

    private static boolean isBleLink(@NonNull ConnectionManager manager) {
        return manager.getCurrentConnectionType() == ConnectionManager.ConnectionType.BLUETOOTH;
    }

    private static int clamp(int value) {
        return Math.max(HID_MIN, Math.min(HID_MAX, value));
    }

    /** For diagnostics: number of queued raw units, 0 when idle. */
    @NonNull
    @Override
    public String toString() {
        synchronized (lock) {
            return "MouseReportSender{pendingX=" + pendingX + ", pendingY=" + pendingY
                    + ", pendingWheel=" + pendingWheel + ", buttons=0x"
                    + Integer.toHexString(buttons) + ", running=" + running + "}";
        }
    }
}
