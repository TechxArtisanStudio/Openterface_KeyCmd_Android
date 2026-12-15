package com.openterface.keymod.agent.executor;

import static org.junit.Assert.*;

import android.content.Context;

import com.openterface.keymod.agent.core.AgentPlan;
import com.openterface.keymod.agent.core.AgentToolExecutor;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Unit tests for TerminalToolExecutor.
 */
@RunWith(RobolectricTestRunner.class)
public class TerminalToolExecutorTest {

    private TerminalToolExecutor executor;

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        executor = new TerminalToolExecutor(context);
    }

    // ── getType ──────────────────────────────────────────────────────────

    @Test
    public void testGetType() {
        assertEquals("terminal", executor.getType());
    }

    // ── execute validation ───────────────────────────────────────────────

    @Test
    public void testExecuteNonTerminalStepFails() throws Exception {
        AgentPlan.Step step = AgentPlan.Step.hid(0, "Save", "<CMD>s</CMD>");
        RecordingCallback cb = new RecordingCallback();

        executor.execute(step, cb);
        assertTrue(cb.awaitCompletion(1, TimeUnit.SECONDS));
        assertNotNull(cb.failure);
        assertTrue(cb.failure.contains("cannot handle kind=hid"));
    }

    @Test
    public void testExecuteNullCommandFails() throws Exception {
        AgentPlan.Step step = new AgentPlan.Step(0, "No command", null, null, null, "terminal");
        RecordingCallback cb = new RecordingCallback();

        executor.execute(step, cb);
        assertTrue(cb.awaitCompletion(1, TimeUnit.SECONDS));
        assertNotNull(cb.failure);
        assertTrue(cb.failure.contains("no command"));
    }

    @Test
    public void testExecuteEmptyCommandFails() throws Exception {
        AgentPlan.Step step = AgentPlan.Step.terminal(0, "Empty", "   ");
        RecordingCallback cb = new RecordingCallback();

        executor.execute(step, cb);
        assertTrue(cb.awaitCompletion(1, TimeUnit.SECONDS));
        assertNotNull(cb.failure);
        assertTrue(cb.failure.contains("no command"));
    }

    @Test
    public void testExecuteSshNotConnectedFails() throws Exception {
        // No SSH client set → should fail with "not connected" or auto-connect failure
        AgentPlan.Step step = AgentPlan.Step.terminal(0, "List", "ls");
        RecordingCallback cb = new RecordingCallback();

        executor.execute(step, cb);
        assertTrue(cb.awaitCompletion(1, TimeUnit.SECONDS));
        assertNotNull(cb.failure);
        assertTrue("Expected SSH-related error, got: " + cb.failure,
                cb.failure.contains("SSH not connected")
                || cb.failure.contains("SSH auto-connect")
                || cb.failure.contains("not running in MainActivity"));
    }

    // ── truncateOutput ───────────────────────────────────────────────────

    @Test
    public void testTruncateShortOutputUnchanged() {
        String output = "hello\nworld";
        assertEquals(output, executor.truncateOutput(output));
    }

    @Test
    public void testTruncateEmptyOutputUnchanged() {
        assertEquals("", executor.truncateOutput(""));
    }

    @Test
    public void testTruncateLongOutputByChars() {
        // MAX_OUTPUT_CHARS = 4000 — build a 5000-char output to exceed it
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            sb.append('x');
        }
        String output = sb.toString();
        String truncated = executor.truncateOutput(output);

        assertTrue(truncated.length() < output.length());
        assertTrue(truncated.contains("chars truncated"));
        // Result should start with 4000 chars of output
        assertTrue(truncated.startsWith("xxxxxxxxxx"));
    }

    @Test
    public void testTruncateManyLines() {
        // MAX_OUTPUT_LINES = 100 — build 150 short lines (total < 4000 chars)
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 150; i++) {
            if (i > 0) sb.append("\n");
            sb.append("line").append(i);
        }
        String output = sb.toString();
        String truncated = executor.truncateOutput(output);

        assertTrue(truncated.contains("more lines truncated"));
        // Count output lines — should be 100 content lines + 1 truncation notice = 101
        String[] lines = truncated.split("\n", -1);
        assertEquals(101, lines.length);
    }

    @Test
    public void testTruncateExactlyAtBoundary() {
        // 4000 chars exactly → no truncation
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4000; i++) {
            sb.append('a');
        }
        String output = sb.toString();
        assertEquals(output, executor.truncateOutput(output));
    }

    // ── cancel ───────────────────────────────────────────────────────────

    @Test
    public void testCancelWhenNothingRunning() {
        // Should not crash
        executor.cancel();
    }

    // ── helpers ──────────────────────────────────────────────────────────

    /** Simple recording callback for synchronous test assertions. */
    private static class RecordingCallback implements AgentToolExecutor.ExecutionCallback {
        final CountDownLatch latch = new CountDownLatch(1);
        String success;
        String failure;

        @Override
        public void onSuccess(String output) {
            success = output;
            latch.countDown();
        }

        @Override
        public void onFailure(String error) {
            failure = error;
            latch.countDown();
        }

        @Override
        public void onProgress(int stepIndex, int totalSteps) {
            // ignored
        }

        boolean awaitCompletion(long timeout, TimeUnit unit) throws InterruptedException {
            return latch.await(timeout, unit);
        }
    }
}
