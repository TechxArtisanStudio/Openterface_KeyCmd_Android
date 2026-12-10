package com.openterface.keymod;

import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Manager for external mouse input forwarding.
 *
 * <p>Intercepts Android {@link MotionEvent}s from external mice (USB or Bluetooth)
 * and forwards them as HID mouse reports to the target computer via the KeyCmd device.
 *
 * <p>HID Mouse Report:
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

    private final ExternalInputSettings settings;
    private ConnectionManager connectionManager;

    /** Current pressed buttons bitmask. */
    private int currentButtons = 0;

    /** Whether the manager is enabled. */
    private boolean enabled = true;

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
    }

    /**
     * Set the connection manager for sending HID reports.
     */
    public void setConnectionManager(ConnectionManager manager) {
        this.connectionManager = manager;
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
        }
    }

    /**
     * @return true if external mouse forwarding is enabled
     */
    public boolean isEnabled() {
        return enabled && settings.isMouseEnabled();
    }

    /**
     * Handle a mouse motion event (movement).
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

        // Check if this is from a mouse device
        int source = event.getSource();
        if ((source & InputDevice.SOURCE_MOUSE) == 0) {
            return false;
        }

        // Get mouse movement from AXIS_X and AXIS_Y
        // These are relative deltas for mouse devices
        float xDelta = event.getAxisValue(MotionEvent.AXIS_X);
        float yDelta = event.getAxisValue(MotionEvent.AXIS_Y);

        // Apply sensitivity
        float sensitivity = settings.getMouseSensitivity();
        int scaledX = clampToHid((int)(xDelta * sensitivity));
        int scaledY = clampToHid((int)(yDelta * sensitivity));

        // Skip if no movement and no buttons
        if (scaledX == 0 && scaledY == 0 && currentButtons == 0) {
            return false;
        }

        Log.v(TAG, "Mouse move: dx=" + scaledX + " dy=" + scaledY
                + " buttons=0x" + Integer.toHexString(currentButtons));

        connectionManager.sendMouseMovement(scaledX, scaledY, currentButtons);
        return true;
    }

    /**
     * Handle a mouse button event from a touch event.
     * Mouse clicks arrive as MotionEvent with BUTTON_PRIMARY, BUTTON_SECONDARY, etc.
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

        int source = event.getSource();
        if ((source & InputDevice.SOURCE_MOUSE) == 0) {
            return false;
        }

        int action = event.getActionMasked();
        int buttonState = event.getButtonState();

        // Detect button changes
        int leftPressed = (buttonState & MotionEvent.BUTTON_PRIMARY) != 0 ? BUTTON_LEFT : 0;
        int rightPressed = (buttonState & MotionEvent.BUTTON_SECONDARY) != 0 ? BUTTON_RIGHT : 0;
        int middlePressed = (buttonState & MotionEvent.BUTTON_TERTIARY) != 0 ? BUTTON_MIDDLE : 0;

        int newButtons = leftPressed | rightPressed | middlePressed;

        if (newButtons != currentButtons) {
            // Detect which individual buttons changed and send press/release for each
            int changed = newButtons ^ currentButtons;

            if ((changed & BUTTON_LEFT) != 0) {
                boolean pressed = (newButtons & BUTTON_LEFT) != 0;
                Log.d(TAG, "Left button " + (pressed ? "press" : "release"));
                connectionManager.sendMouseClick(BUTTON_LEFT, pressed);
            }
            if ((changed & BUTTON_RIGHT) != 0) {
                boolean pressed = (newButtons & BUTTON_RIGHT) != 0;
                Log.d(TAG, "Right button " + (pressed ? "press" : "release"));
                connectionManager.sendMouseClick(BUTTON_RIGHT, pressed);
            }
            if ((changed & BUTTON_MIDDLE) != 0) {
                boolean pressed = (newButtons & BUTTON_MIDDLE) != 0;
                Log.d(TAG, "Middle button " + (pressed ? "press" : "release"));
                connectionManager.sendMouseClick(BUTTON_MIDDLE, pressed);
            }

            currentButtons = newButtons;
        }

        return true;
    }

    /**
     * Handle scroll events.
     * Scroll arrives as AXIS_VSCROLL and AXIS_HSCROLL on MotionEvent.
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

        int source = event.getSource();
        if ((source & InputDevice.SOURCE_MOUSE) == 0) {
            return false;
        }

        float vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
        float hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL);

        if (vScroll == 0 && hScroll == 0) {
            return false;
        }

        // Apply scroll speed multiplier
        float scrollSpeed = settings.getScrollSpeed();
        int scaledV = clampToHid((int)(vScroll * scrollSpeed * 120)); // 120 = standard scroll delta
        int scaledH = clampToHid((int)(hScroll * scrollSpeed * 120));

        Log.d(TAG, "Scroll: v=" + scaledV + " h=" + scaledH);

        connectionManager.sendScroll(scaledH, scaledV);
        return true;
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
            if (device != null && (device.getSources() & InputDevice.SOURCE_MOUSE) != 0) {
                hasMouse = true;
                deviceName = device.getName();
                Log.i(TAG, "External mouse detected: " + deviceName
                        + " (id=" + id + ")");
                break;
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
            // Release each button that is currently pressed
            if (connectionManager != null && connectionManager.isConnected()) {
                if ((currentButtons & BUTTON_LEFT) != 0) {
                    connectionManager.sendMouseClick(BUTTON_LEFT, false);
                }
                if ((currentButtons & BUTTON_RIGHT) != 0) {
                    connectionManager.sendMouseClick(BUTTON_RIGHT, false);
                }
                if ((currentButtons & BUTTON_MIDDLE) != 0) {
                    connectionManager.sendMouseClick(BUTTON_MIDDLE, false);
                }
            }
            currentButtons = 0;
            Log.d(TAG, "All mouse buttons released");
        }
    }

    /**
     * Clamp a value to HID mouse range (-128 to 127).
     */
    private static int clampToHid(int value) {
        return Math.max(-128, Math.min(127, value));
    }

    /**
     * @return the current button bitmask (for debugging)
     */
    public int getCurrentButtons() {
        return currentButtons;
    }
}
