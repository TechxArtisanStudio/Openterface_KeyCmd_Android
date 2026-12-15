package com.openterface.keymod.keymap.sender;

import androidx.annotation.NonNull;

import com.openterface.keymod.hid.KeyboardTransport;

/**
 * {@link KeySink} over a {@link KeyboardTransport}, used by the on-screen keyboard and by the
 * terminal, which speaks ANSI escapes instead of HID reports.
 */
public final class TransportKeySink implements KeySink {

    private final KeyboardTransport transport;

    public TransportKeySink(@NonNull KeyboardTransport transport) {
        this.transport = transport;
    }

    @NonNull
    public KeyboardTransport transport() {
        return transport;
    }

    @Override
    public void sendKey(int modifierMask, int hid) {
        transport.sendKey(modifierMask, hid);
    }

    @Override
    public void releaseKeys() {
        transport.sendAllKeysReleased();
    }

    @Override
    public boolean isConnected() {
        return transport.isConnected();
    }
}
