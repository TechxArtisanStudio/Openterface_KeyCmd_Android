package com.openterface.keymod.keymap.sender;

/**
 * Where a {@link ReportPlayer} pushes reports.
 *
 * <p>Two reports exist because KM Pro sends through the USB/BT HID connection while the
 * terminal feature sends through an SSH session; both speak the same modifier-byte plus HID
 * usage vocabulary, so the player does not need to know which one it has.
 *
 * <p>Implementations must be cheap and must not throw for an ordinary disconnect.
 */
public interface KeySink {

    /**
     * Sends one report.
     *
     * @param modifierMask modifier byte, taken from {@code Modifier.mask}
     * @param hid          HID usage id, or {@code 0} for "modifiers only, no key"
     */
    void sendKey(int modifierMask, int hid);

    /** Sends the all-keys-released report. */
    void releaseKeys();

    /** True when the channel can actually carry a report right now. */
    boolean isConnected();

    /**
     * True when the sink gave up because the underlying link stopped accepting reports.
     * The player checks this between steps and stops the plan instead of counting the
     * remaining characters as sent. Terminal/SSH sinks keep the default (never stalled).
     */
    default boolean isStalled() {
        return false;
    }

    /**
     * Smoothed duration of one report write in milliseconds, or {@code 0} when the sink has no
     * measurement yet (USB/SSH, or a BLE link that has not carried a report). The player uses
     * it to shorten its pauses on a fast link, never going below the safe press duration.
     */
    default int linkRttMs() {
        return 0;
    }
}
