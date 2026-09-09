package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit tests for AgentPlan and AgentPlan.Step.
 *
 * <p>AgentPlan is pure Java with no Android runtime dependencies
 * (androidx.annotation.NonNull is compile-time only), so plain JUnit is used
 * instead of Robolectric for ~30x faster execution.
 */
public class AgentPlanTest {

    // ── Test data constants ──────────────────────────────────────────────

    /** Length of "very long" command string for boundary testing */
    private static final int LONG_COMMAND_LENGTH = 1000;

    /** Number of steps for "large extra" append testing */
    private static final int LARGE_EXTRA_STEPS_COUNT = 100;

    /** Default maxSteps configured in production */
    private static final int DEFAULT_MAX_STEPS = 10;

    // ── Step factory: terminal ──────────────────────────────────────────

    @Test
    public void testTerminalStepFactory_setsCommandAndKind() {
        AgentPlan.Step step = AgentPlan.Step.terminal(0, "List files", "ls -la");
        assertEquals(0, step.index);
        assertEquals("List files", step.title);
        assertEquals("ls -la", step.command);
        assertNull(step.keys);
        assertNull(step.macroId);
        assertEquals("terminal", step.kind);
    }

    // ── Step factory: hid ───────────────────────────────────────────────

    @Test
    public void testHidStepFactory_setsKeysAndKind() {
        AgentPlan.Step step = AgentPlan.Step.hid(2, "Save file", "<CMD>s</CMD>");
        assertEquals(2, step.index);
        assertEquals("Save file", step.title);
        assertNull(step.command);
        assertEquals("<CMD>s</CMD>", step.keys);
        assertNull(step.macroId);
        assertEquals("hid", step.kind);
    }

    // ── Step factory: macro ─────────────────────────────────────────────

    @Test
    public void testMacroStepFactory_setsMacroIdAndKind() {
        AgentPlan.Step step = AgentPlan.Step.macro(1, "Run cleanup", "cleanup-macro");
        assertEquals(1, step.index);
        assertEquals("Run cleanup", step.title);
        assertNull(step.command);
        assertNull(step.keys);
        assertEquals("cleanup-macro", step.macroId);
        assertEquals("macro", step.kind);
    }

    // ── Step: explicit constructor ──────────────────────────────────────

    @Test
    public void testStepConstructor_assignsAllFieldsCorrectly() {
        AgentPlan.Step step = new AgentPlan.Step(
                5, "Custom step", "cmd", "keys", "macroId", "custom_kind");
        assertEquals(5, step.index);
        assertEquals("Custom step", step.title);
        assertEquals("cmd", step.command);
        assertEquals("keys", step.keys);
        assertEquals("macroId", step.macroId);
        assertEquals("custom_kind", step.kind);
    }

    // ── Step: special values ──────────────────────────────────────────

    @Test
    public void testStepConstructor_emptyStrings() {
        AgentPlan.Step step = new AgentPlan.Step(
                0, "", "", "", "", "");
        assertEquals(0, step.index);
        assertEquals("", step.title);
        assertEquals("", step.command);
        assertEquals("", step.keys);
        assertEquals("", step.macroId);
        assertEquals("", step.kind);
    }

    @Test
    public void testStepConstructor_negativeIndex() {
        // Negative index is technically allowed (no validation in constructor)
        AgentPlan.Step step = new AgentPlan.Step(
                -1, "Negative index", "cmd", null, null, "terminal");
        assertEquals(-1, step.index);
        assertEquals("Negative index", step.title);
    }

    @Test
    public void testStepConstructor_unicodeTitle() {
        AgentPlan.Step step = AgentPlan.Step.terminal(0, "Execute command 🚀", "ls -la");
        assertEquals("Execute command 🚀", step.title);
        assertEquals("ls -la", step.command);
    }

