package com.openterface.keymod.keyboard;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Pure visual information about a key cap (what's printed on the key).
 * This contains only display labels, no action semantics.
 */
public class KeyCapInfo {
    /** Primary label (e.g. "1", "A", "Enter") */
    public final String primaryLabel;
    /** Shift layer label (e.g. "!", can be null) */
    @Nullable public final String shiftLabel;
    /** AltGr layer label (e.g. "€", can be null) */
    @Nullable public final String altGrLabel;
    /** Kana hint for Japanese layout (e.g. "ぬ", can be null) */
    @Nullable public final String kanaLabel;

    public KeyCapInfo(@NonNull String primaryLabel,
                      @Nullable String shiftLabel,
                      @Nullable String altGrLabel,
                      @Nullable String kanaLabel) {
        this.primaryLabel = primaryLabel;
        this.shiftLabel = shiftLabel;
        this.altGrLabel = altGrLabel;
        this.kanaLabel = kanaLabel;
    }

    /**
     * Convenience factory for keys with only a primary label.
     */
    public static KeyCapInfo primaryOnly(String label) {
        return new KeyCapInfo(label, null, null, null);
    }

    @Override
    public String toString() {
        return "KeyCapInfo{" +
                "primary='" + primaryLabel + '\'' +
                ", shift='" + shiftLabel + '\'' +
                ", altGr='" + altGrLabel + '\'' +
                ", kana='" + kanaLabel + '\'' +
                '}';
    }
}
