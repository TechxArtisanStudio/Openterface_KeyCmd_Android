package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;

import com.openterface.keymod.keyboard.Modifier;

// KM Basic and KM Pro both build their keys through this one enum, so a modifier is defined
// once for both product lines; CH9329MSKBMap is only the raw CH9329 frame table.

/**
 * One physical key press: HID usage plus the modifier byte held while pressing it.
 *
 * <p>This is the only thing the sender layer understands. Layout knowledge, dead-key
 * composition and OS-specific Unicode entry all collapse into an ordered list of strokes
 * before anything touches the transport.
 *
 * <p>No modifier bit is defined here: {@link Modifier} is the single place where a modifier
 * becomes a HID bit, and a stroke only carries the resulting mask next to a usage id.
 */
public final class KeyStroke {

    public final int modifiers;
    public final int hid;

    public KeyStroke(int modifiers, int hid) {
        this.modifiers = modifiers;
        this.hid = hid;
    }

    public KeyStroke(@NonNull Modifier modifier, int hid) {
        this(modifier.mask, hid);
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
