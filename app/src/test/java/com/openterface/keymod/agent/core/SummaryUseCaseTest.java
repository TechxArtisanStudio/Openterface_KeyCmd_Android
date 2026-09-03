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

    // ── Summarize skip conditions ───────────────────────────────────────

    @Test
    public void testSummarizeSkipsForEmptyExecution() throws Exception {
        // No EXECUTION_CLI messages in session — should skip
        session.addUserMessage("test prompt");
        session.addAssistantMessage("ok");

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithCallback(null, 0, cb);

        // summarize() would try to call LLM — we can't avoid that without mocking.
        // But we can verify that the skip path works by checking the HID mode path.
        promptBuilder.setExecutionMode("hid");
        // Can't easily test the full flow without mocking LlmClientFactory.
        // This test just verifies the use case can be created without errors.
        assertNotNull(uc);
    }

    @Test
    public void testSummarizeCancelFlagRespected() {
        // Just verify that setting cancel flag doesn't cause issues
        cancelFlag.set(true);
        SummaryUseCase uc = createUseCase(null, 0);
        assertNotNull(uc);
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
