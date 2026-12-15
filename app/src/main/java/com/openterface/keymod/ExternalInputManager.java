package com.openterface.keymod;

import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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
 *   <li>Maintain a 6-key rollover pool for simultaneous key presses</li>
 *   <li>Convert Android keycodes to USB HID usage codes</li>
 *   <li>Send key press/release events via {@link ConnectionManager#sendKeyboardReport}</li>
 *   <li>Filter out system keys that shouldn't be forwarded</li>
 * </ul>
 *
 * <p>HID Keyboard Report structure (8 bytes):
 * <pre>
 *   Byte 0: Modifier bitmask (Ctrl/Shift/Alt/GUI)
 *   Byte 1: Reserved (0)
 *   Bytes 2-7: Up to 6 simultaneous key codes
 * </pre>
 */
public class ExternalInputManager {

    private static final String TAG = "ExternalInputManager";

    /** Maximum simultaneous non-modifier keys in a HID report (USB HID spec). */
    private static final int MAX_KEY_SLOTS = 6;

    private final ExternalInputSettings settings;
    private ConnectionManager connectionManager;

    /** Current modifier bitmask (accumulated from pressed modifier keys). */
    private int currentModifiers = 0;

    /** Active key pool — up to 6 simultaneous non-modifier keys. */
    private final int[] keyPool = new int[MAX_KEY_SLOTS];

    /** Number of keys currently in the pool. */
    private int keyPoolCount = 0;

    /** Whether the manager is enabled (controlled by settings). */
    private boolean enabled = true;

    /** Diagnostic sampling: key repeats arrive at the OS repeat rate, so log every 20th event. */
    private int keyEventLogCount;

    /** Listener for keyboard connection state changes. */
    public interface KeyboardConnectionListener {
        void onKeyboardConnected(String deviceName);
        void onKeyboardDisconnected();
    }

    @Nullable private KeyboardConnectionListener connectionListener;
    private boolean keyboardWasConnected = false;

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
     * Set a listener for keyboard connection state changes.
     */
    public void setKeyboardConnectionListener(@Nullable KeyboardConnectionListener listener) {
        this.connectionListener = listener;
    }

    /**
     * Check if an external keyboard is connected and notify listener on state change.
     * Call this from Activity.onResume() or when input devices may have changed.
     *
     * @return true if an external keyboard is connected
     */
    public boolean checkKeyboardConnection() {
        boolean hasKeyboard = false;
        String deviceName = null;

        int[] deviceIds = InputDevice.getDeviceIds();
        for (int id : deviceIds) {
            // Skip virtual/system devices (id < 0)
            if (id < 0) {
                continue;
            }
            InputDevice device = InputDevice.getDevice(id);
            if (device != null
                    && (device.getSources() & InputDevice.SOURCE_KEYBOARD) != 0
                    && (device.getSources() & InputDevice.SOURCE_TOUCHSCREEN) == 0
                    && device.getSources() != InputDevice.SOURCE_KEYBOARD) {
                // Exclude the built-in keyboard (source == SOURCE_KEYBOARD exactly)
                // and touchscreen devices
                // External keyboards have SOURCE_KEYBOARD | other flags
                hasKeyboard = true;
                deviceName = device.getName();
                Log.i(TAG, "External keyboard detected: " + deviceName
                        + " (id=" + id + ", sources=0x"
                        + Integer.toHexString(device.getSources()) + ")");
                break;
            }
        }

        if (hasKeyboard && !keyboardWasConnected) {
            keyboardWasConnected = true;
            if (connectionListener != null) {
                connectionListener.onKeyboardConnected(deviceName != null ? deviceName : "Unknown");
            }
        } else if (!hasKeyboard && keyboardWasConnected) {
            keyboardWasConnected = false;
            releaseAllKeys();
            if (connectionListener != null) {
                connectionListener.onKeyboardDisconnected();
            }
        }

        return hasKeyboard;
    }

    /**
     * @return true if an external keyboard was detected on the last check
     */
    public boolean isKeyboardConnected() {
        return keyboardWasConnected;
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
        if ((++keyEventLogCount % 20) == 1) {
            Log.v(TAG, "handleKeyEvent: " + KeyEvent.keyCodeToString(event.getKeyCode())
                    + " action=" + event.getAction() + " repeat=" + event.getRepeatCount());
        }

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

        // Handle Consumer Control (multimedia) keys separately
        if (AndroidKeyToHidMapper.isConsumerControlCode(hidCode)) {
            return handleConsumerControlKey(hidCode, action);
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
     * Modifiers are tracked as a bitmask and included in every report.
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
                    sendCurrentReport();
                }
                return true;

            case KeyEvent.ACTION_UP:
                if (wasPressed) {
                    currentModifiers &= ~modifierBit;
                    Log.d(TAG, "Modifier released: 0x" + Integer.toHexString(modifierBit)
                            + " (total: 0x" + Integer.toHexString(currentModifiers) + ")");
                    sendCurrentReport();
                }
                return true;

            default:
                return false;
        }
    }

    /**
     * Handle a regular key press. Adds the key to the pool and sends the report.
     * If the pool is full (6 keys), the key is dropped (USB HID limit).
     *
     * @param hidCode USB HID usage code
     * @return true if consumed
     */
    private boolean handleKeyDown(int hidCode) {
        // Check if key is already in pool (ignore duplicate)
        if (findKeyInPool(hidCode) >= 0) {
            Log.v(TAG, "Key already in pool: " + AndroidKeyToHidMapper.describeHidCode(hidCode));
            return true;
        }

        if (keyPoolCount >= MAX_KEY_SLOTS) {
            Log.w(TAG, "Key pool full (" + MAX_KEY_SLOTS + "), dropping: "
                    + AndroidKeyToHidMapper.describeHidCode(hidCode));
            return true; // Consume but don't send
        }

        keyPool[keyPoolCount++] = hidCode;
        Log.d(TAG, "Key down: " + AndroidKeyToHidMapper.describeHidCode(hidCode)
                + " pool=[" + describePool() + "] modifiers=0x"
                + Integer.toHexString(currentModifiers));
        sendCurrentReport();
        return true;
    }

    /**
     * Handle a regular key release. Removes only this specific key from the pool
     * and sends the updated report. Other keys in the pool remain active.
     *
     * @param hidCode USB HID usage code
     * @return true if consumed
     */
    private boolean handleKeyUp(int hidCode) {
        int index = findKeyInPool(hidCode);
        if (index < 0) {
            Log.v(TAG, "Key not in pool, ignoring release: "
                    + AndroidKeyToHidMapper.describeHidCode(hidCode));
            return true; // Consume but nothing to do
        }

        // Remove key by shifting remaining keys down (compact the pool)
        System.arraycopy(keyPool, index + 1, keyPool, index, keyPoolCount - index - 1);
        keyPoolCount--;
        keyPool[keyPoolCount] = 0; // Clear the last slot

        Log.d(TAG, "Key up: " + AndroidKeyToHidMapper.describeHidCode(hidCode)
                + " pool=[" + describePool() + "] modifiers=0x"
                + Integer.toHexString(currentModifiers));
        sendCurrentReport();
        return true;
    }

    /**
     * Handle a Consumer Control (multimedia) key press or release.
     * Consumer Control keys use a separate HID report and are momentary
     * (press sends the code, release sends 0).
     *
     * @param hidCode Consumer Control HID usage code
     * @param action KeyEvent action
     * @return true if consumed
     */
    private boolean handleConsumerControlKey(int hidCode, int action) {
        switch (action) {
            case KeyEvent.ACTION_DOWN:
                Log.d(TAG, "Consumer Control down: "
                        + AndroidKeyToHidMapper.describeHidCode(hidCode));
                if (connectionManager != null && connectionManager.isConnected()) {
                    connectionManager.sendConsumerControl(hidCode);
                }
                return true;

            case KeyEvent.ACTION_UP:
                Log.d(TAG, "Consumer Control up: "
                        + AndroidKeyToHidMapper.describeHidCode(hidCode));
                if (connectionManager != null && connectionManager.isConnected()) {
                    connectionManager.sendConsumerControl(0); // Release
                }
                return true;

            default:
                return false;
        }
    }

    /**
     * Send the current keyboard report with all active modifiers and keys.
     */
    private void sendCurrentReport() {
        if (connectionManager == null || !connectionManager.isConnected()) {
            return;
        }

        // Build the key array: active keys + zeros for empty slots
        int[] keysToSend = new int[MAX_KEY_SLOTS];
        System.arraycopy(keyPool, 0, keysToSend, 0, keyPoolCount);
        // Remaining slots are already 0

        connectionManager.sendKeyboardReport(currentModifiers, keysToSend);
    }

    /**
     * Release all keys and modifiers. Called when disabling or losing connection.
     */
    public void releaseAllKeys() {
        currentModifiers = 0;
        keyPoolCount = 0;
        for (int i = 0; i < MAX_KEY_SLOTS; i++) {
            keyPool[i] = 0;
        }
        if (connectionManager != null && connectionManager.isConnected()) {
            connectionManager.sendKeyRelease();
            Log.d(TAG, "All keys released");
        }
    }

    /**
     * Find a HID code in the key pool.
     *
     * @param hidCode the HID code to search for
     * @return index in pool, or -1 if not found
     */
    private int findKeyInPool(int hidCode) {
        for (int i = 0; i < keyPoolCount; i++) {
            if (keyPool[i] == hidCode) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Get a debug string describing the current key pool contents.
     */
    private String describePool() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keyPoolCount; i++) {
            if (i > 0) sb.append(",");
            sb.append(AndroidKeyToHidMapper.describeHidCode(keyPool[i]));
        }
        return sb.toString();
    }

    /**
     * @return the current modifier bitmask (for logging/debugging)
     */
    public int getCurrentModifiers() {
        return currentModifiers;
    }

    /**
     * @return the number of keys currently pressed (for logging/debugging)
     */
    public int getPressedKeyCount() {
        return keyPoolCount;
    }
}
