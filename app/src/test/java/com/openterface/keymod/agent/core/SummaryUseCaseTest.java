package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.openterface.keymod.agent.testutil.StubAgentListener;
import com.openterface.keymod.agent.ui.AgentMessage;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Unit tests for {@link SummaryUseCase}.
 */
@RunWith(RobolectricTestRunner.class)
public class SummaryUseCaseTest {

    private Context context;
    private AgentSession session;
    private AgentPromptBuilder promptBuilder;
    private TraceManager traceManager;
    private StubAgentListener listener;
    private AtomicBoolean cancelFlag;
    private Handler mainHandler;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        session = new AgentSession(context);
        promptBuilder = new AgentPromptBuilder(context);
        traceManager = new TraceManager(context);
        listener = new StubAgentListener();
        cancelFlag = new AtomicBoolean(false);
        mainHandler = new Handler(Looper.getMainLooper());
    }

    // ── buildClientSideFallback ─────────────────────────────────────────

    @Test
    public void testBuildClientSideFallbackWithResults() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        List<String[]> results = Arrays.asList(
                new String[]{"$ ls -la", "file1.txt\nfile2.txt"},
                new String[]{"$ pwd", "/home/user"});

        String fallback = (String) method.invoke(uc, results, false);
        assertNotNull(fallback);
        assertTrue("Should contain command names", fallback.contains("ls -la"));
        assertTrue("Should contain command names", fallback.contains("pwd"));
        assertTrue("Should contain success count", fallback.contains("2 succeeded"));
        assertTrue("Should contain total count", fallback.contains("2 command(s)"));
    }

    @Test
    public void testBuildClientSideFallbackWithErrors() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        List<String[]> results = Arrays.asList(
                new String[]{"$ ls", "file.txt"},
                new String[]{"$ badcmd", "Error: command not found"});

        String fallback = (String) method.invoke(uc, results, false);
        assertTrue("Should mention failures", fallback.contains("1 failed"));
        assertTrue("Should mention successes", fallback.contains("1 succeeded"));
    }

    @Test
    public void testBuildClientSideFallbackEmpty() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        String fallback = (String) method.invoke(uc,
                Collections.emptyList(), false);
        assertNotNull(fallback);
        assertTrue("Should contain header", fallback.contains("Summary unavailable"));
        assertTrue("Should contain 0 commands", fallback.contains("0 command(s)"));
    }

    @Test
    public void testBuildClientSideFallbackTruncation() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        List<String[]> results = Collections.singletonList(
                new String[]{"$ cmd", "output"});

        String fallback = (String) method.invoke(uc, results, true);
        assertTrue("Should mention truncation", fallback.contains("truncated"));
    }

    // ── buildClientSideFallback error classification ────────────────────

    @Test
    public void testBuildClientSideFallbackExecFailed() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        List<String[]> results = Collections.singletonList(
                new String[]{"$ run", "Exec failed: connection lost"});

        String fallback = (String) method.invoke(uc, results, false);
        assertTrue("Exec failed should count as failure", fallback.contains("1 failed"));
        assertFalse("Should not count as success", fallback.contains("1 succeeded"));
    }

    @Test
    public void testBuildClientSideFallbackSessionDown() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        List<String[]> results = Collections.singletonList(
                new String[]{"$ cmd", "session is down"});

        String fallback = (String) method.invoke(uc, results, false);
        assertTrue("session is down should count as failure", fallback.contains("1 failed"));
    }

    @Test
    public void testBuildClientSideFallbackHidNotCaptured() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        List<String[]> results = Collections.singletonList(
                new String[]{"Send keys", "not captured in HID mode"});

        String fallback = (String) method.invoke(uc, results, false);
        assertTrue("HID not captured should count as failure", fallback.contains("1 failed"));
    }

    // ── buildClientSideFallback output truncation ──────────────────────

    @Test
    public void testBuildClientSideFallbackOutputTruncation() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        // 4 lines of output — should show first 2 + "..."
        List<String[]> results = Collections.singletonList(
                new String[]{"$ cmd", "line1\nline2\nline3\nline4"});

        String fallback = (String) method.invoke(uc, results, false);
        assertTrue("Should contain first line", fallback.contains("line1"));
        assertTrue("Should contain second line", fallback.contains("line2"));
        assertTrue("Should contain truncation marker", fallback.contains("..."));
    }

    // ── buildClientSideFallback command name stripping ─────────────────

    @Test
    public void testBuildClientSideFallbackDollarPrefixStripped() throws Exception {
        SummaryUseCase uc = createUseCase(null, 0);
        Method method = SummaryUseCase.class.getDeclaredMethod(
                "buildClientSideFallback", List.class, boolean.class);
        method.setAccessible(true);

        List<String[]> results = Arrays.asList(
                new String[]{"$ ls -la", "ok"},       // "$ " prefix → stripped
                new String[]{"Send keys", "ok"});     // no prefix → kept as-is

        String fallback = (String) method.invoke(uc, results, false);
        assertTrue("Should strip '$ ' prefix — command name only", fallback.contains("ls -la"));
        assertTrue("Should keep non-prefixed command as-is", fallback.contains("Send keys"));
        // Verify the "$ " prefix is not in the bold command section
        assertFalse("Should not contain '$ ls -la' (prefix not stripped)",
                fallback.contains("**1. $ ls -la**"));
    }

    // ── capResults (static method) ─────────────────────────────────────

    @Test
    public void testCapResultsNoTruncation() {
        List<String[]> results = Arrays.asList(
                new String[]{"$ cmd1", "short output"},
                new String[]{"$ cmd2", "another short"});

        SummaryUseCase.CapResult result = SummaryUseCase.capResults(results, 800, 3000);
        assertEquals(2, result.cappedList.size());
        assertFalse("Should not be truncated", result.wasTruncated);
        assertEquals("short output", result.cappedList.get(0)[1]);
    }

    @Test
    public void testCapResultsPerCommandTruncation() {
        // Create output > 800 chars (900 'a's)
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 900; i++) sb.append('a');
        String longOutput = sb.toString();
        assertTrue("Setup: output should be > 800 chars", longOutput.length() > 800);

        List<String[]> results = Collections.singletonList(
                new String[]{"$ long", longOutput});

        SummaryUseCase.CapResult result = SummaryUseCase.capResults(results, 800, 3000);
        assertEquals(1, result.cappedList.size());
        assertTrue("Should be truncated", result.wasTruncated);
        assertTrue("Should contain truncation marker",
                result.cappedList.get(0)[1].contains("chars truncated"));
    }

    @Test
    public void testCapResultsTotalTruncation() {
        // Many commands that exceed total limit (3000 chars)
        // Each command: ~100 chars output + ~12 chars cmd name + 10 overhead ≈ 122 chars
        // After ~25 commands, total > 3000
        List<String[]> results = new ArrayList<>();
        StringBuilder outputBuilder = new StringBuilder();
        for (int i = 0; i < 100; i++) outputBuilder.append('o');
        String longOutput = outputBuilder.toString();  // 100 chars
        for (int i = 0; i < 50; i++) {
            results.add(new String[]{"$ cmd" + i, longOutput});
        }

        SummaryUseCase.CapResult result = SummaryUseCase.capResults(results, 800, 3000);
        assertTrue("Should be truncated", result.wasTruncated);
        assertTrue("Should drop commands beyond total limit",
                result.cappedList.size() < 50);
    }

    @Test
    public void testCapResultsEmptyList() {
        SummaryUseCase.CapResult result = SummaryUseCase.capResults(
                Collections.emptyList(), 800, 3000);
        assertEquals(0, result.cappedList.size());
        assertFalse("Empty list should not be truncated", result.wasTruncated);
        assertEquals(0, result.totalChars);
    }

    @Test
    public void testCapResultsMixedTruncation() {
        // Mix of short and long outputs
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 900; i++) sb.append('x');  // > 800 chars
        String veryLong = sb.toString();

        List<String[]> results = Arrays.asList(
                new String[]{"$ short", "ok"},
                new String[]{"$ long", veryLong},  // > 800 chars
                new String[]{"$ medium", "medium output"});

        SummaryUseCase.CapResult result = SummaryUseCase.capResults(results, 800, 3000);
        assertEquals(3, result.cappedList.size());
        assertTrue("Should be truncated", result.wasTruncated);
        assertEquals("ok", result.cappedList.get(0)[1]);  // unchanged
        assertTrue("Long output should be capped",
                result.cappedList.get(1)[1].contains("chars truncated"));
        assertEquals("medium output", result.cappedList.get(2)[1]);  // unchanged
    }

    // ── Helpers ─────────────────────────────────────────────────────────

    private SummaryUseCase createUseCase(AgentPlan plan, int execStartIdx) {
        return createUseCaseWithCallback(plan, execStartIdx, new RecordingSummarizeCallback());
    }

    private SummaryUseCase createUseCaseWithCallback(
            AgentPlan plan, int execStartIdx, RecordingSummarizeCallback cb) {
        // LlmClientFactory requires real config — we can't easily create one in unit tests.
        // For buildClientSideFallback tests, we pass null and only test via reflection.
        return new SummaryUseCase(
                session, promptBuilder, traceManager,
                /* clientFactory */ null, // Only used in summarize(), not in reflection tests
                listener, cancelFlag, mainHandler,
                plan, execStartIdx, cb);
    }

    private static class RecordingSummarizeCallback implements SummaryUseCase.Callback {
        volatile boolean done;

        @Override
        public void onSummarizeDone() {
            done = true;
        }
    }
}
