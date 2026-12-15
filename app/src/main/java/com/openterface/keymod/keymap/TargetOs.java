package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * The host operating system the report stream is aimed at.
 *
 * <p>Only matters for characters a layout cannot type directly: macOS and Linux have a
 * Unicode composition shortcut, Windows does not (below the BMP Alt-code limit), and that
 * difference has to live in the toReports layer instead of being guessed at send time.
 */
public enum TargetOs {

    MACOS("macos"),
    WINDOWS("windows"),
    LINUX("linux");

    private final String prefId;

    TargetOs(String prefId) {
        this.prefId = prefId;
    }

    @NonNull
    public String prefId() {
        return prefId;
    }

    /** Resolves the persisted {@code target_os} value; unknown values fall back to macOS. */
    @NonNull
    public static TargetOs fromPref(String value) {
        if (value == null) {
            return MACOS;
        }
        switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "windows":
            case "win":
            case "win32":
                return WINDOWS;
            case "linux":
            case "unix":
                return LINUX;
            default:
                return MACOS;
        }
    }
}
