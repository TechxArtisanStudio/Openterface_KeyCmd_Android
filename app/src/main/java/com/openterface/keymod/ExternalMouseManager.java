package com.openterface.keymod;

import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Manager for external mouse input forwarding.
 *
 * <p>Intercepts mouse input from external mice (USB or Bluetooth) by differentiating the
 * pointer position — or from the driver's relative axes when present — and forwards it to
 * the target computer as CH9329 relative mouse reports.
 *
 * <p>All reports go through {@link MouseReportSender}: events are only accumulated here
 * on the caller's thread and the actual serial writes happen on that worker thread, so
 * pointing never blocks the UI thread and never queues up behind the serial link.
 *
 * <p>HID Mouse Report (CH9329 command 0x05, relative mode):
 * <pre>
 *   Byte 0: Buttons bitmask (bit0=left, bit1=right, bit2=middle)
 *   Byte 1: X movement (-128 to 127)
 *   Byte 2: Y movement (-128 to 127)
 *   Byte 3: Wheel delta (-128 to 127)
 * </pre>
 */
public class ExternalMouseManager {

    private static final String TAG = "ExternalMouseManager";

    // Mouse button bitmasks matching HID specification
    public static final int BUTTON_LEFT = 0x01;
    public static final int BUTTON_RIGHT = 0x02;
    public static final int BUTTON_MIDDLE = 0x04;

    /**
     * Above this many scaled pixels per frame the gain ramps up by up to
     * {@link #ACCEL_MAX_BOOST} for fast flicks, so crossing a large target screen does not
     * need several swipes. Below it the mapping is 1:1, which keeps precise pointing
     * predictable. Toggleable from settings (default on).
     */
    // Tuned for driver raw counts (typically 1–8 per report) rather than cursor pixels:
    // gentle boost only on fast flicks, so slow aiming stays 1:1.
    private static final float ACCEL_START_PX = 6f;
    private static final float ACCEL_FULL_PX = 30f;
    private static final float ACCEL_MAX_BOOST = 1f;

    /** Horizontal pan pixels per wheel notch; CH9329 relative reports have no AC Pan axis. */
    private static final float PAN_PX_PER_NOTCH = 24f;

    /**
     * Same-direction travel threshold (post-gain HID counts, i.e. after sensitivity and
     * acceleration) is read from {@link ExternalInputSettings#getEdgePushCounts()} so the user
     * can tune it. A 1920-px wide desktop needs roughly 1920 counts to cross at 1:1, so pushing
     * that much in one direction without a single reverse almost certainly means the cursor is
     * pinned against the far edge and the target OS is discarding the overflow. That is
     * invisible from here — the phone's own pointer keeps travelling because relative deltas
     * have no range — so this is the only signal we can compute for "the other side stopped
     * moving".
     */

    /** A flick must not trip the hint; require the push to have lasted a moment. */
    private static final long EDGE_PUSH_MIN_MS = 350L;

    /** One tick per push streak, and never two ticks closer than this. */
    private static final long EDGE_HINT_COOLDOWN_MS = 1200L;

    /** Silence longer than this ends the streak, so the next push starts from scratch. */
    private static final long EDGE_STREAK_IDLE_MS = 400L;

    /** Emits the "you are at the edge" cue. Implemented by the activity (vibration). */
    public interface EdgeFeedback {
        void onEdgeStuck(boolean horizontal);
    }

    @Nullable private EdgeFeedback edgeFeedback;

    /** Accumulated travel of the current unidirectional push, per axis (HID counts). */
    private float pushX;
    private float pushY;
    private long pushStartMs;
    private long lastPushAtMs;
    private long lastEdgeHintMs;

    /** False once a hint has fired; a direction reversal or a pause re-arms it. */
    private boolean edgeHintArmed = true;

    private final ExternalInputSettings settings;

    /** Off-thread, coalescing writer — the only place that touches the serial link. */
    private final MouseReportSender sender;

    @Nullable private ConnectionManager connectionManager;

    /** Current pressed buttons bitmask. */
    private int currentButtons = 0;

    /** Whether the manager is enabled. */
    private boolean enabled = true;

    /**
     * Previous pointer position for the absolute-coordinate fallback path, where Android
     * reports AXIS_X/AXIS_Y as absolute coordinates and deltas have to be derived from them.
     */
    private float lastX = 0;
    private float lastY = 0;
    private boolean hasLastPosition = false;

    /** Hoverable window size in px; 0 until the activity reports it. Diagnostics only. */
    private float boundsWidth = 0;
    private float boundsHeight = 0;

    /** Throttled diagnostics counter (every 20th motion event is logged). */
    private int dbgEventCount;

