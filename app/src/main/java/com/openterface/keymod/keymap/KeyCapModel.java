package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What one on-screen key cap shows for a physical position.
 *
 * <p>This is the display half of the pipeline: {@link LayoutTable} says what the host receives,
 * and the model says what the cap prints. Keeping the two in one place is what stops the old
 * failure mode where the cap showed {@code z} while the host received {@code w}.
 *
 * <p>Long-press candidates are derived rather than hand-written:
 * <ul>
 *   <li>a cell that declares {@code alternates} owns them outright - that is how the phone
 *       frame keeps its folded number row and its convenience symbols;</li>
 *   <li>otherwise the candidates are the non-base levels of the key (AltGr first, because a
 *       touch user has no other way to reach them) followed by everything the key's dead keys
 *       can compose, so {@code ^} offers {@code â ê î ô û} without a two-key sequence;</li>
 *   <li>the capital of every accented letter among them follows at the end, so holding
 *       {@code a} also gives {@code À Â Ä Ã} - the frame's Shift level only produces the
 *       unaccented {@code A}, and the dead keys sit on positions no frame draws.</li>
 * </ul>
 * A character only becomes a candidate when {@link LayoutTable#resolve(char)} can actually
 * produce it, which keeps the promise that everything visible is sendable.
 */
public final class KeyCapModel {

    /**
     * Candidates the long-press grid can show (see {@code AlternatePopupGeometry.SLOT_COUNT}).
     * Anything beyond this is dropped instead of being silently reordered.
     */
    public static final int MAX_CANDIDATES = 19;

    /**
     * Accented letters outside Latin-1 ({@code ĝ}, {@code ŝ}, {@code ẑ}) are technically
     * composable through a dead key, but no supported layout uses them, and on a one-row popup
     * they push {@code é}, {@code ü}, {@code ç} out of the six visible slots. Derivation stops at
     * Latin-1; those curiosities stay reachable through the two-key dead-key sequence.
     */
    private static final char LAST_COMMON_ACCENT = '\u00FF';

    /**
     * Capitals reach further than their lowercase forms: {@code Ÿ} sits at U+0178, outside
     * Latin-1, while every other capital this derivation produces is inside it. Stopping at the
     * end of Latin Extended-A still keeps the curiosities ({@code ẑ}, {@code ŝ}) out.
     */
    private static final char LAST_COMMON_ACCENT_CAPITAL = '\u017F';

    /** Base level character; {@code null} means "leave the frame's value alone". */
    @Nullable public final String label;

    /** Shift level character, printed on the upper half of the cap. */
    @Nullable public final String shiftLabel;

    /** AltGr level character, the only level without a second way in on a touch screen. */
    @Nullable public final String altGrHint;

    /**
     * Kana glyph shown while the Japanese table is in kana mode. Kana is host state rather than
     * table data, so it is passed in by the interaction layer and stays {@code null} elsewhere.
     */
    @Nullable public final String kanaLabel;

    /** Small corner glyph shown on the cap. */
    @Nullable public final String cornerHint;

    /** Long-press candidates in grid order; never {@code null}, possibly empty. */
    @NonNull public final List<String> candidates;

    private KeyCapModel(@Nullable String label, @Nullable String shiftLabel,
                        @Nullable String altGrHint, @Nullable String kanaLabel,
                        @Nullable String cornerHint, @NonNull List<String> candidates) {
        this.label = label;
        this.shiftLabel = shiftLabel;
        this.altGrHint = altGrHint;
        this.kanaLabel = kanaLabel;
        this.cornerHint = cornerHint;
        this.candidates = candidates;
    }

    /**
     * @return the model for {@code hid}, or {@code null} when the table has no cell there
     *         (a function key, a modifier, or a position this layout does not use)
     */
    @Nullable
    public static KeyCapModel forHid(@NonNull LayoutTable table, int hid) {
        return forHid(table, hid, null);
    }

    /**
     * Same as {@link #forHid(LayoutTable, int)}, with the kana glyph supplied by the caller for
     * tables whose kana layer lives in host state instead of table data.
     */
    @Nullable
    public static KeyCapModel forHid(@NonNull LayoutTable table, int hid,
                                     @Nullable String kanaLabel) {
        LayoutCell cell = table.cell(hid);
        if (cell == null) {
            return null;
        }
        List<String> candidates = deriveCandidates(table, cell);
        String corner = cell.cornerHint;
        if (corner == null) {
            // The cap already prints the base and Shift characters, so a badge repeating them is
            // noise. Advertise the first candidate that adds something instead, or nothing at all
            // when the only candidate is the Shift level.
            for (String candidate : candidates) {
                if (!candidate.equalsIgnoreCase(String.valueOf(cell.base))
                        && !candidate.equalsIgnoreCase(String.valueOf(cell.shift))) {
                    corner = candidate;
                    break;
                }
            }
        }
        return new KeyCapModel(single(cell.base), single(cell.shift), single(cell.altGr),
                kanaLabel, corner, Collections.unmodifiableList(candidates));
    }

    /** Long-press candidates for one cell, in the order the grid fills its slots. */
    @NonNull
    static List<String> deriveCandidates(@NonNull LayoutTable table, @NonNull LayoutCell cell) {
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
            if (composed <= LAST_COMMON_ACCENT) {
                addIfSendable(table, cell, out, composed);
            }
        }
        // A key that is itself a dead key offers what it composes, so `^` can produce `â` and
        // `¨` (its Shift level) can produce `ü`. Lowercase goes first: capitals only fill the
        // slots that are left, so an accent composing ten lowercase letters still shows all ten.
        List<Character> composed = new ArrayList<>();
        for (int level = LayoutCell.LEVEL_BASE; level <= LayoutCell.LEVEL_ALTGR_SHIFT; level++) {
            composed.addAll(table.compositionsForDeadKeyAt(cell.hid, level));
        }
        for (char c : composed) {
            if (!Character.isUpperCase(c) && c <= LAST_COMMON_ACCENT) {
                addIfSendable(table, cell, out, c);
            }
        }
        for (char c : composed) {
            if (Character.isUpperCase(c) && c <= LAST_COMMON_ACCENT) {
                addIfSendable(table, cell, out, c);
            }
        }
        addCapitalsOfAccents(table, cell, out);
        return out;
    }

    /**
     * Offers the capital of every accented letter already in the list, so {@code a} shows
     * {@code À Â Ä Ã} next to {@code à â ä ã}. Without this pass the capitals are sendable but
     * unreachable: the dead keys that compose them sit on positions no phone frame draws, and
     * the frame's Shift level only produces the unaccented letter.
     *
     * <p>Capitals go last on purpose, the same rule the dead-key block above follows: the
     * lower-case forms are what a reader looks for first, so they own the leading slots.
     * {@link #addIfSendable} drops any capital this layout cannot compose, which keeps
     * {@code Ç} off a table that declares no cedilla dead key.
     */
    private static void addCapitalsOfAccents(@NonNull LayoutTable table, @NonNull LayoutCell cell,
                                             @NonNull List<String> out) {
        List<String> offered = new ArrayList<>(out);
        for (String token : offered) {
            if (token.length() != 1) {
                continue;
            }
            char lower = token.charAt(0);
            if (!isAccentedLowercase(lower)) {
                continue;
            }
            char capital = Character.toUpperCase(lower);
            if (capital != lower && capital <= LAST_COMMON_ACCENT_CAPITAL) {
                addIfSendable(table, cell, out, capital);
            }
        }
    }

    /** True for a single lowercase letter that carries a diacritic, e.g. {@code â}. */
    private static boolean isAccentedLowercase(char c) {
        return Character.isLowerCase(c)
                && Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).length() == 2;
    }

    /**
     * Copies the cell's declared candidate list. Empty slots were already dropped when the cell
     * was parsed: the grid fills slots in order, so a compact list reads the same.
     */
    private static void addDeclared(@NonNull LayoutCell cell, @NonNull List<String> out) {
        for (String token : cell.alternates) {
            if (!out.contains(token) && out.size() < MAX_CANDIDATES) {
                out.add(token);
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
            if (c == base || c > LAST_COMMON_ACCENT || !isAccentedVariantOf(c, base)) {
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

    @NonNull
    @Override
    public String toString() {
        return "label=" + label + " shift=" + shiftLabel + " altGr=" + altGrHint
                + " kana=" + kanaLabel + " corner=" + cornerHint + " candidates=" + candidates;
    }
}