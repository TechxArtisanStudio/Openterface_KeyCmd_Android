package com.openterface.keymod.keymap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keymap.sender.TextSender;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * The sender records one skipped entry per occurrence; the dialog must show distinct
 * characters with a count and explain each reason once.
 */
public class SkippedCharsReportTest {

    private static final List<KeyPlan.Skipped> DE_WINDOWS_SKIPPED =
            TextSender.plan(
                            "ï œ ¡ ¿ Ç Å Ø Æ —",
                            LayoutTableRegistry.table(LayoutId.DE),
                            TargetOs.WINDOWS,
                            UnicodePolicy.OFF)
                    .skipped();

    @Test
    public void germanTextOnWindowsReportsEveryUntypeableCharacter() {
        assertEquals(9, SkippedCharsReport.totalCount(DE_WINDOWS_SKIPPED));
        assertEquals(1, SkippedCharsReport.sections(DE_WINDOWS_SKIPPED).size());

        List<SkippedCharsReport.Entry> entries =
                SkippedCharsReport.sections(DE_WINDOWS_SKIPPED).get(0).entries;
        assertEquals(9, entries.size());
        assertEquals(
                Arrays.asList("ï", "œ", "¡", "¿", "Ç", "Å", "Ø", "Æ", "—"),
                Arrays.asList(
                        entries.get(0).label,
                        entries.get(1).label,
                        entries.get(2).label,
                        entries.get(3).label,
                        entries.get(4).label,
                        entries.get(5).label,
                        entries.get(6).label,
                        entries.get(7).label,
                        entries.get(8).label));
        assertEquals("ï (U+00EF)", entries.get(0).display());
        assertEquals("— (U+2014)", entries.get(8).display());
    }

    @Test
    public void repeatedCharactersCollapseIntoOneEntryWithCount() {
        KeyPlan plan =
                TextSender.plan(
                        "ï a ï", LayoutTableRegistry.table(LayoutId.DE), TargetOs.WINDOWS,
                        UnicodePolicy.OFF);

        List<SkippedCharsReport.Section> sections = SkippedCharsReport.sections(plan.skipped());

        assertEquals(1, sections.size());
        SkippedCharsReport.Section section = sections.get(0);
        assertEquals(KeyPlan.SkipReason.UNICODE_DISABLED, section.reason);
        assertEquals(2, section.totalCount);
        assertEquals(1, section.entries.size());
        assertEquals(2, section.entries.get(0).count);
        assertEquals("ï (U+00EF) ×2", section.entries.get(0).display());
    }

    @Test
    public void sectionsSplitByReasonAndKeepInputOrder() {
        KeyPlan.Builder builder = KeyPlan.builder();
        builder.skip('a', "a", KeyPlan.SkipReason.NO_MAPPING);
        builder.skip('œ', "œ", KeyPlan.SkipReason.UNSUPPORTED_OS_SEQUENCE);
        builder.skip('b', "b", KeyPlan.SkipReason.NO_MAPPING);
        builder.skip('ï', "ï", KeyPlan.SkipReason.UNICODE_DISABLED);

        List<SkippedCharsReport.Section> sections =
                SkippedCharsReport.sections(builder.build().skipped());

        assertEquals(3, sections.size());
        assertEquals(KeyPlan.SkipReason.NO_MAPPING, sections.get(0).reason);
        assertEquals(2, sections.get(0).entries.size());
        assertEquals(2, sections.get(0).totalCount);
        assertEquals("a", sections.get(0).entries.get(0).label);
        assertEquals("b", sections.get(0).entries.get(1).label);
        assertEquals(
                KeyPlan.SkipReason.UNSUPPORTED_OS_SEQUENCE, sections.get(1).reason);
        assertEquals(KeyPlan.SkipReason.UNICODE_DISABLED, sections.get(2).reason);
    }

    @Test
    public void unicodeHostEntryOnWindowsSkipsCharactersOutsideLatin1AndCp1252() {
        KeyPlan plan =
                TextSender.plan(
                        "λ中", LayoutTableRegistry.table(LayoutId.DE), TargetOs.WINDOWS,
                        UnicodePolicy.ON);

        List<KeyPlan.Skipped> skipped = plan.skipped();
        assertEquals(2, skipped.size());
        assertEquals(KeyPlan.SkipReason.UNSUPPORTED_OS_SEQUENCE, skipped.get(0).reason);
        assertEquals(KeyPlan.SkipReason.UNSUPPORTED_OS_SEQUENCE, skipped.get(1).reason);
        assertEquals("λ", skipped.get(0).label);
        assertEquals("中", skipped.get(1).label);
    }

    @Test
    public void annotatedGermanCharactersAreStillTyped() {
        KeyPlan plan =
                TextSender.plan(
                        "äöüÄÖÜß é à â ê î ô û",
                        LayoutTableRegistry.table(LayoutId.DE),
                        TargetOs.WINDOWS,
                        UnicodePolicy.OFF);

        assertTrue(plan.skipped().isEmpty());
        assertTrue(plan.units() > 0);
    }

    @Test
    public void codePointsContainsOnlySkippedCharacters() {
        Set<Integer> codePoints = SkippedCharsReport.codePoints(DE_WINDOWS_SKIPPED);

        assertEquals(9, codePoints.size());
        assertTrue(codePoints.contains((int) 'ï'));
        assertTrue(codePoints.contains((int) '—'));
        assertFalse(codePoints.contains((int) 'é'));
        assertFalse(codePoints.contains((int) 'ü'));
    }

    @Test
    public void typeableGermanTextLeavesNothingToHighlight() {
        KeyPlan plan =
                TextSender.plan(
                        "über Straße Café",
                        LayoutTableRegistry.table(LayoutId.DE),
                        TargetOs.WINDOWS,
                        UnicodePolicy.OFF);

        assertTrue(SkippedCharsReport.codePoints(plan.skipped()).isEmpty());
    }

    @Test
    public void emptyInputHasNoSections() {
        assertTrue(SkippedCharsReport.sections(Arrays.<KeyPlan.Skipped>asList()).isEmpty());
    }

    @Test
    public void codePointNotationIsUppercaseAndPadded() {
        assertEquals("U+00EF", SkippedCharsReport.formatCodePoint(0xEF));
        assertEquals("U+2014", SkippedCharsReport.formatCodePoint(0x2014));
        assertEquals("U+1F600", SkippedCharsReport.formatCodePoint(0x1F600));
    }
}
