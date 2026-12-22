package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Turns the raw {@link KeyPlan#skipped()} list into display-ready groups.
 *
 * <p>The translator records one entry per occurrence, which is what a test wants but what a
 * dialog does not: a text with five {@code ï} should read "ï ×5", not five identical lines.
 * Grouping is by {@link KeyPlan.SkipReason} so the UI can explain each cause once instead of
 * repeating it per character. Both the section order and the order inside a section follow the
 * first appearance in the input.
 */
public final class SkippedCharsReport {

    /** One distinct code point: its glyph, code point and how often it was skipped. */
    public static final class Entry {
        public final int codePoint;
        @NonNull public final String label;
        public final int count;

        Entry(int codePoint, @NonNull String label, int count) {
            this.codePoint = codePoint;
            this.label = label;
            this.count = count;
        }

        /** e.g. {@code ï (U+00EF)} or {@code ï (U+00EF) ×2}. */
        @NonNull
        public String display() {
            String base = label + " (" + formatCodePoint(codePoint) + ")";
            return count > 1 ? base + " ×" + count : base;
        }
    }

    /** All skipped code points that share one reason. */
    public static final class Section {
        @NonNull public final KeyPlan.SkipReason reason;
        @NonNull public final List<Entry> entries;
        /** Number of skipped occurrences in this section, including repeats. */
        public final int totalCount;

        Section(@NonNull KeyPlan.SkipReason reason,
                @NonNull List<Entry> entries,
                int totalCount) {
            this.reason = reason;
            this.entries = Collections.unmodifiableList(entries);
            this.totalCount = totalCount;
        }
    }

    private SkippedCharsReport() {
    }

    /** Groups skipped characters by reason, deduplicating code points within each reason. */
    @NonNull
    public static List<Section> sections(@NonNull List<KeyPlan.Skipped> skipped) {
        if (skipped.isEmpty()) {
            return Collections.emptyList();
        }
        Map<KeyPlan.SkipReason, Map<Integer, Entry>> byReason = new LinkedHashMap<>();
        Map<KeyPlan.SkipReason, Integer> totals = new LinkedHashMap<>();
        for (KeyPlan.Skipped item : skipped) {
            Map<Integer, Entry> entries =
                    byReason.computeIfAbsent(item.reason, key -> new LinkedHashMap<>());
            Entry existing = entries.get(item.codePoint);
            if (existing == null) {
                entries.put(item.codePoint, new Entry(item.codePoint, item.label, 1));
            } else {
                entries.put(
                        item.codePoint,
                        new Entry(existing.codePoint, existing.label, existing.count + 1));
            }
            Integer total = totals.get(item.reason);
            totals.put(item.reason, total == null ? 1 : total + 1);
        }
        List<Section> sections = new ArrayList<>(byReason.size());
        for (Map.Entry<KeyPlan.SkipReason, Map<Integer, Entry>> group : byReason.entrySet()) {
            sections.add(
                    new Section(
                            group.getKey(),
                            new ArrayList<>(group.getValue().values()),
                            totals.get(group.getKey())));
        }
        return Collections.unmodifiableList(sections);
    }

    /** Number of skipped occurrences in {@code skipped}, including repeats. */
    public static int totalCount(@NonNull List<KeyPlan.Skipped> skipped) {
        return skipped.size();
    }

    /** Distinct skipped code points, in first-appearance order, for editor highlighting. */
    @NonNull
    public static Set<Integer> codePoints(@NonNull List<KeyPlan.Skipped> skipped) {
        Set<Integer> result = new LinkedHashSet<>();
        for (KeyPlan.Skipped item : skipped) {
            result.add(item.codePoint);
        }
        return Collections.unmodifiableSet(result);
    }

    /** {@code U+00EF} style notation; always at least four digits so columns line up. */
    @NonNull
    public static String formatCodePoint(int codePoint) {
        return String.format(Locale.ROOT, "U+%04X", codePoint);
    }
}
