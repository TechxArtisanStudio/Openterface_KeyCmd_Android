package com.openterface.keymod.keymap.sender;

import androidx.annotation.NonNull;

import com.openterface.keymod.ConnectionManager;

/** {@link KeySink} over the USB / Bluetooth HID connection. */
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
        connectionManager.sendKeyEvent(modifierMask, hid);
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
