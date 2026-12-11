package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The output of the toReports layer: an ordered, immutable list of things the sender has to do.
 *
 * <p>A plan is pure data. It contains no {@code Context}, no transport and no sleeping - the
 * translator writes {@link Action}s, the player executes them. That split is what makes the
 * whole character-to-report conversion testable on a plain JVM.
 *
 * <p>The single non-obvious concept here is the <em>unit</em>. A unit is one thing the user
 * perceives as a character or a special key press, and it is the granularity progress is
 * reported at. A dead-key composition therefore produces two strokes but still exactly one
 * unit, so the progress bar can never overshoot the character count the caller displayed.
 */
public final class KeyPlan {

    /** What the player has to do next. */
    public enum ActionKind {
        /** Send one key report, release afterwards (see {@link Action#keepModifiers}). */
        STROKE,
        /** Wait {@link Action#delayMs} milliseconds. */
        DELAY,
        /** Send an all-keys-released report. */
        RELEASE_ALL,
    }

    /** Why a character produced no output; surfaced to the UI instead of being dropped. */
    public enum SkipReason {
        /** The layout has no key for this character and no dead-key composition applies. */
        NO_MAPPING,
        /** Non-ASCII input while Unicode entry is switched off. */
        UNICODE_DISABLED,
        /** Unicode entry is available in principle but not for this code point on this OS. */
        UNSUPPORTED_OS_SEQUENCE,
    }

    /** One executable step. */
    public static final class Action {
        @NonNull public final ActionKind kind;
        @Nullable public final KeyStroke stroke;
        public final int delayMs;
        /** True when executing this step completes one progress unit. */
        public final boolean endsUnit;
        /**
         * When true the player releases only the pressed key and keeps the modifier byte
         * asserted. Required by hosts that watch for a held modifier across several keys
         * (macOS Unicode Hex Input, Windows Alt codes).
         */
        public final boolean keepModifiers;

        private Action(@NonNull ActionKind kind, @Nullable KeyStroke stroke, int delayMs,
                       boolean endsUnit, boolean keepModifiers) {
            this.kind = kind;
            this.stroke = stroke;
            this.delayMs = delayMs;
            this.endsUnit = endsUnit;
            this.keepModifiers = keepModifiers;
        }

        @NonNull
        @Override
        public String toString() {
            switch (kind) {
                case DELAY:
                    return "wait(" + delayMs + ")";
                case RELEASE_ALL:
                    return "releaseAll";
                case STROKE:
                default:
                    return stroke + (keepModifiers ? " held" : "") + (endsUnit ? " [unit]" : "");
            }
        }
    }

    /** A character the plan cannot produce, kept so callers can tell the user about it. */
    public static final class Skipped {
        public final int codePoint;
        @NonNull public final String label;
        @NonNull public final SkipReason reason;

        Skipped(int codePoint, @NonNull String label, @NonNull SkipReason reason) {
            this.codePoint = codePoint;
            this.label = label;
            this.reason = reason;
        }

        @NonNull
        @Override
        public String toString() {
            return "'" + label + "' U+" + Integer.toHexString(codePoint) + " (" + reason + ")";
        }
    }

    private final List<Action> actions;
    private final List<Skipped> skipped;
    private final int units;

    private KeyPlan(List<Action> actions, List<Skipped> skipped, int units) {
        this.actions = Collections.unmodifiableList(actions);
        this.skipped = Collections.unmodifiableList(skipped);
        this.units = units;
    }

    /** Steps in execution order. */
    @NonNull
    public List<Action> actions() {
        return actions;
    }

    /** Characters that produced nothing, in input order. Empty for a fully typed plan. */
    @NonNull
    public List<Skipped> skipped() {
        return skipped;
    }

    /** Number of progress units; equals the number of actions whose {@code endsUnit} is set. */
    public int units() {
        return units;
    }

    /** Number of actual key presses (a dead-key pair counts as two). */
    public int strokeCount() {
        int count = 0;
        for (Action action : actions) {
            if (action.kind == ActionKind.STROKE) {
                count++;
            }
        }
        return count;
    }

    public boolean isEmpty() {
        return actions.isEmpty() && skipped.isEmpty();
    }

    @NonNull
    public static Builder builder() {
        return new Builder();
    }

    /** Mutable accumulator; not thread-safe and never shared outside one translation. */
    public static final class Builder {

        private final List<Action> actions = new ArrayList<>();
        private final List<Skipped> skipped = new ArrayList<>();
        private int units;

        private Builder() {
        }

        /** Adds a key press that belongs to the unit currently being built. */
        @NonNull
        public Builder stroke(@NonNull KeyStroke stroke) {
            return addStroke(stroke, false, false);
        }

        /** Adds a key press and closes the current progress unit with it. */
        @NonNull
        public Builder endUnit(@NonNull KeyStroke stroke) {
            return addStroke(stroke, true, false);
        }

        /** Adds a key press that keeps its modifier byte asserted afterwards. */
        @NonNull
        public Builder chord(@NonNull KeyStroke stroke) {
            return addStroke(stroke, false, true);
        }

        /** Adds a modifier-holding key press and closes the current unit with it. */
        @NonNull
        public Builder endUnitHeld(@NonNull KeyStroke stroke) {
            return addStroke(stroke, true, true);
        }

        private Builder addStroke(@NonNull KeyStroke stroke, boolean endsUnit, boolean keep) {
            if (endsUnit) {
                units++;
            }
            actions.add(new Action(ActionKind.STROKE, stroke, 0, endsUnit, keep));
            return this;
        }

        /** Adds every stroke and closes the unit with the last one. */
        @NonNull
        public Builder unit(@NonNull KeyStroke... strokes) {
            if (strokes.length == 0) {
                return this;
            }
            for (int i = 0; i < strokes.length - 1; i++) {
                stroke(strokes[i]);
            }
            return endUnit(strokes[strokes.length - 1]);
        }

        /** Adds every stroke and closes the unit with the last one. */
        @NonNull
        public Builder unit(@NonNull List<KeyStroke> strokes) {
            if (strokes.isEmpty()) {
                return this;
            }
            for (int i = 0; i < strokes.size() - 1; i++) {
                stroke(strokes.get(i));
            }
            return endUnit(strokes.get(strokes.size() - 1));
        }

        /** Inserts a pause between steps; never counts as a unit. */
        @NonNull
        public Builder delay(int millis) {
            if (millis > 0) {
                actions.add(new Action(ActionKind.DELAY, null, millis, false, false));
            }
            return this;
        }

        /** Sends an all-keys-released report, dropping any held modifier. */
        @NonNull
        public Builder releaseAll() {
            actions.add(new Action(ActionKind.RELEASE_ALL, null, 0, false, false));
            return this;
        }

        /** Records that {@code codePoint} produced nothing. */
        @NonNull
        public Builder skip(int codePoint, @NonNull String label, @NonNull SkipReason reason) {
            skipped.add(new Skipped(codePoint, label, reason));
            return this;
        }

        @NonNull
        public KeyPlan build() {
            return new KeyPlan(actions, skipped, units);
        }
    }
}