    @Test
    public void testStepConstructor_titleWithNewlines() {
        AgentPlan.Step step = AgentPlan.Step.terminal(0, "Line1\nLine2\nLine3", "ls");
        assertEquals("Line1\nLine2\nLine3", step.title);
    }

    @Test
    public void testStepConstructor_veryLongCommand() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LONG_COMMAND_LENGTH; i++) {
            sb.append("a");
        }
        String longCmd = sb.toString();
        AgentPlan.Step step = AgentPlan.Step.terminal(0, "Long cmd", longCmd);
        assertEquals(LONG_COMMAND_LENGTH, step.command.length());
    }

    @Test
    public void testStepConstructor_maxIndex() {
        AgentPlan.Step step = new AgentPlan.Step(
                Integer.MAX_VALUE, "Max index", "cmd", null, null, "terminal");
        assertEquals(Integer.MAX_VALUE, step.index);
        assertEquals("Max index", step.title);
    }

    @Test
    public void testStepConstructor_minIndex() {
        AgentPlan.Step step = new AgentPlan.Step(
                Integer.MIN_VALUE, "Min index", "cmd", null, null, "terminal");
        assertEquals(Integer.MIN_VALUE, step.index);
        assertEquals("Min index", step.title);
    }

    // ── Step: toString ──────────────────────────────────────────────────

    @Test
    public void testStepToStringContainsKindAndTitle() {
        AgentPlan.Step step = AgentPlan.Step.hid(3, "Press Enter", "<ENTER>");
        String str = step.toString();
        assertTrue("toString should contain kind 'hid'", str.contains("hid"));
        assertTrue("toString should contain title", str.contains("Press Enter"));
        assertTrue("toString should contain index", str.contains("3"));
        // Ensure no unexpected content leakage: string should not be empty
        assertFalse(str.isEmpty());
    }

    @Test
    public void testStepToString_specialCharacters() {
        AgentPlan.Step step = AgentPlan.Step.terminal(0,
                "Step with \"quotes\" and \\backslash", "ls");
        String str = step.toString();
        assertTrue("toString should handle quotes", str.contains("quotes"));
        assertTrue("toString should handle backslash", str.contains("backslash"));
        assertFalse("toString should not be empty", str.isEmpty());
    }

    // ── AgentPlan: basic properties ─────────────────────────────────────

    @Test
    public void testEmptyPlan_isEmptyAndSizeZero() {
        AgentPlan plan = new AgentPlan("Empty", Collections.emptyList());
        assertEquals("Empty", plan.summary);
        assertTrue(plan.isEmpty());
        assertEquals(0, plan.size());
    }

    @Test
    public void testNonEmptyPlan_isNotEmptyAndHasSize() {
        List<AgentPlan.Step> steps = Arrays.asList(
                AgentPlan.Step.terminal(0, "Step 1", "ls"),
                AgentPlan.Step.terminal(1, "Step 2", "pwd"));
        AgentPlan plan = new AgentPlan("Demo", steps);

        assertFalse(plan.isEmpty());
        assertEquals(2, plan.size());
        assertEquals("Demo", plan.summary);
        assertEquals("Step 1", plan.steps.get(0).title);
        assertEquals("ls", plan.steps.get(0).command);
    }

    @Test
    public void testStepsListIsUnmodifiable() {
        List<AgentPlan.Step> steps = new ArrayList<>();
        steps.add(AgentPlan.Step.terminal(0, "Step 1", "ls"));
        AgentPlan plan = new AgentPlan("Demo", steps);

        try {
            plan.steps.add(AgentPlan.Step.terminal(1, "Step 2", "pwd"));
            fail("Expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // expected — steps list must be immutable
        }
    }

    @Test
    public void testStepsListIsDefensiveCopy() {
        List<AgentPlan.Step> original = new ArrayList<>();
        original.add(AgentPlan.Step.terminal(0, "Step 1", "ls"));
        AgentPlan plan = new AgentPlan("Demo", original);

        // Mutating original list must not affect plan
        original.add(AgentPlan.Step.terminal(1, "Step 2", "pwd"));
        assertEquals(1, plan.size());
    }

    // ── AgentPlan: truncateTo ───────────────────────────────────────────

    @Test
    public void testTruncateToLargerThanSizeReturnsSameInstance() {
        AgentPlan plan = planNamed("A", "B");

        AgentPlan truncated = plan.truncateTo(DEFAULT_MAX_STEPS);
        assertSame(plan, truncated);
    }

    @Test
    public void testTruncateToExactSizeReturnsSameInstance() {
        AgentPlan plan = planNamed("A", "B");

        AgentPlan truncated = plan.truncateTo(2);
        assertSame(plan, truncated);
    }

    @Test
    public void testTruncateToSmallerSizeReturnsNewPlan() {
        AgentPlan plan = planNamed("A", "B", "C", "D");

        AgentPlan truncated = plan.truncateTo(2);
        assertNotSame(plan, truncated);
        assertEquals(2, truncated.size());
        assertEquals("A", truncated.steps.get(0).title);
        assertEquals("B", truncated.steps.get(1).title);
    }

    @Test
    public void testTruncateReindexesSteps() {
        AgentPlan plan = planNamed("A", "B", "C");

        AgentPlan truncated = plan.truncateTo(2);
        assertEquals(0, truncated.steps.get(0).index);
        assertEquals(1, truncated.steps.get(1).index);
        assertEquals("A", truncated.steps.get(0).title);
        assertEquals("B", truncated.steps.get(1).title);
    }

    @Test
    public void testTruncatePreservesStepKinds() {
        List<AgentPlan.Step> steps = Arrays.asList(
                AgentPlan.Step.terminal(0, "T", "ls"),
                AgentPlan.Step.hid(1, "H", "<ENTER>"),
                AgentPlan.Step.macro(2, "M", "macro-id"));
        AgentPlan plan = new AgentPlan("Demo", steps);

        AgentPlan truncated = plan.truncateTo(2);
        assertEquals("terminal", truncated.steps.get(0).kind);
        assertEquals("hid", truncated.steps.get(1).kind);
        assertEquals("ls", truncated.steps.get(0).command);
        assertEquals("<ENTER>", truncated.steps.get(1).keys);
    }

    @Test
    public void testTruncateToZeroReturnsEmptyPlan() {
        AgentPlan plan = planNamed("A");

        AgentPlan truncated = plan.truncateTo(0);
        assertTrue(truncated.isEmpty());
        assertEquals(0, truncated.size());
    }

    @Test
    public void testTruncateTo_negativeValue_throwsException() {
        AgentPlan plan = planNamed("A");

        try {
            plan.truncateTo(-1);
            fail("Expected IllegalArgumentException for negative maxSteps");
        } catch (IllegalArgumentException expected) {
            assertTrue("Exception message should mention negative value",
                    expected.getMessage().contains("-1"));
        }
    }

    @Test
    public void testTruncateTo_emptyPlan_returnsSameInstance() {
        AgentPlan emptyPlan = new AgentPlan("Empty", Collections.emptyList());

        AgentPlan truncated = emptyPlan.truncateTo(5);

        assertSame("Truncating empty plan should return same instance", emptyPlan, truncated);
        assertTrue(truncated.isEmpty());
    }

    @Test
    public void testTruncateTo_maxValue_returnsSameInstance() {
        AgentPlan plan = planNamed("A");

        AgentPlan truncated = plan.truncateTo(Integer.MAX_VALUE);

        assertSame("Truncating to MAX_VALUE should return same instance", plan, truncated);
    }

    // ── AgentPlan: withStepsAppended ────────────────────────────────────

    @Test
    public void testWithStepsAppended_emptyExtra_returnsSameInstance() {
        AgentPlan plan = planNamed("A");

        AgentPlan result = plan.withStepsAppended(Collections.emptyList());
        assertSame("Empty extra should return same instance", plan, result);
    }

    @Test
    public void testWithStepsAppended_nonEmpty_returnsNewInstance() {
        AgentPlan plan = planNamed("A");
        List<AgentPlan.Step> extra = Arrays.asList(
                AgentPlan.Step.terminal(1, "B", "b"));

        AgentPlan result = plan.withStepsAppended(extra);

        assertNotSame("Non-empty extra should return new instance", plan, result);
        assertEquals(1, plan.size()); // original unchanged
        assertEquals(2, result.size());
    }

    @Test
    public void testWithStepsAppended_reindexesSteps() {
        AgentPlan plan = new AgentPlan("Demo", Arrays.asList(
                AgentPlan.Step.terminal(5, "A", "a"),
                AgentPlan.Step.terminal(6, "B", "b")));
        List<AgentPlan.Step> extra = Arrays.asList(
                AgentPlan.Step.terminal(10, "C", "c"),
                AgentPlan.Step.terminal(11, "D", "d"));

        AgentPlan result = plan.withStepsAppended(extra);

        // All steps should be re-indexed from 0
        assertEquals(4, result.size());
        assertEquals(0, result.steps.get(0).index);
        assertEquals(1, result.steps.get(1).index);
        assertEquals(2, result.steps.get(2).index);
        assertEquals(3, result.steps.get(3).index);
    }

    @Test
    public void testWithStepsAppended_preservesStepKinds() {
        AgentPlan plan = new AgentPlan("Demo", Arrays.asList(
                AgentPlan.Step.terminal(0, "T1", "ls"),
                AgentPlan.Step.hid(1, "H1", "<ENTER>")));
        List<AgentPlan.Step> extra = Arrays.asList(
                AgentPlan.Step.macro(2, "M1", "cleanup-id"),
                AgentPlan.Step.terminal(3, "T2", "pwd"));

        AgentPlan result = plan.withStepsAppended(extra);

        assertEquals(4, result.size());
        assertEquals("terminal", result.steps.get(0).kind);
        assertEquals("hid", result.steps.get(1).kind);
        assertEquals("macro", result.steps.get(2).kind);
        assertEquals("terminal", result.steps.get(3).kind);
    }

    @Test
    public void testWithStepsAppended_preservesPayload() {
        AgentPlan plan = new AgentPlan("Demo", Arrays.asList(
                AgentPlan.Step.terminal(0, "T1", "ls -la")));
        List<AgentPlan.Step> extra = Arrays.asList(
                AgentPlan.Step.hid(1, "H1", "<CMD>s</CMD>"),
                AgentPlan.Step.macro(2, "M1", "my-macro"));

        AgentPlan result = plan.withStepsAppended(extra);

        // Verify payloads are preserved correctly
        assertEquals("ls -la", result.steps.get(0).command);
        assertNull(result.steps.get(0).keys);
        assertNull(result.steps.get(0).macroId);

        assertNull(result.steps.get(1).command);
        assertEquals("<CMD>s</CMD>", result.steps.get(1).keys);
        assertNull(result.steps.get(1).macroId);

        assertNull(result.steps.get(2).command);
        assertNull(result.steps.get(2).keys);
        assertEquals("my-macro", result.steps.get(2).macroId);
    }

    @Test
    public void testWithStepsAppended_preservesSummary() {
        AgentPlan plan = new AgentPlan("Original summary", planNamed("A").steps);
        List<AgentPlan.Step> extra = Arrays.asList(
                AgentPlan.Step.terminal(1, "B", "b"));

        AgentPlan result = plan.withStepsAppended(extra);

        assertEquals("Original summary", result.summary);
    }

    @Test
    public void testWithStepsAppended_emptyPlan_extraList() {
        AgentPlan emptyPlan = new AgentPlan("Empty", Collections.emptyList());

        // Empty extra → returns this
        AgentPlan result1 = emptyPlan.withStepsAppended(Collections.emptyList());
        assertSame("Empty plan + empty extra → same instance", emptyPlan, result1);

        // Non-empty extra → returns new plan
        AgentPlan result2 = emptyPlan.withStepsAppended(planNamed("A").steps);
        assertNotSame("Empty plan + non-empty extra → new instance", emptyPlan, result2);
        assertEquals("Result should have 1 step", 1, result2.size());
        assertEquals("A", result2.steps.get(0).title);
    }

    @Test
    public void testWithStepsAppended_largeExtra() {
        AgentPlan plan = planNamed("A");
        // Create many extra steps
        List<AgentPlan.Step> largeExtra = new ArrayList<>();
        for (int i = 0; i < LARGE_EXTRA_STEPS_COUNT; i++) {
            largeExtra.add(AgentPlan.Step.terminal(i, "Step" + i, "cmd" + i));
        }

        AgentPlan result = plan.withStepsAppended(largeExtra);

        assertEquals(LARGE_EXTRA_STEPS_COUNT + 1, result.size());
        // Verify re-indexing is correct for large list
        assertEquals(LARGE_EXTRA_STEPS_COUNT, result.steps.get(LARGE_EXTRA_STEPS_COUNT).index);
        assertEquals("Step" + (LARGE_EXTRA_STEPS_COUNT - 1), result.steps.get(LARGE_EXTRA_STEPS_COUNT).title);
        // Verify original step is preserved
        assertEquals("A", result.steps.get(0).title);
        assertEquals(0, result.steps.get(0).index);
    }

    // ── AgentPlan: toString ─────────────────────────────────────────────

    @Test
    public void testPlanToStringContainsSummaryAndSize() {
        AgentPlan plan = new AgentPlan("Check disk", Arrays.asList(
                AgentPlan.Step.terminal(0, "df", "df -h")));
        String str = plan.toString();
        assertTrue("toString should contain summary", str.contains("Check disk"));
        assertTrue("toString should contain size '1'", str.contains("1"));
        assertFalse("toString should not be empty", str.isEmpty());
    }

    @Test
    public void testPlanToString_emptySummary() {
        AgentPlan plan = new AgentPlan("", planNamed("A").steps);
        String str = plan.toString();
        assertFalse("toString should not be empty even with empty summary", str.isEmpty());
        assertTrue("toString should contain size '1'", str.contains("1"));
    }

    // ── Mixed step kinds in single plan ─────────────────────────────────

    @Test
    public void testMixedStepKinds_preservesOrderAndKinds() {
        List<AgentPlan.Step> steps = Arrays.asList(
                AgentPlan.Step.hid(0, "Open terminal", "<CTRL><ALT>t</CTRL></ALT>"),
                AgentPlan.Step.terminal(1, "Check disk", "df -h"),
                AgentPlan.Step.macro(2, "Run cleanup", "cleanup-id"),
                AgentPlan.Step.hid(3, "Save", "<CMD>s</CMD>"));
        AgentPlan plan = new AgentPlan("Mixed plan", steps);

        assertEquals(4, plan.size());
        assertEquals("hid", plan.steps.get(0).kind);
        assertEquals("terminal", plan.steps.get(1).kind);
        assertEquals("macro", plan.steps.get(2).kind);
        assertEquals("hid", plan.steps.get(3).kind);
    }

    /**
     * Build a plan with steps whose titles match the given names; each step
     * uses {@code name.toLowerCase()} as its command and starts at index 0.
     * Assertions can rely on {@code .title == "A"} etc. directly.
     */
    private static AgentPlan planNamed(String... names) {
        List<AgentPlan.Step> steps = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            steps.add(AgentPlan.Step.terminal(i, names[i], names[i].toLowerCase()));
        }
        return new AgentPlan("Demo", steps);
    }

}