    /**
     * Diagnostics: consecutive motion frames that arrived without a relative axis. Such a frame
     * falls through to absolute-coordinate differencing, which has no travel once the system
     * cursor is pinned at the display edge — the "moves, then sticks" symptom. Counted only
     * while events keep flowing, so a resting hand does not look like a fault.
     */
    private int relZeroRun;
    private long lastMotionAtMs;

    /** Diagnostics: pointer position of the previous motion event, independent of the abs fallback. */
    private float prevEventX;
    private float prevEventY;

    /** Listener for mouse connection state changes. */
    public interface MouseConnectionListener {
        void onMouseConnected(String deviceName);
        void onMouseDisconnected();
    }

    @Nullable private MouseConnectionListener connectionListener;
    private boolean mouseWasConnected = false;

    public ExternalMouseManager(ExternalInputSettings settings) {
        this.settings = settings;
        this.enabled = settings.isMouseEnabled();
        this.sender = new MouseReportSender(null);
        this.sender.start();
    }

    /**
     * Set the connection manager for sending HID reports.
     */
    public void setConnectionManager(ConnectionManager manager) {
        this.connectionManager = manager;
        sender.setConnectionManager(manager);
    }

    /**
     * Set a listener for mouse connection state changes.
     */
    public void setMouseConnectionListener(@Nullable MouseConnectionListener listener) {
        this.connectionListener = listener;
    }

    /**
     * Enable or disable external mouse forwarding.
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        settings.setMouseEnabled(enabled);
        if (!enabled) {
            releaseAllButtons();
            sender.clearPending();
        }
    }

    /**
     * @return true if external mouse forwarding is enabled
     */
    public boolean isEnabled() {
        return enabled && settings.isMouseEnabled();
    }

    /**
     * Handle a mouse motion event forwarded from the activity's dispatch path.
     *
     * @param event MotionEvent with axis data
     * @return true if consumed
     */
    public boolean handleMotionEvent(@NonNull MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }

        if (connectionManager == null || !connectionManager.isConnected()) {
            return false;
        }

        if ((event.getSource() & InputDevice.SOURCE_MOUSE) == 0) {
            return false;
        }
        InputDevice device = event.getDevice();
        if (device != null && !device.isExternal()) {
            return false;
        }

        int action = event.getActionMasked();

        if (action == MotionEvent.ACTION_HOVER_EXIT) {
            hasLastPosition = false;
            return true;
        }

        if (action != MotionEvent.ACTION_HOVER_MOVE
                && action != MotionEvent.ACTION_MOVE) {
            return false;
        }

