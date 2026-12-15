package com.openterface.keymod.keyboard;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Represents a single action on a specific layer.
 * Contains the HID code, required modifiers, and optional character output.
 *
 * Semantics:
 * - output == null: no character payload (modifier keys, function keys),
 *   behavior is determined by hidCode
 * - output == " ": Space
 * - output == "a": produces character "a"
 * - output == "^": dead key producing combining character
 * <p>
 * NOTE: output must be the character actually produced, never the display label
 * (e.g. Space uses " ", not "Space").
 */
public class KeyAction {
    /** USB HID usage code (e.g. 0x1E for '1' key) */
    public final int hidCode;
    /** Set of modifiers required for this action */
    @NonNull public final Set<Modifier> modifiers;
    /** Character output (null for modifier/function keys) */
    @Nullable public final String output;

    public KeyAction(int hidCode, @NonNull Set<Modifier> modifiers, @Nullable String output) {
        this.hidCode = hidCode;
        this.modifiers = modifiers.isEmpty()
                ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(modifiers));
        this.output = output;
    }

    /**
     * Creates an action with no modifiers.
     */
    public static KeyAction simple(int hidCode, @Nullable String output) {
        return new KeyAction(hidCode, Collections.emptySet(), output);
    }

    /**
     * Creates an action with specified modifiers.
     */
    public static KeyAction withModifiers(int hidCode, @Nullable String output, Modifier... modifiers) {
        if (modifiers.length == 0) {
            return simple(hidCode, output);
        }
        return new KeyAction(hidCode, EnumSet.of(modifiers[0], modifiers), output);
    }

    /**
     * Creates a modifier-only action (no character output).
     */
    public static KeyAction modifier(int hidCode) {
        return new KeyAction(hidCode, Collections.emptySet(), null);
    }

    /**
     * Returns the combined modifier bitmask for HID reports.
     */
    public int getModifierMask() {
        return Modifier.toMask(modifiers);
    }

    @Override
    public String toString() {
        return "KeyAction{" +
                "hid=0x" + Integer.toHexString(hidCode) +
                ", mods=" + modifiers +
                ", output='" + output + '\'' +
                '}';
    }
}