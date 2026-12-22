package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Immutable per-language key table: physical position (HID usage) to the four character
 * levels, plus the dead-key declarations needed to compose accented characters.
 *
 * <p>The table is the single source of truth for both sides of the pipeline:
 * <ul>
 *   <li>display - {@link KeyCapModel} copies the labels onto the on-screen key caps;</li>
 *   <li>sending - {@code KeyReportTranslator} uses the reverse index to turn a character
 *       into an ordered list of {@link KeyStroke}s.</li>
 * </ul>
 *
 * <p>Invariants enforced at build time:
 * <ul>
 *   <li>a declared dead key must sit on a level whose character equals the accent;</li>
 *   <li>two different characters may not share the same (hid, modifiers) pair;</li>
 *   <li>no table instance is mutated after {@link Builder#build()}.</li>
 * </ul>
 */
public final class LayoutTable {

    /**
     * Unicode combining mark (U+0300–U+036F) → spacing accent character mapping.
     * <p>When a character like {@code ô} is decomposed (NFD), it becomes {@code o + U+0302}.
     * The combining mark U+0302 is mapped to the spacing accent {@code ^}, which is what
     * a keyboard layout prints on a dead key. The reverse map is {@link #COMBINING_OF_ACCENT}.
     */
    private static final Map<Integer, Character> SPACING_ACCENT = new HashMap<>();

    /**
     * Spacing accent → combining mark mapping (reverse of {@link #SPACING_ACCENT}).
     * <p>Used during composition: when the user presses dead key {@code ^} then {@code o},
     * the table looks up {@code '^'} here to get U+0302, then canonical composition
     * produces {@code ô} (U+00F4).
     */
    private static final Map<Character, Character> COMBINING_OF_ACCENT = new HashMap<>();

    // Unicode Combining Diacritical Marks (U+0300–U+036F) to spacing accent equivalents.
    // These combining marks do not occupy space on their own; the spacing accent is what
    // the user sees on a dead key and what the host OS uses to compose accented letters.
    static {
        register(0x0300, '`'); // grave accent:         à, è, ù
        register(0x0301, '´'); // acute accent:         á, é, í
        register(0x0302, '^'); // circumflex:           â, ê, ô
        register(0x0303, '~'); // tilde:                ã, ñ, õ
        register(0x0304, '¯'); // macron:               ā, ē, ī
        register(0x0306, '˘'); // breve:                ă, ĕ, ĭ
        register(0x0307, '˙'); // dot above:            ė, ị, ȯ
        register(0x0308, '¨'); // diaeresis (umlaut):   ä, ë, ö
        register(0x030A, '˚'); // ring above:           å, ů
        register(0x030B, '˝'); // double acute:         ő, ű
        register(0x030C, 'ˇ'); // caron (háček):        č, ď, ě
        register(0x0327, '¸'); // cedilla:              ç, ş
        register(0x0328, '˛'); // ogonek:               ą, ę, į
    }

    private static void register(int combining, char spacing) {
        SPACING_ACCENT.put(combining, spacing);
        COMBINING_OF_ACCENT.put(spacing, (char) combining);
    }

    /** A single-position dead key: pressing it arms the accent for the next key. */
    public static final class DeadKey {
        public final int hid;
        public final int level;
        public final char accent;
        public final KeyStroke stroke;

        DeadKey(int hid, int level, char accent) {
            this.hid = hid;
            this.level = level;
            this.accent = accent;
            this.stroke = new KeyStroke(LayoutCell.modifiersForLevel(level), hid);
        }
    }

    private final LayoutId id;
    private final Map<Integer, LayoutCell> cells;
    private final Map<Integer, DeadKey> deadKeysByHidLevel;
    private final Map<Character, DeadKey> deadKeysByAccent;
    private final Map<Integer, KeyStroke[]> directStrokes;
    private final List<Character> duplicateCharacters;
    private final Map<Character, List<Character>> compositions;
    /** Lazily built view of {@link #directStrokes} keys; the table is read-only after build. */
    private volatile List<Character> charactersCache;
    /** Per-base memoized dead-key compositions; the derivation only depends on this table. */
    private final Map<Character, List<Character>> compositionsForBaseCache =
            new ConcurrentHashMap<>();
    /** Per-base memoized precomposed variants already present in this table. */
    private final Map<Character, List<Character>> accentedVariantsCache = new ConcurrentHashMap<>();
    /**
     * Unicode normalization is expensive on Android (ICU calls allocate and show up in ANR
     * traces when key caps are rebuilt), and the same characters are decomposed over and
     * over across every cell and every table rebuild. Cache the decompositions globally.
     */
    private static final Map<Character, String> NFD_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, String> NFC_PAIR_CACHE = new ConcurrentHashMap<>();

    private LayoutTable(LayoutId id,
                        Map<Integer, LayoutCell> cells,
                        Map<Integer, DeadKey> deadKeysByHidLevel,
                        Map<Character, DeadKey> deadKeysByAccent,
                        Map<Integer, KeyStroke[]> directStrokes,
                        List<Character> duplicateCharacters,
                        Map<Character, List<Character>> compositions) {
        this.id = id;
        this.cells = Collections.unmodifiableMap(cells);
        this.deadKeysByHidLevel = Collections.unmodifiableMap(deadKeysByHidLevel);
        this.deadKeysByAccent = Collections.unmodifiableMap(deadKeysByAccent);
        this.directStrokes = Collections.unmodifiableMap(directStrokes);
        this.duplicateCharacters = Collections.unmodifiableList(duplicateCharacters);
        this.compositions = Collections.unmodifiableMap(compositions);
    }

    @NonNull
    public LayoutId id() {
        return id;
    }

    /**
     * Characters printed on more than one position. Harmless at runtime (the first
     * declaration wins) but asserted by the golden tests so a typo cannot slip through.
     */
    @NonNull
    public List<Character> duplicateCharacters() {
        return duplicateCharacters;
    }

    /**
     * Characters the dead key at {@code (hid, level)} can compose, in table order, e.g.
     * {@code â ê î ô û} for the circumflex.
     *
     * <p>The on-screen overlay offers these as long-press candidates, so a touch user gets
     * {@code â} by holding {@code ^} instead of pressing two keys in sequence.
     */
    @NonNull
    public List<Character> compositionsForDeadKeyAt(int hid, int level) {
        DeadKey dead = deadKeyAt(hid, level);
        if (dead == null) {
            return Collections.emptyList();
        }
        List<Character> list = compositions.get(dead.accent);
        return list == null ? Collections.<Character>emptyList() : Collections.unmodifiableList(list);
    }

    /**
     * Characters the table's declared dead keys produce from {@code baseChar}, e.g. for
     * {@code 'a'} on a French table: {@code à â ä ã}. This is what lets a touch user hold
     * {@code a} instead of pressing a dead key and then {@code a}.
     */
    @NonNull
    public List<Character> compositionsForBase(char baseChar) {
        if (baseChar == 0 || deadKeysByAccent.isEmpty()) {
            return Collections.emptyList();
        }
        List<Character> cached = compositionsForBaseCache.get(baseChar);
        if (cached != null) {
            return cached;
        }
        List<Character> out = new ArrayList<>();
        for (Character accent : deadKeysByAccent.keySet()) {
            Character mark = COMBINING_OF_ACCENT.get(accent);
            if (mark == null) {
                continue;
            }
            String nfc = nfc(baseChar, mark.charValue());
            if (nfc.length() != 1) {
                continue;
            }
            char candidate = nfc.charAt(0);
            if (candidate != baseChar && composeWith(candidate, deadKeysByAccent, directStrokes) != null) {
                out.add(Character.valueOf(candidate));
            }
        }
        List<Character> result =
                out.isEmpty()
                        ? Collections.<Character>emptyList()
                        : Collections.unmodifiableList(out);
        compositionsForBaseCache.put(baseChar, result);
        return result;
    }

    /**
     * Precomposed characters already printed by this table whose NFD decomposition is
     * {@code baseChar} plus one combining mark, e.g. {@code é è} for {@code 'e'}. Memoized so
     * rebuilding the key caps does not renormalize the whole character set for every cell.
     */
    @NonNull
    public List<Character> accentedVariantsOf(char baseChar) {
        if (baseChar == 0) {
            return Collections.emptyList();
        }
        List<Character> cached = accentedVariantsCache.get(baseChar);
        if (cached != null) {
            return cached;
        }
        List<Character> out = new ArrayList<>();
        for (Character variant : characters()) {
            char c = variant.charValue();
            if (c == baseChar) {
                continue;
            }
            String decomposed = nfd(c);
            if (decomposed.length() == 2
                    && decomposed.charAt(0) == baseChar
                    && Character.getType(decomposed.charAt(1)) == Character.NON_SPACING_MARK) {
                out.add(variant);
            }
        }
        List<Character> result =
                out.isEmpty()
                        ? Collections.<Character>emptyList()
                        : Collections.unmodifiableList(out);
        accentedVariantsCache.put(baseChar, result);
        return result;
    }

    /**
     * NFD decomposition of a single BMP character, cached across tables. Composition checks run
     * once per key cap candidate and per typed character, so the cache turns thousands of ICU
     * calls into map lookups.
     */
    @NonNull
    static String nfd(char c) {
        String cached = NFD_CACHE.get(c);
        if (cached == null) {
            cached = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
            NFD_CACHE.put(c, cached);
        }
        return cached;
    }

    /** NFC composition of {@code base} plus one combining {@code mark}, cached across tables. */
    @NonNull
    private static String nfc(char base, char mark) {
        int key = (base << 16) | mark;
        String cached = NFC_PAIR_CACHE.get(key);
        if (cached == null) {
            cached = Normalizer.normalize(base + String.valueOf(mark), Normalizer.Form.NFC);
            NFC_PAIR_CACHE.put(key, cached);
        }
        return cached;
    }

    /** Characters this table can produce without composition, in declaration order. */
    @NonNull
    public List<Character> characters() {
        List<Character> cache = charactersCache;
        if (cache == null) {
            List<Character> chars = new ArrayList<>(directStrokes.size());
            for (Integer codePoint : directStrokes.keySet()) {
                chars.add(Character.valueOf((char) codePoint.intValue()));
            }
            cache = Collections.unmodifiableList(chars);
            charactersCache = cache;
        }
        return cache;
    }

    @Nullable
    public LayoutCell cell(int hid) {
        return cells.get(hid);
    }

    @NonNull
    public Collection<LayoutCell> cells() {
        return cells.values();
    }

    public int cellCount() {
        return cells.size();
    }

    @Nullable
    public DeadKey deadKeyAt(int hid, int level) {
        return deadKeysByHidLevel.get(deadKeyKey(hid, level));
    }

    public boolean isDeadKeyLevel(int hid, int level) {
        return deadKeysByHidLevel.containsKey(deadKeyKey(hid, level));
    }

    /** Dead-key accents this table can produce, in declaration order. */
    @NonNull
    public Collection<Character> deadKeyAccents() {
        return deadKeysByAccent.keySet();
    }

    /**
     * Direct level lookup: the character is printed on some level of some key.
     *
     * @return the single stroke that produces it, or {@code null} when not directly available
     */
    @Nullable
    public KeyStroke[] directStrokes(char c) {
        KeyStroke[] found = directStrokes.get((int) c);
        return found == null ? null : found.clone();
    }

    /**
     * Full resolution used by the toReports layer: a declared dead-key accent first (committed
     * with Space so it never leaves the host armed), then dead-key composition derived from
     * Unicode canonical decomposition, then the direct level as fallback.
     *
     * <p>Composition is preferred over direct strokes for accented letters because when the
     * user has Shift (or AltGr) locked, the modifier must apply to the base letter — not to
     * the symbol key that happens to print the accented character. For example, French `à`
     * sits on the number-row key that produces `0` with Shift; if we sent that key with
     * locked Shift, the host would receive `0` instead of `À`.
     *
     * @return one or two strokes, or {@code null} when this layout cannot produce the character
     */
    @Nullable
    public KeyStroke[] resolve(char c) {
        // A printed accent is the host's dead key no matter which cell prints it. French puts
        // `^` on AltGr+9 as well as on the dedicated key, and sending that report on its own
        // leaves the host armed, so the next letter gets swallowed. Committing with Space first
        // keeps the standalone accent a complete, self-contained sequence.
        DeadKey lone = deadKeysByAccent.get(c);
        if (lone != null) {
            return new KeyStroke[] { lone.stroke, new KeyStroke(0, HID_SPACE) };
        }
        // Prefer dead-key composition so locked modifiers (Shift/AltGr) apply to the base letter.
        KeyStroke[] composed = compose(c);
        if (composed != null) {
            return composed;
        }
        KeyStroke[] direct = directStrokes(c);
        if (direct != null) {
            return direct;
        }
        return null;
    }

    /**
     * Dead-key composition. {@code 'ô'} decomposes to {@code 'o' + U+0302}; when the table
     * declares {@code '^'} as a dead key and {@code 'o'} is a plain level character the
     * result is {@code [dead '^', 'o']}. Uppercase works the same way through Shift.
     */
    @Nullable
    public KeyStroke[] compose(char c) {
        KeyStroke[] composed = composeWith(c, deadKeysByAccent, directStrokes);
        if (composed != null) {
            return composed;
        }
        DeadKey lone = deadKeysByAccent.get(c);
        if (lone == null) {
            return null;
        }
        // The accent on its own ({@code ~}, {@code ¨}): press the dead key, then Space. Every
        // host commits a standalone accent that way, so the character stays sendable.
        return new KeyStroke[] { lone.stroke, new KeyStroke(0, HID_SPACE) };
    }

    /** Space, used to commit a dead key that no letter follows. */
    public static final int HID_SPACE = 0x2C;

    /** Body of {@link #compose(char)}, shared with the construction-time reverse index. */
    @Nullable
    private static KeyStroke[] composeWith(char c, Map<Character, DeadKey> byAccent,
                                           Map<Integer, KeyStroke[]> direct) {
        if (byAccent.isEmpty()) {
            return null;
        }
        String decomposed = nfd(c);
        if (decomposed.length() != 2) {
            // Only single-mark compositions are supported; two-mark characters stay unsupported
            // instead of risking a wrong sequence on the host.
            return null;
        }
        char baseChar = decomposed.charAt(0);
        char mark = decomposed.charAt(1);
        if (Character.getType(mark) != Character.NON_SPACING_MARK) {
            return null;
        }
        Character spacing = SPACING_ACCENT.get((int) mark);
        if (spacing == null) {
            return null;
        }
        DeadKey dead = byAccent.get(spacing);
        if (dead == null) {
            return null;
        }
        KeyStroke[] baseStrokes = direct.get((int) baseChar);
        if (baseStrokes == null) {
            return null;
        }
        KeyStroke[] out = new KeyStroke[1 + baseStrokes.length];
        out[0] = dead.stroke;
        System.arraycopy(baseStrokes, 0, out, 1, baseStrokes.length);
        return out;
    }

    private static int deadKeyKey(int hid, int level) {
        return (hid << 2) | (level & 0x03);
    }

    /**
     * Orders composed characters so the ones a European layout actually uses come first: every
     * accent in daily use is precomposed in the Latin-1 range, while the Extended-A/B letters
     * ({@code ĵ}, {@code ẑ}) are curiosities. The long-press grid only has 19 slots, so the
     * curiosity must never push {@code ü} out of it.
     */
    private static final Comparator<Character> COMMON_ACCENTS_FIRST = new Comparator<Character>() {
        @Override
        public int compare(Character a, Character b) {
            int groupA = a.charValue() > 0xFF ? 1 : 0;
            int groupB = b.charValue() > 0xFF ? 1 : 0;
            if (groupA != groupB) {
                return groupA - groupB;
            }
            return a.compareTo(b);
        }
    };

    @NonNull
    public static Builder builder(@NonNull LayoutId id) {
        return new Builder(id);
    }

    /** Mutable builder; not thread-safe and only used while registering tables. */
    public static final class Builder {

        private final LayoutId id;
        private final Map<Integer, LayoutCell> cells = new LinkedHashMap<>();
        private final Map<Integer, DeadKey> deadKeysByHidLevel = new HashMap<>();
        private final Map<Character, DeadKey> deadKeysByAccent = new LinkedHashMap<>();

        private Builder(LayoutId id) {
            this.id = id;
        }

        @NonNull
        public Builder cell(int hid, char base, char shift) {
            return cell(hid, base, shift, (char) 0, (char) 0, (String) null, null);
        }

        @NonNull
        public Builder cell(int hid, char base, char shift, char altGr, char altGrShift) {
            return cell(hid, base, shift, altGr, altGrShift, (String) null, null);
        }

        /** Two-level cell that also carries its phone convenience candidates and corner glyph. */
        @NonNull
        public Builder cell(int hid, char base, char shift,
                            @Nullable String alternates, @Nullable String cornerHint) {
            return cell(hid, base, shift, (char) 0, (char) 0, alternates, cornerHint);
        }

        @NonNull
        public Builder cell(int hid, char base, char shift, char altGr, char altGrShift,
                            @Nullable String alternates, @Nullable String cornerHint) {
            return cell(hid, base, shift, altGr, altGrShift,
                    LayoutCell.parseAlternates(alternates), cornerHint);
        }

        /**
         * Candidate overload for a cell whose list contains the comma separator itself
         * (e.g. German's {@code , . ; :} cluster).
         */
        @NonNull
        public Builder cell(int hid, char base, char shift, char altGr, char altGrShift,
                            @Nullable String[] alternates, @Nullable String cornerHint) {
            return cell(hid, base, shift, altGr, altGrShift,
                    alternates == null ? null : java.util.Arrays.asList(alternates), cornerHint);
        }

        @NonNull
        private Builder cell(int hid, char base, char shift, char altGr, char altGrShift,
                            @Nullable java.util.List<String> alternates, @Nullable String cornerHint) {
            LayoutCell existing = cells.get(hid);
            if (existing != null) {
                throw new IllegalArgumentException(
                        id.prefId() + ": duplicate HID position 0x" + Integer.toHexString(hid));
            }
            cells.put(hid, new LayoutCell(hid, base, shift, altGr, altGrShift, alternates, cornerHint));
            return this;
        }

        /**
         * Declares that {@code level} on {@code hid} is a dead key for {@code accent}.
         * The cell must already exist and its character on that level must equal the accent,
         * which keeps the "key cap equals host output" invariant honest.
         */
        @NonNull
        public Builder dead(int hid, int level, char accent) {
            LayoutCell cell = cells.get(hid);
            if (cell == null) {
                throw new IllegalArgumentException(
                        id.prefId() + ": dead key on undefined HID 0x" + Integer.toHexString(hid));
            }
            if (cell.charAt(level) != accent) {
                throw new IllegalArgumentException(id.prefId() + ": dead key accent '" + accent
                        + "' does not match level character of HID 0x" + Integer.toHexString(hid));
            }
            int key = deadKeyKey(hid, level);
            DeadKey existing = deadKeysByHidLevel.get(key);
            if (existing != null) {
                throw new IllegalArgumentException(id.prefId() + ": duplicate dead key on HID 0x"
                        + Integer.toHexString(hid) + " level " + level);
            }
            DeadKey other = deadKeysByAccent.get(accent);
            if (other != null) {
                throw new IllegalArgumentException(id.prefId() + ": duplicate dead key accent '"
                        + accent + "'");
            }
            DeadKey dead = new DeadKey(hid, level, accent);
            deadKeysByHidLevel.put(key, dead);
            deadKeysByAccent.put(accent, dead);
            return this;
        }

        @NonNull
        public LayoutTable build() {
            // LinkedHashMap keeps declaration order, which the overlay relies on when it offers
            // dead-key compositions as long-press candidates.
            Map<Integer, KeyStroke[]> direct = new LinkedHashMap<>();
            List<Character> duplicates = new ArrayList<>();
            for (LayoutCell cell : cells.values()) {
                for (int level = LayoutCell.LEVEL_BASE; level <= LayoutCell.LEVEL_ALTGR_SHIFT; level++) {
                    char c = cell.charAt(level);
                    if (c == 0 || deadKeysByHidLevel.containsKey(deadKeyKey(cell.hid, level))) {
                        continue;
                    }
                    KeyStroke stroke = new KeyStroke(LayoutCell.modifiersForLevel(level), cell.hid);
                    KeyStroke[] previous = direct.get((int) c);
                    if (previous == null) {
                        direct.put((int) c, new KeyStroke[] {stroke});
                    } else if (!previous[0].equals(stroke)) {
                        // Same character on two positions: keep the first declaration, which is
                        // the one the overlay also prints first. Surfaced for unit tests.
                        duplicates.add(c);
                    }
                }
            }
            return new LayoutTable(id, cells, deadKeysByHidLevel, deadKeysByAccent, direct,
                    duplicates, buildCompositions(deadKeysByAccent, direct));
        }

        /**
         * Reverse index: each dead-key accent to every character it can compose, in table order.
         *
         * <p>The characters are generated, not filtered: {@code â} is not printed anywhere on a
         * French keyboard, it only exists as {@code ^} followed by {@code a}. So for every accent
         * and every base character the table can type, the candidate is built with canonical
         * composition and then verified through {@link #composeWith}, which is the same code path
         * the sender uses. A candidate that survives here is exactly a candidate the host can
         * produce.
         */
        private static Map<Character, List<Character>> buildCompositions(
                Map<Character, DeadKey> byAccent, Map<Integer, KeyStroke[]> direct) {
            Map<Character, List<Character>> out = new LinkedHashMap<>();
            for (Character accent : byAccent.keySet()) {
                out.put(accent, new ArrayList<Character>());
            }
            if (out.isEmpty()) {
                return out;
            }
            for (Map.Entry<Character, DeadKey> entry : byAccent.entrySet()) {
                Character mark = COMBINING_OF_ACCENT.get(entry.getKey());
                if (mark == null) {
                    continue;
                }
                List<Character> composed = out.get(entry.getKey());
                for (Integer codePoint : direct.keySet()) {
                    char baseChar = (char) codePoint.intValue();
                    String nfc = nfc(baseChar, mark.charValue());
                    if (nfc.length() != 1) {
                        continue;
                    }
                    char candidate = nfc.charAt(0);
                    if (candidate == baseChar || composed.contains(Character.valueOf(candidate))) {
                        continue;
                    }
                    KeyStroke[] strokes = composeWith(candidate, byAccent, direct);
                    if (strokes != null && strokes.length >= 2
                            && strokes[0].equals(entry.getValue().stroke)) {
                        composed.add(Character.valueOf(candidate));
                    }
                }
                Collections.sort(composed, COMMON_ACCENTS_FIRST);
            }
            return out;
        }
    }
}