        dispatchMotion(event, "rel");
        // Consume even when the delta rounds away, otherwise the hidden system cursor
        // wanders through the app UI and triggers hover states / scroll containers.
        return true;
    }

    /**
     * Forward the movement carried by a motion event, whichever delivery path it came from.
     *
     * <p>AXIS_RELATIVE_X/Y carries the driver-level raw count. Measured on the test device:
     * with the system cursor pinned at x=1079 (the display wall) the relative axis keeps
     * reporting 1–4 counts per event, so it is NOT clamped by the cursor's range. Using it
     * therefore gives genuinely unbounded travel — no edge clutch, no re-sweeping.
     *
     * <p>Platforms that do not populate the relative axes fall back to differencing the
     * absolute position: bounded by the display, but better than no mouse at all.
     *
     * @param event motion event carrying a position and/or relative axes
     * @param path  label used by the diagnostics log
     */
    private void dispatchMotion(@NonNull MotionEvent event, String path) {
        float relX = event.getAxisValue(MotionEvent.AXIS_RELATIVE_X);
        float relY = event.getAxisValue(MotionEvent.AXIS_RELATIVE_Y);

        long now = SystemClock.uptimeMillis();
        long gap = now - lastMotionAtMs;
        lastMotionAtMs = now;

        // Diagnostics: an event arriving after a long silence answers the only question that
        // matters for "it sticks" — was the pointer pinned against a wall (so the driver had
        // nothing left to report), or did it sit mid-screen while the driver kept reporting.
        // Fires only on the gap, so a healthy stream costs nothing.
        if (gap >= 200L) {
            Log.i(TAG, "GAP ms=" + gap
                    + " from=(" + (int) prevEventX + "," + (int) prevEventY + ")"
                    + " to=(" + (int) event.getX() + "," + (int) event.getY() + ")"
                    + " rel=(" + relX + "," + relY + ")"
                    + " action=" + event.getActionMasked() + " path=" + path);
        }
        prevEventX = event.getX();
        prevEventY = event.getY();

        if (relX != 0f || relY != 0f) {
            // Relative axes available: ignore the absolute position entirely.
            relZeroRun = 0;
            hasLastPosition = false;
            dispatchDelta(relX, relY, path);
            return;
        }

        noteRelZero(event, gap);

        float curX = event.getX();
        float curY = event.getY();

        if (!hasLastPosition) {
            lastX = curX;
            lastY = curY;
            hasLastPosition = true;
            return;
        }

        float dx = curX - lastX;
        float dy = curY - lastY;
        lastX = curX;
        lastY = curY;

        dispatchDelta(dx, dy, "abs");
    }

    /**
     * Diagnostics only: record the frames that carry no relative axis.
     *
     * <p>These are the frames that have to fall back to absolute-coordinate differencing, and
     * that fallback is exactly where travel dies once the cursor reaches the display edge. Ten
     * consecutive such frames while events are still arriving (short gap) is the signature, so
     * log the cursor position and whether it was against a wall.
     */
    private void noteRelZero(@NonNull MotionEvent event, long gapMs) {
        if (gapMs >= 120L) {
            // Events stopped arriving: the user simply stopped moving. Not a fault.
            relZeroRun = 0;
            return;
        }
        if (++relZeroRun != 10) {
            return;
        }
        float x = event.getX();
        float y = event.getY();
        boolean atWall = (boundsWidth > 0 && (x <= 2f || x >= boundsWidth - 2f))
                || (boundsHeight > 0 && (y <= 2f || y >= boundsHeight - 2f));
        Log.d(TAG, "REL_ZERO run=" + relZeroRun
                + " x=" + Math.round(x) + " y=" + Math.round(y)
                + " gap=" + gapMs + "ms atWall=" + atWall
                + " btn=0x" + Integer.toHexString(currentButtons));
        relZeroRun = 0;
    }

    /**
     * Record the hoverable window size. Only used for diagnostics now that the relative axes
     * give unbounded travel — kept so logs can show the cursor range.
     */
    public void setBounds(float width, float height) {
        if (width > 0 && height > 0
                && (Math.abs(width - boundsWidth) > 1f || Math.abs(height - boundsHeight) > 1f)) {
            boundsWidth = width;
            boundsHeight = height;
            Log.i(TAG, "Mouse bounds " + (int) width + "x" + (int) height);
        }
    }

    /**
     * Handle mouse button events: button presses, releases and the motion that happens
     * while a button is held down.
     *
     * <p>Android reports a mouse without any button down as hover events, but as soon as a
     * button is pressed the pointer turns into a touch-style stream of
     * {@code ACTION_DOWN} / {@code ACTION_MOVE} / {@code ACTION_UP}. Forwarding only the
     * button state (as this method used to) left click-and-drag dead: the target received the
     * press and then no movement at all, so text selection and window dragging froze.
     *
     * @param event MotionEvent with button state
     * @return true if consumed
     */
    public boolean handleTouchEvent(@NonNull MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }

        if (connectionManager == null || !connectionManager.isConnected()) {
            return false;
        }

        if ((event.getSource() & InputDevice.SOURCE_MOUSE) == 0) {
            return false;
        }
        InputDevice device = event.getDevice();
        if (device != null && !device.isExternal()) {
            return false;
        }

        int action = event.getActionMasked();

        if (action == MotionEvent.ACTION_CANCEL) {
            applyButtons(0);
            hasLastPosition = false;
            return true;
        }

        // Button state first: the press report has to reach the target before the motion that
        // follows it, otherwise a drag starts without the button held.
        applyButtons(buttonMask(event));

        if (action == MotionEvent.ACTION_MOVE) {
            // Drag motion; see the class note above.
            dispatchMotion(event, "drag");
            return true;
        }

        if (action == MotionEvent.ACTION_DOWN) {
            // Anchor the next MOVE here so the drag does not begin with a position jump.
            lastX = event.getX();
            lastY = event.getY();
            hasLastPosition = true;
        } else if (action == MotionEvent.ACTION_UP) {
            // Release the anchor: a later hover must not be measured from this point.
            hasLastPosition = false;
        }
        return true;
    }

    /**
     * Handle a scroll event delivered as a separate {@code ACTION_SCROLL} motion event.
     *
     * @param event MotionEvent with scroll axis data
     * @return true if consumed
     */
    public boolean handleScrollEvent(@NonNull MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }

        if (connectionManager == null || !connectionManager.isConnected()) {
            return false;
        }

        if ((event.getSource() & InputDevice.SOURCE_MOUSE) == 0) {
            return false;
        }
        InputDevice device = event.getDevice();
        if (device != null && !device.isExternal()) {
            return false;
        }

        return handleScrollAxes(
                event.getAxisValue(MotionEvent.AXIS_VSCROLL),
                event.getAxisValue(MotionEvent.AXIS_HSCROLL));
    }

    /**
     * Queue relative motion (already sensitivity-scaled) with the current button state.
     */
    private void dispatchDelta(float dx, float dy, String path) {
        if (dx == 0f && dy == 0f) {
            return;
        }
        if ((++dbgEventCount % 20) == 0) {
            Log.d(TAG, "MOVE> path=" + path + " raw=(" + dx + "," + dy + ") btn=0x"
                    + Integer.toHexString(currentButtons));
        }
        float sensitivity = settings.getMouseSensitivity();
        float outX = gain(dx, sensitivity);
        float outY = gain(dy, sensitivity);
        noteEdgePush(outX, outY);
        sender.enqueueMove(outX, outY, currentButtons);
    }

    /**
     * Track same-direction travel and tick once when it grows past what the target screen can
     * absorb, i.e. when the forwarded cursor is almost certainly stuck on its boundary.
     *
     * <p>Deliberately conservative in both directions: it must not fire during an ordinary sweep
     * (hence the count threshold plus the minimum duration), and it must not buzz continuously
     * while the user keeps pushing (one tick per streak, cooldown in between, re-armed only by a
     * reversal or a pause). Values are the post-gain ones actually handed to the link, so raising
     * the sensitivity makes the hint arrive sooner, exactly as the cursor reaches the edge sooner.
     */
    private void noteEdgePush(float dx, float dy) {
        if (edgeFeedback == null || !settings.isEdgeHintEnabled()) {
            // Disabled (or no sink): reset the streak so re-enabling starts clean.
            pushX = 0f;
            pushY = 0f;
            edgeHintArmed = true;
            return;
        }
        long now = SystemClock.uptimeMillis();

        if (now - lastPushAtMs > EDGE_STREAK_IDLE_MS) {
            // Hand was still, or the mouse was quiet: a new push starts a new streak.
            pushX = 0f;
            pushY = 0f;
            pushStartMs = now;
            edgeHintArmed = true;
        }
        lastPushAtMs = now;

        boolean freshStreak = false;
        if (dx != 0f) {
            if (pushX != 0f && Math.signum(dx) != Math.signum(pushX)) {
                // Reversal: the previous direction is abandoned and the hint re-arms.
                pushX = dx;
                freshStreak = true;
                edgeHintArmed = true;
            } else {
                if (pushX == 0f) {
                    freshStreak = true;
                }
                pushX += dx;
            }
        }
        if (dy != 0f) {
            if (pushY != 0f && Math.signum(dy) != Math.signum(pushY)) {
                pushY = dy;
                freshStreak = true;
                edgeHintArmed = true;
            } else {
                if (pushY == 0f) {
                    freshStreak = true;
                }
                pushY += dy;
            }
        }
        if (freshStreak) {
            pushStartMs = now;
        }

        if (!edgeHintArmed) {
            return;
        }
        float ax = Math.abs(pushX);
        float ay = Math.abs(pushY);
        if (Math.max(ax, ay) < settings.getEdgePushCounts()) {
            return;
        }
        if (now - pushStartMs < EDGE_PUSH_MIN_MS || now - lastEdgeHintMs < EDGE_HINT_COOLDOWN_MS) {
            return;
        }
        edgeHintArmed = false;
        lastEdgeHintMs = now;
        edgeFeedback.onEdgeStuck(ax >= ay);
    }

    public void setEdgeFeedback(@Nullable EdgeFeedback feedback) {
        this.edgeFeedback = feedback;
    }

    /**
     * Wheel notches and horizontal pan.
     *
     * <p>{@code AXIS_VSCROLL} is already expressed in notches (±1 per detent), so it maps
     * to the HID wheel byte 1:1 — the previous {@code ×120} scaling saturated every notch
     * at ±127 and made the target scroll wildly.
     */
    private boolean handleScrollAxes(float vScroll, float hScroll) {
        if (vScroll == 0f && hScroll == 0f) {
            return false;
        }
        float speed = settings.getScrollSpeed();
        int notches = Math.round(vScroll * speed);
        int pan = Math.round(hScroll * speed * PAN_PX_PER_NOTCH);
        sender.enqueueWheel(notches, pan);
        return true;
    }

    /**
     * Proportional gain: 1:1 up to {@link #ACCEL_START_PX}, then a linear ramp that adds at
     * most {@link #ACCEL_MAX_BOOST} for fast flicks. When the acceleration switch is off the
     * mapping stays strictly linear ({@code delta * sensitivity}) for every frame.
     */
    private float gain(float delta, float sensitivity) {
        float scaled = delta * sensitivity;
        if (!settings.isMouseAccelerationEnabled()) {
            return scaled;
        }
        float abs = Math.abs(scaled);
        if (abs <= ACCEL_START_PX) {
            return scaled;
        }
        float t = Math.min((abs - ACCEL_START_PX) / (ACCEL_FULL_PX - ACCEL_START_PX), 1f);
        return scaled * (1f + ACCEL_MAX_BOOST * t);
    }

    /** Apply a new HID button bitmask, flushing a report immediately on change. */
    private void applyButtons(int mask) {
        if (mask == currentButtons) {
            return;
        }
        currentButtons = mask;
        Log.d(TAG, "Buttons -> 0x" + Integer.toHexString(mask));
        sender.enqueueMove(0f, 0f, mask);
    }

    /** Current HID button bitmask derived from the event, press/release action included. */
    private static int buttonMask(@NonNull MotionEvent event) {
        int state = event.getButtonState();
        int mask = 0;
        if ((state & MotionEvent.BUTTON_PRIMARY) != 0) {
            mask |= BUTTON_LEFT;
        }
        if ((state & MotionEvent.BUTTON_SECONDARY) != 0) {
            mask |= BUTTON_RIGHT;
        }
        if ((state & MotionEvent.BUTTON_TERTIARY) != 0) {
            mask |= BUTTON_MIDDLE;
        }

        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_BUTTON_PRESS
                || action == MotionEvent.ACTION_BUTTON_RELEASE) {
            int bit = bitForActionButton(event.getActionButton());
            if (action == MotionEvent.ACTION_BUTTON_PRESS) {
                mask |= bit;
            } else {
                mask &= ~bit;
            }
        }
        return mask;
    }

    private static int bitForActionButton(int actionButton) {
        switch (actionButton) {
            case MotionEvent.BUTTON_PRIMARY:
                return BUTTON_LEFT;
            case MotionEvent.BUTTON_SECONDARY:
                return BUTTON_RIGHT;
            case MotionEvent.BUTTON_TERTIARY:
                return BUTTON_MIDDLE;
            default:
                return 0;
        }
    }

    /**
     * Check if an external mouse is connected and notify listener on state change.
     *
     * @return true if an external mouse is connected
     */
    public boolean checkMouseConnection() {
        boolean hasMouse = false;
        String deviceName = null;

        int[] deviceIds = InputDevice.getDeviceIds();
        for (int id : deviceIds) {
            InputDevice device = InputDevice.getDevice(id);
            if (device != null) {
                int sources = device.getSources();
                boolean hasMouseSource = (sources & InputDevice.SOURCE_MOUSE) != 0;
                boolean isExternal = device.isExternal();

                // Use isExternal() to distinguish real external mice from
                // built-in touchscreen (which may also report SOURCE_MOUSE)
                if (hasMouseSource && isExternal) {
                    hasMouse = true;
                    deviceName = device.getName();
                    Log.i(TAG, "External mouse detected: " + deviceName + " (id=" + id + ")");
                    break;
                }
            }
        }

        if (hasMouse && !mouseWasConnected) {
            mouseWasConnected = true;
            if (connectionListener != null) {
                connectionListener.onMouseConnected(deviceName != null ? deviceName : "Unknown");
            }
        } else if (!hasMouse && mouseWasConnected) {
            mouseWasConnected = false;
            releaseAllButtons();
            if (connectionListener != null) {
                connectionListener.onMouseDisconnected();
            }
        }

        return hasMouse;
    }

    /**
     * @return true if an external mouse was detected on the last check
     */
    public boolean isMouseConnected() {
        return mouseWasConnected;
    }

    /**
     * Release all mouse buttons.
     */
    public void releaseAllButtons() {
        if (currentButtons != 0) {
            currentButtons = 0;
            sender.enqueueMove(0f, 0f, 0);
            Log.d(TAG, "All mouse buttons released");
        }
        // Reset position tracking for the fallback path
        hasLastPosition = false;
    }

    /**
     * Stop the sender thread. Call from {@code Activity.onDestroy()}.
     *
     * <p>The button-release frame is queued first and the sender is given a short grace period,
     * so a drag that was in progress does not leave the target's button stuck down.
     */
    public void shutdown() {
        releaseAllButtons();
        sender.drainAndStop(60L);
    }

    /**
     * @return the current button bitmask (for debugging)
     */
    public int getCurrentButtons() {
        return currentButtons;
    }
}
