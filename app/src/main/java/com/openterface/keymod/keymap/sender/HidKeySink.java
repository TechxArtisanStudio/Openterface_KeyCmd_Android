package com.openterface.keymod.keymap.sender;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.ConnectionManager;

import java.util.concurrent.atomic.AtomicBoolean;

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
    /**
     * Same cancel flag the {@link ReportPlayer} polls, so a back-pressure wait wakes up as
     * soon as the user stops the send instead of sitting out its timeout.
     */
    @Nullable private final AtomicBoolean cancel;
    private volatile boolean stalled;
    private volatile boolean cancelReleaseSent;

    public HidKeySink(@NonNull ConnectionManager connectionManager) {
        this(connectionManager, null);
    }

    public HidKeySink(@NonNull ConnectionManager connectionManager,
                      @Nullable AtomicBoolean cancel) {
        this.connectionManager = connectionManager;
        this.cancel = cancel;
    }

    @NonNull
    public ConnectionManager connectionManager() {
        return connectionManager;
    }

    @Override
    public void sendKey(int modifierMask, int hid) {
        if (isCancelled() || stalled) {
            // ReportPlayer will issue the release report; do not start a new press.
            return;
        }
        if (!connectionManager.awaitHidKeyDrain(cancel)) {
            if (!isCancelled()) {
                stalled = true;
                // Best-effort key release; the user-facing outcome is already "link stalled".
                connectionManager.releaseHidKeysNow();
            }
            return;
        }
        if (isCancelled()) {
            return;
        }
        connectionManager.sendRawHIDReport(modifierMask, hid);
    }

    @Override
    public void releaseKeys() {
        if (isCancelled()) {
            releaseNowOnce();
            return;
        }
        if (stalled) {
            // The link was already declared stalled; do not block once more per report.
            return;
        }
        if (!connectionManager.awaitHidKeyDrain(cancel)) {
            if (isCancelled()) {
                releaseNowOnce();
            } else {
                // Even when the queue timed out, still try to clear the key on the host.
                stalled = true;
                connectionManager.releaseHidKeysNow();
            }
            return;
        }
        if (isCancelled()) {
            releaseNowOnce();
            return;
        }
        connectionManager.sendKeyRelease();
    }

    /**
     * Cancel path: drop queued key reports and push the all-keys-released report to the head
     * of the BLE queue so stopping never waits behind the backlog or leaves a key held.
     */
    private void releaseNowOnce() {
        if (cancelReleaseSent) {
            return;
        }
        cancelReleaseSent = true;
        connectionManager.releaseHidKeysNow();
    }

    private boolean isCancelled() {
        return cancel != null && cancel.get();
    }

    @Override
    public boolean isConnected() {
        return connectionManager.isConnected();
    }

    @Override
    public boolean isStalled() {
        return stalled;
    }
}
