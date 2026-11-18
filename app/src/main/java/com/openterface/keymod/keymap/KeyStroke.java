package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;

/**
 * One physical key press: HID usage plus the modifier byte held while pressing it.
 *
 * <p>This is the only thing the sender layer understands. Layout knowledge, dead-key
 * composition and OS-specific Unicode entry all collapse into an ordered list of strokes
 * before anything touches the transport.
 */
public final class KeyStroke {

    public static final int MOD_CTRL = 0x01;
    public static final int MOD_SHIFT = 0x02;
    public static final int MOD_ALT = 0x04;
    public static final int MOD_GUI = 0x08;
    /** Right Alt, i.e. AltGr on Windows/Linux and Option on macOS. */
    public static final int MOD_ALTGR = 0x40;

    public final int modifiers;
    public final int hid;

    public KeyStroke(int modifiers, int hid) {
        this.modifiers = modifiers;
        this.hid = hid;
    }

    @NonNull
    public static KeyStroke of(int hid) {
        return new KeyStroke(0, hid);
    }

    @NonNull
    public static KeyStroke of(int modifiers, int hid) {
        return new KeyStroke(modifiers, hid);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof KeyStroke)) {
            return false;
        }
        KeyStroke other = (KeyStroke) o;
        return modifiers == other.modifiers && hid == other.hid;
    }

    @Override
    public int hashCode() {
        return (modifiers << 16) ^ hid;
    }

    @NonNull
    @Override
    public String toString() {
        return "KeyStroke{mods=0x" + Integer.toHexString(modifiers)
                + ", hid=0x" + Integer.toHexString(hid) + "}";
    }
}
