package com.openterface.keymod.keymap.sender;

import androidx.annotation.NonNull;

import com.openterface.keymod.ConnectionManager;

/**
 * {@link KeySink} over the USB / Bluetooth HID connection.
 *
 * <p>Uses {@code sendRawHIDReport} rather than {@code sendKeyEvent} because the Unicode
 * entry sequences start with a modifier-only report (macOS Option, Windows Alt) and
 * {@code sendKeyEvent} drops those. Text injection is not macro-captured, so the event
 * recording that {@code sendKeyEvent} performs is not wanted here either.
 */
public final class HidKeySink implements KeySink {

    private final ConnectionManager connectionManager;

    public HidKeySink(@NonNull ConnectionManager connectionManager) {
        this.connectionManager = connectionManager;
    }

    @NonNull
    public ConnectionManager connectionManager() {
        return connectionManager;
    }

    @Override
    public void sendKey(int modifierMask, int hid) {
        connectionManager.sendRawHIDReport(modifierMask, hid);
    }

    @Override
    public void releaseKeys() {
        connectionManager.sendKeyRelease();
    }

    @Override
    public boolean isConnected() {
        return connectionManager.isConnected();
    }
}
