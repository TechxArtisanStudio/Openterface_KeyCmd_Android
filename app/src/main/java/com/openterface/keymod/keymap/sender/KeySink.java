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
     * @param modifierMask modifier byte, built from {@code KeyStroke.MOD_*}
     * @param hid          HID usage id, or {@code 0} for "modifiers only, no key"
     */
    void sendKey(int modifierMask, int hid);

    /** Sends the all-keys-released report. */
    void releaseKeys();

    /** True when the channel can actually carry a report right now. */
    boolean isConnected();
}
