package com.openterface.keymod;

import android.util.Log;
import android.view.KeyEvent;

/**
 * Central manager for external keyboard input forwarding.
 *
 * <p>This manager intercepts Android {@link KeyEvent}s from external keyboards
 * (USB or Bluetooth) and forwards them as HID reports to the target computer
 * via the KeyCmd device.
 *
 * <p>Key responsibilities:
 * <ul>
 *   <li>Track modifier key state (Ctrl/Shift/Alt/GUI pressed or released)</li>
 *   <li>Convert Android keycodes to USB HID usage codes</li>
 *   <li>Send key press/release events via {@link ConnectionManager}</li>
 *   <li>Filter out system keys that shouldn't be forwarded</li>
 * </ul>
 */
public class ExternalInputManager {

    private static final String TAG = "ExternalInputManager";

    private final ExternalInputSettings settings;
    private ConnectionManager connectionManager;

    /** Current modifier bitmask (accumulated from pressed modifier keys). */
    private int currentModifiers = 0;

    /** Whether the manager is enabled (controlled by settings). */
    private boolean enabled = true;

    public ExternalInputManager(ExternalInputSettings settings) {
        this.settings = settings;
        this.enabled = settings.isKeyboardEnabled();
    }

    /**
     * Set the connection manager for sending HID reports.
     *
     * @param manager the ConnectionManager instance
     */
    public void setConnectionManager(ConnectionManager manager) {
        this.connectionManager = manager;
    }

    /**
     * Enable or disable external keyboard forwarding.
     *
     * @param enabled true to forward key events, false to ignore them
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        settings.setKeyboardEnabled(enabled);
        if (!enabled) {
            // Release all keys when disabling to avoid stuck keys
            releaseAllKeys();
        }
    }

    /**
     * @return true if external keyboard forwarding is enabled
     */
    public boolean isEnabled() {
        return enabled && settings.isKeyboardEnabled();
    }

    /**
     * Handle an external keyboard key event.
     *
     * <p>This method should be called from {@code Activity.dispatchKeyEvent()}
     * for all key events. It returns true if the event was consumed (forwarded
     * to the target), false if it should be processed normally by Android.
     *
     * @param event the KeyEvent from the external keyboard
     * @return true if the event was consumed
     */
    public boolean handleKeyEvent(KeyEvent event) {
        if (!isEnabled()) {
            return false;
        }

        if (connectionManager == null || !connectionManager.isConnected()) {
            Log.d(TAG, "ConnectionManager not connected, ignoring key event");
            return false;
        }

        int keycode = event.getKeyCode();
        int action = event.getAction();

        // Check if this key should be forwarded
        if (!AndroidKeyToHidMapper.shouldForward(keycode)) {
            Log.v(TAG, "Ignoring system key: " + KeyEvent.keyCodeToString(keycode));
            return false;
        }

        // Handle modifier keys specially (they affect the modifier byte, not key slots)
        if (AndroidKeyToHidMapper.isModifierKey(keycode)) {
            return handleModifierKey(keycode, action);
        }

        // Handle regular keys
        int hidCode = AndroidKeyToHidMapper.toHidCode(keycode);
        if (hidCode == AndroidKeyToHidMapper.HID_NONE) {
            Log.v(TAG, "No HID mapping for: " + KeyEvent.keyCodeToString(keycode));
            return false;
        }

        switch (action) {
            case KeyEvent.ACTION_DOWN:
                // Ignore key repeat events (repeatCount > 0) to avoid duplicate sends
                if (event.getRepeatCount() > 0) {
                    Log.v(TAG, "Ignoring key repeat: " + AndroidKeyToHidMapper.describeHidCode(hidCode));
                    return true; // Consume but don't re-send
                }
                return handleKeyDown(hidCode);

            case KeyEvent.ACTION_UP:
                return handleKeyUp(hidCode);

            default:
                return false;
        }
    }

    /**
     * Handle a modifier key press or release.
     *
     * @param keycode Android keycode
     * @param action KeyEvent action (ACTION_DOWN or ACTION_UP)
     * @return true if consumed
     */
    private boolean handleModifierKey(int keycode, int action) {
        int modifierBit = AndroidKeyToHidMapper.getModifierBit(keycode);
        if (modifierBit == 0) {
            return false;
        }

        boolean wasPressed = (currentModifiers & modifierBit) != 0;

        switch (action) {
            case KeyEvent.ACTION_DOWN:
                if (!wasPressed) {
                    currentModifiers |= modifierBit;
                    Log.d(TAG, "Modifier pressed: 0x" + Integer.toHexString(modifierBit)
                            + " (total: 0x" + Integer.toHexString(currentModifiers) + ")");
                    // Send modifier-only report (no key)
                    connectionManager.sendRawHIDReport(currentModifiers, AndroidKeyToHidMapper.HID_NONE);
                }
                return true;

            case KeyEvent.ACTION_UP:
                if (wasPressed) {
                    currentModifiers &= ~modifierBit;
                    Log.d(TAG, "Modifier released: 0x" + Integer.toHexString(modifierBit)
                            + " (total: 0x" + Integer.toHexString(currentModifiers) + ")");
                    // Send release report (still with remaining modifiers)
                    connectionManager.sendRawHIDReport(currentModifiers, AndroidKeyToHidMapper.HID_NONE);
                }
                return true;

            default:
                return false;
        }
    }

    /**
     * Handle a regular key press.
     *
     * @param hidCode USB HID usage code
     * @return true if consumed
     */
    private boolean handleKeyDown(int hidCode) {
        Log.d(TAG, "Key down: " + AndroidKeyToHidMapper.describeHidCode(hidCode)
                + " modifiers=0x" + Integer.toHexString(currentModifiers));
        connectionManager.sendRawHIDReport(currentModifiers, hidCode);
        return true;
    }

    /**
     * Handle a regular key release.
     *
     * @param hidCode USB HID usage code
     * @return true if consumed
     */
    private boolean handleKeyUp(int hidCode) {
        Log.d(TAG, "Key up: " + AndroidKeyToHidMapper.describeHidCode(hidCode));
        // Send release with current modifiers (in case other keys are still held)
        connectionManager.sendRawHIDReport(currentModifiers, AndroidKeyToHidMapper.HID_NONE);
        return true;
    }

    /**
     * Release all keys. Called when disabling or losing connection.
     */
    public void releaseAllKeys() {
        currentModifiers = 0;
        if (connectionManager != null && connectionManager.isConnected()) {
            connectionManager.sendKeyRelease();
            Log.d(TAG, "All keys released");
        }
    }

    /**
     * @return the current modifier bitmask (for logging/debugging)
     */
    public int getCurrentModifiers() {
        return currentModifiers;
    }
}
