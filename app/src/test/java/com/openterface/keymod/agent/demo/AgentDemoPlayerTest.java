package com.openterface.keymod.agent.demo;

import static org.junit.Assert.*;

import com.openterface.keymod.agent.ui.AgentMessage;
import com.openterface.keymod.agent.ui.AgentPlanStep;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Unit tests for {@link AgentDemoPlayer}.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AgentDemoPlayerTest {

    private StubListener listener;
    private AgentDemoPlayer player;

    @Before
    public void setUp() {
        listener = new StubListener();
        player = new AgentDemoPlayer(listener);
    }

    private void idleMainLooper(long ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
    }

    // ── configure ───────────────────────────────────────────────────────

    @Test
    public void testConfigureSetsPauseAt() {
        player.configure(AgentDemoPlayer.PauseAt.PLAN, false);
        player.configure(AgentDemoPlayer.PauseAt.ACT, true);
        player.configure(AgentDemoPlayer.PauseAt.NONE, false);
    }

    // ── start ───────────────────────────────────────────────────────────

    @Test
    public void testStartClearsAndNotifies() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.PLAN, false);
        player.start(script);

        assertNotNull(listener.lastMessages);
        assertFalse("Messages should not be empty after start",
                listener.lastMessages.isEmpty());
    }

    @Test
    public void testStartSetsWaitingForApproveFalse() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.NONE, false);
        player.start(script);

        assertFalse("start should set waiting for approve to false",
                listener.waitingForApprove);
    }

    // ── cancel ──────────────────────────────────────────────────────────

    @Test
    public void testCancelStopsPlayback() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.NONE, false);
        player.start(script);
        player.cancel();
    }

    @Test
    public void testDoubleCancelDoesNotThrow() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.NONE, false);
        player.start(script);

        player.cancel();
        player.cancel();
    }

    // ── reset ───────────────────────────────────────────────────────────

    @Test
    public void testResetClearsAllState() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.NONE, false);
        player.start(script);

        player.reset();

        assertTrue("reset should trigger onPlaybackReset", listener.playbackReset);
        assertNotNull(listener.lastMessages);
        assertTrue("reset should clear messages", listener.lastMessages.isEmpty());
        assertFalse(listener.waitingForApprove);
    }

    @Test
    public void testResetWithoutStartIsNoOp() {
        player.reset();
        assertTrue(listener.playbackReset);
    }

    // ── approveAndRun ───────────────────────────────────────────────────

    @Test
    public void testApproveAndRunWithoutStartIsNoOp() {
        player.approveAndRun();
    }

    @Test
    public void testApproveAndRunAfterCancelIsNoOp() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.PLAN, false);
        player.start(script);
        player.cancel();

        player.approveAndRun();
    }

    @Test
    public void testApproveAndRunExecutesPlan() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.ACT, false);
        player.start(script);

        // Advance through intro to ACT_BAR (3 beats × 700ms = 2100ms)
        idleMainLooper(3000);
        assertTrue("Should be waiting for approval before approveAndRun",
                listener.waitingForApprove);

        player.approveAndRun();
        assertFalse("waitingForApprove should be false after approveAndRun",
                listener.waitingForApprove);

        // Advance through CLI execution (3 lines × 450ms + finish delay)
        idleMainLooper(5000);
        assertTrue("approveAndRun should complete playback", listener.playbackComplete);
    }

    @Test
    public void testApproveAndRunMacroExecution() {
        AgentDemoScript macroScript = new AgentDemoScript(
                "macro_only", "Macro Demo", "Macro demo",
                "Format doc", "I'll format it",
                Arrays.asList(
                        new AgentPlanStep(0, "Step 1", null, AgentPlanStep.Kind.HID)),
                "Formatted!",
                Collections.emptyList(),
                Arrays.asList("Bold title", "Insert table", "Save file"),
                Arrays.asList("✓", "✓", "✓"),
                false,
                true
        );
        player.configure(AgentDemoPlayer.PauseAt.ACT, false);
        player.start(macroScript);

        // Advance to ACT_BAR
        idleMainLooper(3000);
        assertTrue("Should be waiting for approval", listener.waitingForApprove);

        player.approveAndRun();

        // Advance through macro animation (3 steps × 650ms + finish delay)
        idleMainLooper(5000);
        assertTrue("Macro execution should complete playback", listener.playbackComplete);
    }

    @Test
    public void testApproveAndRunCallsListener() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.ACT, false);
        player.start(script);

        // Advance to ACT_BAR
        idleMainLooper(3000);
        assertTrue(listener.waitingForApprove);

        player.approveAndRun();
        assertFalse("onWaitingForApprove(false) should be called by approveAndRun",
                listener.waitingForApprove);

        // Advance through execution to summary
        idleMainLooper(5000);

        assertTrue("onPlaybackComplete should be called", listener.playbackComplete);
        assertNotNull(listener.lastMessages);
        assertFalse("Should have messages after execution", listener.lastMessages.isEmpty());
        // Final message should be the summary (assistant type)
        AgentMessage lastMsg = listener.lastMessages.get(listener.lastMessages.size() - 1);
        assertEquals("Last message should be assistant summary",
                AgentMessage.Type.ASSISTANT, lastMsg.type);
    }

    // ── PauseAt.PLAN ────────────────────────────────────────────────────

    @Test
    public void testPauseAtPlanStopsAtPlan() {
        AgentDemoScript script = createCliScript();
        player.configure(AgentDemoPlayer.PauseAt.PLAN, false);
        player.start(script);

        // Advance through intro steps 0→1→2 (each separated by BEAT_DELAY_MS=700)
        // Step 0: user prompt (immediate)
        // Step 1: assistant intro (after 700ms)
        // Step 2: plan (after 1400ms) — pauses here
        idleMainLooper(2000);

        assertTrue("PauseAt.PLAN should trigger playback complete",
                listener.playbackComplete);
    }

    // ── PauseAt.NONE ────────────────────────────────────────────────────

    @Test
    public void testPauseAtNoneDoesNotPauseAtPlan() {
        AgentDemoScript script = createCliOnlyScript();
        player.configure(AgentDemoPlayer.PauseAt.NONE, false);
        player.start(script);

        // With PauseAt.NONE, should pass through PLAN step without pausing
        // Advance past the plan step
        idleMainLooper(2000);

        // Should NOT have stopped at plan (playbackComplete is only set at the end)
        assertFalse("PauseAt.NONE should not stop at plan with playbackComplete",
                listener.playbackComplete);
    }

    // ── PauseAt.ACT without autoApprove ─────────────────────────────────

    @Test
    public void testPauseAtActWaitsForApproval() {
        AgentDemoScript script = createCliOnlyScript();
        player.configure(AgentDemoPlayer.PauseAt.ACT, false);
        player.start(script);

        // Advance through steps 0→1→2→3 (step 3 adds ACT_BAR, then waits)
        // 3 * BEAT_DELAY_MS = 2100ms
        idleMainLooper(3000);

        assertTrue("PauseAt.ACT should set waiting for approve",
                listener.waitingForApprove);
    }

    // ── PauseAt.ACT with autoApprove ────────────────────────────────────

    @Test
    public void testPauseAtActWithAutoApprove() {
        AgentDemoScript script = createCliOnlyScript();
        player.configure(AgentDemoPlayer.PauseAt.ACT, true);
        player.start(script);

        // autoApprove=true → should not wait for approval at ACT
        // Step 3 schedules runExecutionPhase after BEAT_DELAY_MS
        idleMainLooper(3000);

        assertFalse("autoApprove should not wait for approval",
                listener.waitingForApprove);
    }

    // ── Script with no execution ────────────────────────────────────────

    @Test
    public void testScriptWithNoExecution() {
        AgentDemoScript script = new AgentDemoScript(
                "no_exec", "No Exec", "No execution demo",
                "Do something", "I'll do it",
                Collections.singletonList(
                        new AgentPlanStep(0, "Step 1", null, AgentPlanStep.Kind.TERMINAL)),
                "Done!",
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                false,
                false
        );
        // With autoApprove=true, the player auto-advances through ACT_BAR
        // and runs the execution phase, which calls finishWithSummary
        player.configure(AgentDemoPlayer.PauseAt.NONE, true);
        player.start(script);

        // Advance through all steps including execution phase
        idleMainLooper(5000);

        assertTrue("Should complete with summary", listener.playbackComplete);
    }

    // ── macro animation progress ────────────────────────────────────────

    @Test
    public void testRunMacroAnimationProgress() {
        // Script with 3 macro checklist items, no CLI execution
        AgentDemoScript script = new AgentDemoScript(
                "macro_progress", "Macro Progress", "Macro progress test",
                "Format doc", "I'll format it",
                Arrays.asList(
                        new AgentPlanStep(0, "Step 1", null, AgentPlanStep.Kind.HID)),
                "Done!",
                Collections.emptyList(),           // no terminal lines
                Arrays.asList("Bold title", "Insert table", "Save file"),
                Arrays.asList("✓", "✓", "✓"),
                false,                              // hasCliExecution = false
                true                                // hasMacroExecution = true
        );

        // Record all message snapshots to capture intermediate progress values
        final List<List<AgentMessage>> allSnapshots = new ArrayList<>();
        AgentDemoPlayer progressPlayer = new AgentDemoPlayer(new AgentDemoPlayer.Listener() {
            @Override public void onMessagesUpdated(List<AgentMessage> messages) {
                allSnapshots.add(new ArrayList<>(messages));
            }
            @Override public void onWaitingForApprove(boolean waiting) {}
            @Override public void onPlaybackComplete() {}
            @Override public void onPlaybackReset() {}
        });

        // PauseAt.NONE + autoApprove=true → runs through without pausing
        progressPlayer.configure(AgentDemoPlayer.PauseAt.NONE, true);
        progressPlayer.start(script);

        // Advance enough for intro + 3 macro steps × 650ms + finish
        idleMainLooper(6000);

        // Collect progress values from EXECUTION_MACRO messages, deduplicating
        List<Integer> progressValues = new ArrayList<>();
        int lastProgress = -1;
        for (List<AgentMessage> snapshot : allSnapshots) {
            for (AgentMessage msg : snapshot) {
                if (msg.type == AgentMessage.Type.EXECUTION_MACRO
                        && msg.macroProgress != lastProgress) {
                    progressValues.add(msg.macroProgress);
                    lastProgress = msg.macroProgress;
                }
            }
        }

        // Progress should advance: step 0 → 33%, step 1 → 66%, step 2 → 100%
        assertEquals(Arrays.asList(33, 66, 100), progressValues);
    }

    @Test
    public void testUpsertExecutionMacroProgress() {
        AgentDemoScript script = new AgentDemoScript(
                "upsert_macro", "Upsert Macro", "Macro upsert test",
                "Run macro", "Running macro",
                Arrays.asList(
                        new AgentPlanStep(0, "Step 1", null, AgentPlanStep.Kind.HID)),
                "Macro finished!",
                Collections.emptyList(),
                Arrays.asList("Bold title", "Insert table", "Save file"),
                Arrays.asList("B", "T", "S"),
                false, true
        );

        // Record all message snapshots — finishWithSummary removes
        // EXECUTION_MACRO messages, so we can't rely on lastMessages alone.
        final List<List<AgentMessage>> allSnapshots = new ArrayList<>();
        final boolean[] completed = {false};
        AgentDemoPlayer upsertPlayer = new AgentDemoPlayer(new AgentDemoPlayer.Listener() {
            @Override public void onMessagesUpdated(List<AgentMessage> messages) {
                allSnapshots.add(new ArrayList<>(messages));
            }
            @Override public void onWaitingForApprove(boolean waiting) {}
            @Override public void onPlaybackComplete() { completed[0] = true; }
            @Override public void onPlaybackReset() {}
        });

        upsertPlayer.configure(AgentDemoPlayer.PauseAt.NONE, true);
        upsertPlayer.start(script);

        // Advance through macro animation to completion
        idleMainLooper(6000);

        assertTrue("Macro execution should complete", completed[0]);

        // Walk through all snapshots to verify progress monotonicity and chip sequence
        int seenProgress = -1;
        int maxStep = -1;
        List<String> seenChips = new ArrayList<>();
        String lastChip = null;

        for (List<AgentMessage> snapshot : allSnapshots) {
            for (AgentMessage msg : snapshot) {
                if (msg.type != AgentMessage.Type.EXECUTION_MACRO) continue;
                // Progress should be monotonically non-decreasing across snapshots
                assertTrue("Progress should be non-decreasing, was " + msg.macroProgress,
                        msg.macroProgress >= seenProgress);
                if (msg.macroProgress > seenProgress) {
                    seenProgress = msg.macroProgress;
                }
                maxStep = Math.max(maxStep, msg.macroCurrentStep);
                // Record chip only when it changes
                if (msg.macroStatusChip != null && !msg.macroStatusChip.equals(lastChip)) {
                    seenChips.add(msg.macroStatusChip);
                    lastChip = msg.macroStatusChip;
                }
            }
        }

        // Final progress should reach 100
        assertEquals("Final progress should be 100", 100, seenProgress);
        // Last step index should be 2 (3 items, 0-indexed)
        assertEquals("Max step should be 2", 2, maxStep);
        // All 3 status chips should have appeared in order
        assertEquals(Arrays.asList("B", "T", "S"), seenChips);
    }

    @Test
    public void testCombinedCliAndMacroExecution() {
        // Script that declares BOTH CLI and macro execution
        AgentDemoScript script = new AgentDemoScript(
                "combined", "Combined Demo", "CLI + macro combined",
                "Run script", "Running script",
                Arrays.asList(
                        new AgentPlanStep(0, "Run CLI", null, AgentPlanStep.Kind.TERMINAL),
                        new AgentPlanStep(1, "Run macro", null, AgentPlanStep.Kind.HID)),
                "All done!",
                Arrays.asList("$ ./run.sh", "Output line 1", "Output line 2"),
                Arrays.asList("Step A", "Step B"),
                Arrays.asList("A", "B"),
                true,   // hasCliExecution = true
                true    // hasMacroExecution = true
        );

        // finishWithSummary() removes execution messages before the final
        // snapshot, so we record all intermediate snapshots to verify both
        // CLI and macro ran during playback.
        final List<List<AgentMessage>> allSnapshots = new ArrayList<>();
        final boolean[] completed = {false};
        AgentDemoPlayer combinedPlayer = new AgentDemoPlayer(new AgentDemoPlayer.Listener() {
            @Override public void onMessagesUpdated(List<AgentMessage> messages) {
                allSnapshots.add(new ArrayList<>(messages));
            }
            @Override public void onWaitingForApprove(boolean waiting) {}
            @Override public void onPlaybackComplete() { completed[0] = true; }
            @Override public void onPlaybackReset() {}
        });

        combinedPlayer.configure(AgentDemoPlayer.PauseAt.NONE, true);
        combinedPlayer.start(script);

        // Advance through CLI + macro + summary
        idleMainLooper(10000);

        assertTrue("Combined playback should complete", completed[0]);

        // Final message should be the summary
        assertNotNull(allSnapshots);
        assertFalse("Should have snapshots", allSnapshots.isEmpty());
        List<AgentMessage> lastSnapshot = allSnapshots.get(allSnapshots.size() - 1);
        AgentMessage lastMsg = lastSnapshot.get(lastSnapshot.size() - 1);
        assertEquals(AgentMessage.Type.ASSISTANT, lastMsg.type);

        // Scan all snapshots to verify both CLI and macro execution occurred
        boolean foundCli = false;
        boolean foundMacro = false;
        int maxCliLines = 0;
        for (List<AgentMessage> snapshot : allSnapshots) {
            for (AgentMessage msg : snapshot) {
                if (msg.type == AgentMessage.Type.EXECUTION_CLI) {
                    foundCli = true;
                    maxCliLines = Math.max(maxCliLines, msg.terminalLines.size());
                }
                if (msg.type == AgentMessage.Type.EXECUTION_MACRO) {
                    foundMacro = true;
                }
            }
        }

        assertTrue("CLI execution should appear in at least one snapshot", foundCli);
        assertEquals("CLI should reveal all 3 lines", 3, maxCliLines);

        // runCliAnimation() chains to runMacroAnimation() when hasMacroExecution
        // is true (line 161 of source), so both should execute in sequence.
        assertTrue("Macro execution should also run in combined script", foundMacro);
    }

    // ── Helpers ─────────────────────────────────────────────────────────

    private AgentDemoScript createCliScript() {
        return createCliOnlyScript();
    }

    private AgentDemoScript createCliOnlyScript() {
        return new AgentDemoScript(
                "cli_only", "CLI Demo", "Terminal demo",
                "List files", "I'll list the files",
                Arrays.asList(
                        new AgentPlanStep(0, "List files", null, AgentPlanStep.Kind.TERMINAL),
                        new AgentPlanStep(1, "Check result", null, AgentPlanStep.Kind.TERMINAL)),
                "Files listed successfully!",
                Arrays.asList("$ ls -la", "file1.txt", "file2.txt"),
                Collections.emptyList(),
                Collections.emptyList(),
                true,
                false
        );
    }

    private static class StubListener implements AgentDemoPlayer.Listener {
        List<AgentMessage> lastMessages;
        boolean waitingForApprove;
        boolean playbackComplete;
        boolean playbackReset;

        @Override
        public void onMessagesUpdated(List<AgentMessage> messages) {
            lastMessages = new ArrayList<>(messages);
        }

        @Override
        public void onWaitingForApprove(boolean waiting) {
            waitingForApprove = waiting;
        }

        @Override
        public void onPlaybackComplete() {
            playbackComplete = true;
        }

        @Override
        public void onPlaybackReset() {
            playbackReset = true;
        }
    }
}
