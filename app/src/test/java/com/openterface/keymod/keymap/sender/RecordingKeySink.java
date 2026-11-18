package com.openterface.keymod.keymap.sender;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link KeySink} that records every report as a readable string instead of sending it.
 *
 * <p>Report format: {@code "key(<mods>,<hid>)"} or {@code "release"}. Keeping it a string list
 * makes the assertions in the player tests state exactly what the host would have seen.
 */
public final class RecordingKeySink implements KeySink {

    private final List<String> reports = new ArrayList<>();
    private boolean connected = true;

    @Override
    public void sendKey(int modifierMask, int hid) {
        reports.add("key(" + modifierMask + "," + hid + ")");
    }

    @Override
    public void releaseKeys() {
        reports.add("release");
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }

    /** Recorded reports in order. */
    public List<String> reports() {
        return reports;
    }

    /** All key reports, with the release reports left out. */
    public List<String> keyReports() {
        List<String> keys = new ArrayList<>();
        for (String report : reports) {
            if (report.startsWith("key(")) {
                keys.add(report);
            }
        }
        return keys;
    }

    public void clear() {
        reports.clear();
    }
}
