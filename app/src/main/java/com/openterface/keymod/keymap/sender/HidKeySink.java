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
    /** Queue drops observed before this send started; any increase means reports were lost. */
    private final long dropBaseline;
    private volatile boolean stalled;
    private volatile boolean cancelReleaseSent;

    public HidKeySink(@NonNull ConnectionManager connectionManager) {
        this(connectionManager, null);
    }

    public HidKeySink(@NonNull ConnectionManager connectionManager,
                      @Nullable AtomicBoolean cancel) {
        this.connectionManager = connectionManager;
        this.cancel = cancel;
        this.dropBaseline = connectionManager.hidKeyDroppedTotal();
    }

    @NonNull
    public ConnectionManager connectionManager() {
        return connectionManager;
    }

    @Override
    public void sendKey(int modifierMask, int hid) {
        if (isCancelled() || isStalled()) {
            // ReportPlayer will issue the release report; do not start a new press.
            return;
        }
        if (!connectionManager.awaitHidKeyDrain(cancel)) {
            if (!isCancelled() && !isStalled()) {
                stalled = true;
                // Best-effort key release; the user-facing outcome is already "link stalled".
                connectionManager.releaseHidKeysNow();
            }
            return;
        }
        if (isCancelled() || isStalled()) {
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
        if (isStalled()) {
            // Either the link was already declared stalled or a queued report was dropped;
            // isStalled() has already cleared the queue and pushed the release report.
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
        if (isStalled()) {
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
    public int linkRttMs() {
        return connectionManager.hidKeyWriteRttMs();
    }

    @Override
    public boolean isStalled() {
        if (!stalled && connectionManager.hidKeyDroppedTotal() > dropBaseline) {
            // The bounded queue dropped a report while we were sending (link slower than the
            // sender or another input source filled the queue). Continuing would garble the
            // text, and the dropped report may have been a release, so stop and clear the queue.
            stalled = true;
            connectionManager.releaseHidKeysNow();
        }
        return stalled;
    }
}
