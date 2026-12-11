package com.openterface.keymod.keyboard;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Combines visual information (KeyCapInfo) with multi-layer actions.
 * Represents a complete key definition with all its possible states.
 *
 * - primaryHidCode: the HID code for the base/primary action
 * - cap: visual labels for the key
 * - actions: map of layer to action (BASE must always exist)
 */
public class KeyBinding {
    /** Primary HID usage code (from BASE layer) */
    public final int primaryHidCode;
    /** Visual labels for the key cap */
    @NonNull public final KeyCapInfo cap;
    /** Map of layer to action. BASE layer must always be present. */
    @NonNull public final Map<Layer, KeyAction> actions;

    /**
     * Package-private: use {@link Builder}, which additionally enforces a non-null cap.
     * <p>
     * The visual labels ({@link KeyCapInfo}) and the layered actions are two views of the same
     * facts, so constructor arguments are validated to keep them consistent.
     */
    KeyBinding(int primaryHidCode,
               @NonNull KeyCapInfo cap,
               @NonNull Map<Layer, KeyAction> actions) {
        if (cap == null) {
            throw new IllegalArgumentException("KeyCapInfo is required");
        }
        KeyAction base = actions.get(Layer.BASE);
        if (base == null) {
            throw new IllegalArgumentException("KeyBinding must have a BASE layer action");
        }
        if (base.hidCode != primaryHidCode) {
            throw new IllegalArgumentException("primaryHidCode 0x"
                    + Integer.toHexString(primaryHidCode)
                    + " does not match BASE action 0x" + Integer.toHexString(base.hidCode));
        }
        if (cap.shiftLabel != null && !actions.containsKey(Layer.SHIFT)) {
            throw new IllegalArgumentException("cap.shiftLabel \"" + cap.shiftLabel
                    + "\" requires a SHIFT layer action");
        }
        if (cap.altGrLabel != null && !actions.containsKey(Layer.ALTGR)) {
            throw new IllegalArgumentException("cap.altGrLabel \"" + cap.altGrLabel
                    + "\" requires an ALTGR layer action");
        }
        this.primaryHidCode = primaryHidCode;
        this.cap = cap;
        this.actions = Collections.unmodifiableMap(new EnumMap<>(actions));
    }

    /**
     * Resolves the action for a given layer.
     * - If the layer exists in actions, returns it
     * - If SHIFT is requested but missing, derives from BASE modifiers + LEFT_SHIFT
     * - If ALTGR is requested but missing, derives from BASE modifiers + RIGHT_ALT
     * - If KANA is requested but missing, returns empty (handled by IME)
     */
    @NonNull
    public Optional<KeyAction> resolve(@NonNull Layer layer) {
        KeyAction action = actions.get(layer);
        if (action != null) {
            return Optional.of(action);
        }

        KeyAction base = actions.get(Layer.BASE);
        if (base == null) {
            return Optional.empty();
        }

        switch (layer) {
            case SHIFT: {
                EnumSet<Modifier> mods = base.modifiers.isEmpty()
                        ? EnumSet.of(Modifier.LEFT_SHIFT)
                        : EnumSet.copyOf(base.modifiers);
                mods.add(Modifier.LEFT_SHIFT);
                return Optional.of(new KeyAction(base.hidCode, mods, cap.shiftLabel));
            }
            case ALTGR: {
                EnumSet<Modifier> mods = base.modifiers.isEmpty()
                        ? EnumSet.of(Modifier.RIGHT_ALT)
                        : EnumSet.copyOf(base.modifiers);
                mods.add(Modifier.RIGHT_ALT);
                return Optional.of(new KeyAction(base.hidCode, mods, cap.altGrLabel));
            }
            case KANA:
                return Optional.empty();
            case BASE:
            default:
                return Optional.ofNullable(base);
        }
    }

    @NonNull
    public KeyAction getBaseAction() {
        return actions.get(Layer.BASE);
    }

    public boolean hasShiftLayer() {
        return actions.containsKey(Layer.SHIFT) || cap.shiftLabel != null;
    }

    public boolean hasAltGrLayer() {
        return actions.containsKey(Layer.ALTGR) || cap.altGrLabel != null;
    }

    @Override
    public String toString() {
        return "KeyBinding{" +
                "primaryHid=0x" + Integer.toHexString(primaryHidCode) +
                ", cap=" + cap +
                ", actions=" + actions +
                '}';
    }

    // ==================== Builder ====================

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private int primaryHidCode;
        private KeyCapInfo cap;
        private final Map<Layer, KeyAction> actions = new EnumMap<>(Layer.class);

        public Builder primaryHidCode(int hidCode) {
            this.primaryHidCode = hidCode;
            return this;
        }

        public Builder cap(KeyCapInfo cap) {
            this.cap = cap;
            return this;
        }

        public Builder cap(String primaryLabel, String shiftLabel, String altGrLabel, String kanaLabel) {
            this.cap = new KeyCapInfo(primaryLabel, shiftLabel, altGrLabel, kanaLabel);
            return this;
        }

        public Builder action(Layer layer, KeyAction action) {
            this.actions.put(layer, action);
            return this;
        }

        public Builder baseAction(KeyAction action) {
            return action(Layer.BASE, action);
        }

        public Builder shiftAction(KeyAction action) {
            return action(Layer.SHIFT, action);
        }

        public Builder altGrAction(KeyAction action) {
            return action(Layer.ALTGR, action);
        }

        /**
         * Creates a KeyBinding for a simple character key.
         */
        public static KeyBinding simpleKey(int hidCode, String label, String shiftLabel) {
            return builder()
                    .primaryHidCode(hidCode)
                    .cap(label, shiftLabel, null, null)
                    .baseAction(KeyAction.simple(hidCode, label))
                    .shiftAction(shiftLabel != null
                            ? KeyAction.withModifiers(hidCode, shiftLabel, Modifier.LEFT_SHIFT)
                            : KeyAction.simple(hidCode, label))
                    .build();
        }

        /**
         * Creates a KeyBinding for a letter key (lowercase BASE, uppercase SHIFT).
         */
        public static KeyBinding letterKey(int hidCode, String label) {
            String upper = label.toUpperCase(Locale.ROOT);
            String lower = label.toLowerCase(Locale.ROOT);
            return builder()
                    .primaryHidCode(hidCode)
                    .cap(upper, null, null, null)
                    .baseAction(KeyAction.simple(hidCode, lower))
                    .shiftAction(KeyAction.withModifiers(hidCode, upper, Modifier.LEFT_SHIFT))
                    .build();
        }

        /**
         * Creates a KeyBinding for a modifier-only key (no character output).
         */
        public static KeyBinding modifierKey(int hidCode, String label) {
            return builder()
                    .primaryHidCode(hidCode)
                    .cap(KeyCapInfo.primaryOnly(label))
                    .baseAction(KeyAction.modifier(hidCode))
                    .build();
        }

        public KeyBinding build() {
            if (cap == null) {
                throw new IllegalStateException("KeyCapInfo is required");
            }
            return new KeyBinding(primaryHidCode, cap, actions);
        }
    }
}