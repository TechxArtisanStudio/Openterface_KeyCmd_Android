package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns one {@link LayoutTable} row into the four strings an on-screen key cap needs.
 *
 * <p>This is the display half of the pipeline: {@code LayoutTable} says what a physical position
 * produces, and the overlay paints it. Keeping the two in one place is what stops the old
 * failure mode where the cap showed {@code z} while the host received {@code w}.
 *
 * <p>Long-press candidates are derived rather than hand-written:
 * <ul>
 *   <li>a cell that declares {@code alternates} owns them outright - that is how the phone
 *       frame keeps its folded number row and its convenience symbols;</li>
 *   <li>otherwise the candidates are the non-base levels of the key (AltGr first, because a
 *       touch user has no other way to reach them) followed by everything the key's dead keys
 *       can compose, so {@code ^} offers {@code â ê î ô û} without a two-key sequence.</li>
 * </ul>
 * A character only becomes a candidate when {@link LayoutTable#resolve(char)} can actually
 * produce it, which keeps the promise that everything visible is sendable.
 */
public final class LayoutOverlay {

    /**
     * Candidates the long-press grid can show (see {@code AlternatePopupGeometry.SLOT_COUNT}).
     * Anything beyond this is dropped instead of being silently reordered.
     */
    public static final int MAX_CANDIDATES = 19;

    /** What the key cap should display; {@code null} means "leave the frame's value alone". */
    public static final class Presentation {
        @Nullable public final String label;
        @Nullable public final String symbolLabel;
        @Nullable public final String alternates;
        @Nullable public final String cornerHint;

        Presentation(@Nullable String label, @Nullable String symbolLabel,
                     @Nullable String alternates, @Nullable String cornerHint) {
            this.label = label;
            this.symbolLabel = symbolLabel;
            this.alternates = alternates;
            this.cornerHint = cornerHint;
        }

        @NonNull
        @Override
        public String toString() {
            return "label=" + label + " symbol=" + symbolLabel
                    + " alternates=" + alternates + " corner=" + cornerHint;
        }
    }

    private LayoutOverlay() {
    }

    /**
     * @return the presentation for {@code hid}, or {@code null} when the table has no cell there
     *         (a function key, a modifier, or a position this layout does not use)
     */
    @Nullable
    public static Presentation forHid(@NonNull LayoutTable table, int hid) {
        LayoutCell cell = table.cell(hid);
        if (cell == null) {
            return null;
        }
        String alternates = deriveAlternates(table, cell);
        String corner = cell.cornerHint != null ? cell.cornerHint : firstToken(alternates);
        return new Presentation(single(cell.base), single(cell.shift), alternates, corner);
    }

    /**
     * Long-press candidates for one cell, comma separated in the format
     * {@code custom:keyAlternates} already uses.
     */
    @NonNull
    static String deriveAlternates(@NonNull LayoutTable table, @NonNull LayoutCell cell) {
        List<String> out = new ArrayList<>();
        // The table's declared candidates come first: they carry the phone frame's folded number
        // row and convenience symbols, which no derivation rule could guess.
        addDeclared(cell, out);
        // AltGr layers next: they are the only characters a touch user cannot otherwise reach.
        addIfSendable(table, cell, out, cell.altGr);
        addIfSendable(table, cell, out, cell.altGrShift);
        addIfSendable(table, cell, out, cell.shift);
        // Accented variants of this letter, whether the table prints them directly (é on the
        // 2 key) or can compose them through a dead key (â from ^ + a).
        addDirectVariants(table, cell, out);
        for (char composed : table.compositionsForBase(cell.base)) {
            addIfSendable(table, cell, out, composed);
        }
        // A key that is itself a dead key offers what it composes, so `^` can produce `â` and
        // `¨` (its Shift level) can produce `ü`. Lowercase goes first: capitals only fill the
        // slots that are left, so an accent composing ten lowercase letters still shows all ten.
        List<Character> composed = new ArrayList<>();
        for (int level = LayoutCell.LEVEL_BASE; level <= LayoutCell.LEVEL_ALTGR_SHIFT; level++) {
            composed.addAll(table.compositionsForDeadKeyAt(cell.hid, level));
        }
        for (char c : composed) {
            if (!Character.isUpperCase(c)) {
                addIfSendable(table, cell, out, c);
            }
        }
        for (char c : composed) {
            if (Character.isUpperCase(c)) {
                addIfSendable(table, cell, out, c);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (String token : out) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(token);
        }
        return sb.toString();
    }

    /**
     * Copies the cell's own candidate list, dropping the empty placeholders the XML format used
     * for slot alignment. The grid fills slots in order, so a compact list reads the same.
     */
    private static void addDeclared(@NonNull LayoutCell cell, @NonNull List<String> out) {
        String declared = cell.alternates;
        if (declared == null || declared.isEmpty()) {
            return;
        }
        int start = 0;
        for (int i = 0; i <= declared.length(); i++) {
            if (i == declared.length() || declared.charAt(i) == ',') {
                String token = declared.substring(start, i).trim();
                if (!token.isEmpty() && !out.contains(token) && out.size() < MAX_CANDIDATES) {
                    out.add(token);
                }
                start = i + 1;
            }
        }
    }

    private static void addIfSendable(@NonNull LayoutTable table, @NonNull LayoutCell cell,
                                      @NonNull List<String> out, char c) {
        if (c == 0 || c == cell.base || out.size() >= MAX_CANDIDATES) {
            return;
        }
        String token = String.valueOf(c);
        if (out.contains(token) || table.resolve(c) == null) {
            return;
        }
        out.add(token);
    }

    /**
     * Precomposed forms of the key's base letter that already exist in the table, e.g.
     * {@code é è} while reading the {@code e} cell of a French table.
     */
    private static void addDirectVariants(@NonNull LayoutTable table, @NonNull LayoutCell cell,
                                          @NonNull List<String> out) {
        char base = cell.base;
        if (base == 0) {
            return;
        }
        for (Character variant : table.characters()) {
            char c = variant.charValue();
            if (out.size() >= MAX_CANDIDATES) {
                return;
            }
            if (c == base || !isAccentedVariantOf(c, base)) {
                continue;
            }
            addIfSendable(table, cell, out, c);
        }
    }

    /** True when {@code candidate} decomposes to {@code base} plus one combining mark. */
    private static boolean isAccentedVariantOf(char candidate, char base) {
        String decomposed = Normalizer.normalize(String.valueOf(candidate), Normalizer.Form.NFD);
        return decomposed.length() == 2
                && decomposed.charAt(0) == base
                && Character.getType(decomposed.charAt(1)) == Character.NON_SPACING_MARK;
    }

    @Nullable
    private static String single(char c) {
        return c == 0 ? null : String.valueOf(c);
    }

    @Nullable
    private static String firstToken(@Nullable String alternates) {
        if (alternates == null || alternates.isEmpty()) {
            return null;
        }
        int comma = alternates.indexOf(',');
        String head = comma < 0 ? alternates : alternates.substring(0, comma);
        head = head.trim();
        return head.isEmpty() ? null : head;
    }
}
