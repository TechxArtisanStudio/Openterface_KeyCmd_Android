package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.openterface.keymod.agent.llm.LlmHttpClient;
import com.openterface.keymod.agent.llm.LlmRequest;
import com.openterface.keymod.agent.llm.LlmResponse;
import com.openterface.keymod.agent.llm.LlmResult;
import com.openterface.keymod.agent.llm.ProviderAdapter;
import com.openterface.keymod.agent.settings.AIConfigProvider;
import com.openterface.keymod.agent.testutil.StubAgentListener;
import com.openterface.keymod.agent.ui.AgentMessage;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowLooper;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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

    /** Create a use case with mocked LlmClientFactory for summarize() tests. */
    private SummaryUseCase createUseCaseWithMocks(
            AgentPlan plan, int execStartIdx,
            RecordingSummarizeCallback cb,
            LlmHttpClient mockHttpClient,
            AIConfigProvider mockConfig) {
        LlmClientFactory mockFactory = mock(LlmClientFactory.class);
        when(mockFactory.create()).thenReturn(mockHttpClient);
        when(mockFactory.getConfig()).thenReturn(mockConfig);
        return new SummaryUseCase(
                session, promptBuilder, traceManager,
                mockFactory, listener, cancelFlag, mainHandler,
                plan, execStartIdx, cb);
    }

    /** Run summarize() on a background thread and wait for onSummarizeDone. */
    private void runSummarizeAndWait(SummaryUseCase uc, RecordingSummarizeCallback cb)
            throws Exception {
        CountDownLatch doneLatch = new CountDownLatch(1);
        // Wrap callback to detect completion
        SummaryUseCase.Callback wrapped = () -> {
            cb.onSummarizeDone();
            doneLatch.countDown();
        };
        // Use reflection to swap the callback field
        java.lang.reflect.Field cbField = SummaryUseCase.class.getDeclaredField("callback");
        cbField.setAccessible(true);
        cbField.set(uc, wrapped);

        Thread t = new Thread(uc::summarize, "test-summarize");
        t.start();
        assertTrue("summarize() should complete within 10s",
                doneLatch.await(10, TimeUnit.SECONDS));
        // Process any pending main-thread runnables
        ShadowLooper.idleMainLooper();
    }

    /** Run summarize() and wait briefly — used when onSummarizeDone is NOT expected (e.g. cancelled). */
    private void runSummarizeBriefly(SummaryUseCase uc) throws Exception {
        Thread t = new Thread(uc::summarize, "test-summarize");
        t.start();
        t.join(2000);  // wait up to 2s for thread to exit
        ShadowLooper.idleMainLooper();
    }

    private static class RecordingSummarizeCallback implements SummaryUseCase.Callback {
        volatile boolean done;

        @Override
        public void onSummarizeDone() {
            done = true;
        }
    }

    // ── summarize(): HID mode / empty results skip LLM ─────────────────

    @Test
    public void testSummarizeHidModeSkipsLlm() throws Exception {
        promptBuilder.setExecutionMode("hid");
        AgentPlan plan = new AgentPlan("hid-plan", Arrays.asList(
                AgentPlan.Step.hid(0, "Step1", "<CMD>s</CMD>"),
                AgentPlan.Step.hid(1, "Step2", "<CMD>a</CMD>")));

        LlmHttpClient mockClient = mock(LlmHttpClient.class);
        AIConfigProvider mockConfig = mock(AIConfigProvider.class);
        when(mockConfig.getModel()).thenReturn("test-model");
        when(mockConfig.getAdapter()).thenReturn(null);

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithMocks(plan, 0, cb, mockClient, mockConfig);

        runSummarizeAndWait(uc, cb);

        assertTrue("onSummarizeDone should fire", cb.done);
        assertTrue("Should show completion message",
                listener.summaryToken != null && listener.summaryToken.contains("2 step(s)"));
        // chatStream must NOT be called in HID mode
        verify(mockClient, never()).chatStream(
                any(LlmRequest.class), any(), any(LlmResult.class), any());
    }

    @Test
    public void testSummarizeEmptyResultsSkipsLlm() throws Exception {
        // No EXECUTION_CLI messages in session → empty results → skip LLM
        promptBuilder.setExecutionMode("terminal");
        AgentPlan plan = new AgentPlan("empty-plan", Collections.singletonList(
                AgentPlan.Step.terminal(0, "No-op", "true")));

        LlmHttpClient mockClient = mock(LlmHttpClient.class);
        AIConfigProvider mockConfig = mock(AIConfigProvider.class);
        when(mockConfig.getModel()).thenReturn("test-model");
        when(mockConfig.getAdapter()).thenReturn(null);

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithMocks(plan, 0, cb, mockClient, mockConfig);

        runSummarizeAndWait(uc, cb);

        assertTrue("onSummarizeDone should fire", cb.done);
        assertTrue("Should show completion message",
                listener.summaryToken != null && listener.summaryToken.contains("step(s)"));
        verify(mockClient, never()).chatStream(
                any(LlmRequest.class), any(), any(LlmResult.class), any());
    }

    // ── summarize(): streaming success ─────────────────────────────────

    @Test
    public void testSummarizeStreamingSuccess() throws Exception {
        promptBuilder.setExecutionMode("terminal");
        // Add an EXECUTION_CLI message to the session
        session.addMessage(AgentMessage.executionCliComplete(
                Arrays.asList("$ ls", "file1.txt\nfile2.txt"), true));

        AgentPlan plan = new AgentPlan("ok-plan", Collections.singletonList(
                AgentPlan.Step.terminal(0, "List", "ls")));

        LlmHttpClient mockClient = mock(LlmHttpClient.class);
        AIConfigProvider mockConfig = mock(AIConfigProvider.class);
        when(mockConfig.getModel()).thenReturn("test-model");
        when(mockConfig.getAdapter()).thenReturn(null);

        // chatStream → synchronously fire onComplete with >= 20 chars
        String longSummary = "Here is a summary that is long enough to pass the 20-char threshold.";
        doAnswer(inv -> {
            LlmResult callback = inv.getArgument(2);
            callback.onComplete(new LlmResponse(longSummary, "stop", 10, 20));
            return null;
        }).when(mockClient).chatStream(
                any(LlmRequest.class), any(), any(LlmResult.class), any());

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithMocks(plan, 0, cb, mockClient, mockConfig);

        runSummarizeAndWait(uc, cb);

        assertTrue("onSummarizeDone should fire", cb.done);
        // chatSync fallback should NOT be called
        verify(mockClient, never()).chatSync(any(LlmRequest.class), any());
        // onSummaryReset should NOT fire (streaming succeeded, no reset needed)
        assertNull("onSummaryReset should NOT fire on streaming success",
                getResetToken());
        // Streaming success writes the LLM response to session as an assistant message
        List<AgentMessage> msgs = session.getMessages();
        boolean found = false;
        for (AgentMessage msg : msgs) {
            if (msg.type == AgentMessage.Type.ASSISTANT
                    && longSummary.startsWith(msg.text.toString())) {
                found = true;
                break;
            }
        }
        assertTrue("LLM response should be written to session as ASSISTANT message", found);
    }

    // ── summarize(): streaming < 20 chars → chatSync succeeds ──────────

    @Test
    public void testSummarizeStreamingShortFallsBackToChatSync() throws Exception {
        promptBuilder.setExecutionMode("terminal");
        session.addMessage(AgentMessage.executionCliComplete(
                Arrays.asList("$ pwd", "/home"), true));

        AgentPlan plan = new AgentPlan("short-plan", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Pwd", "pwd")));

        LlmHttpClient mockClient = mock(LlmHttpClient.class);
        AIConfigProvider mockConfig = mock(AIConfigProvider.class);
        when(mockConfig.getModel()).thenReturn("test-model");
        when(mockConfig.getAdapter()).thenReturn(null);

        // chatStream returns < 20 chars → triggers chatSync fallback
        doAnswer(inv -> {
            LlmResult callback = inv.getArgument(2);
            callback.onComplete(new LlmResponse("short", "stop", 5, 3));
            return null;
        }).when(mockClient).chatStream(
                any(LlmRequest.class), any(), any(LlmResult.class), any());

        // chatSync returns >= 20 chars → success
        String syncContent = "This is the sync fallback summary content that is long enough.";
        when(mockClient.chatSync(any(LlmRequest.class), any()))
                .thenReturn(new LlmResponse(syncContent, "stop", 10, 20));

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithMocks(plan, 0, cb, mockClient, mockConfig);

        runSummarizeAndWait(uc, cb);

        assertTrue("onSummarizeDone should fire", cb.done);
        verify(mockClient).chatSync(any(LlmRequest.class), any());
        assertTrue("onSummaryReset should fire for chatSync fallback",
                listener.summaryToken != null);
    }

    // ── summarize(): streaming < 20 + chatSync < 20 → client fallback ──

    @Test
    public void testSummarizeBothStreamingAndChatSyncShort() throws Exception {
        promptBuilder.setExecutionMode("terminal");
        session.addMessage(AgentMessage.executionCliComplete(
                Arrays.asList("$ ls", "ok"), true));

        AgentPlan plan = new AgentPlan("both-short", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Ls", "ls")));

        LlmHttpClient mockClient = mock(LlmHttpClient.class);
        AIConfigProvider mockConfig = mock(AIConfigProvider.class);
        when(mockConfig.getModel()).thenReturn("test-model");
        when(mockConfig.getAdapter()).thenReturn(null);

        doAnswer(inv -> {
            LlmResult callback = inv.getArgument(2);
            callback.onComplete(new LlmResponse("", "stop", 5, 0));
            return null;
        }).when(mockClient).chatStream(
                any(LlmRequest.class), any(), any(LlmResult.class), any());

        when(mockClient.chatSync(any(LlmRequest.class), any()))
                .thenReturn(new LlmResponse("", "stop", 5, 0));

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithMocks(plan, 0, cb, mockClient, mockConfig);

        runSummarizeAndWait(uc, cb);

        assertTrue("onSummarizeDone should fire", cb.done);
        // Should use client-side fallback — contains "Summary unavailable"
        assertTrue("Should contain fallback header",
                listener.summaryToken != null
                        && listener.summaryToken.contains("Summary unavailable"));
    }

    // ── summarize(): streaming < 20 + chatSync throws → client fallback ─

    @Test
    public void testSummarizeChatSyncThrows() throws Exception {
        promptBuilder.setExecutionMode("terminal");
        session.addMessage(AgentMessage.executionCliComplete(
                Arrays.asList("$ cmd", "out"), true));

        AgentPlan plan = new AgentPlan("sync-throws", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Cmd", "cmd")));

        LlmHttpClient mockClient = mock(LlmHttpClient.class);
        AIConfigProvider mockConfig = mock(AIConfigProvider.class);
        when(mockConfig.getModel()).thenReturn("test-model");
        when(mockConfig.getAdapter()).thenReturn(null);

        doAnswer(inv -> {
            LlmResult callback = inv.getArgument(2);
            callback.onComplete(new LlmResponse("x", "stop", 1, 0));
            return null;
        }).when(mockClient).chatStream(
                any(LlmRequest.class), any(), any(LlmResult.class), any());

        when(mockClient.chatSync(any(LlmRequest.class), any()))
                .thenThrow(new RuntimeException("network error"));

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithMocks(plan, 0, cb, mockClient, mockConfig);

        runSummarizeAndWait(uc, cb);

        assertTrue("onSummarizeDone should fire", cb.done);
        assertTrue("Should fall back to client summary",
                listener.summaryToken != null
                        && listener.summaryToken.contains("Summary unavailable"));
    }

    // ── summarize(): streaming onError → client fallback ───────────────

    @Test
    public void testSummarizeStreamingError() throws Exception {
        promptBuilder.setExecutionMode("terminal");
        session.addMessage(AgentMessage.executionCliComplete(
                Arrays.asList("$ run", "Exec failed: timeout"), true));

        AgentPlan plan = new AgentPlan("err-plan", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Run", "run")));

        LlmHttpClient mockClient = mock(LlmHttpClient.class);
        AIConfigProvider mockConfig = mock(AIConfigProvider.class);
        when(mockConfig.getModel()).thenReturn("test-model");
        when(mockConfig.getAdapter()).thenReturn(null);

        doAnswer(inv -> {
            LlmResult callback = inv.getArgument(2);
            callback.onError(new RuntimeException("LLM service unavailable"));
            return null;
        }).when(mockClient).chatStream(
                any(LlmRequest.class), any(), any(LlmResult.class), any());

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithMocks(plan, 0, cb, mockClient, mockConfig);

        runSummarizeAndWait(uc, cb);

        assertTrue("onSummarizeDone should fire", cb.done);
        assertTrue("Should use client fallback on error",
                listener.summaryToken != null
                        && listener.summaryToken.contains("Summary unavailable"));
    }

    // ── summarize(): onError + cancelFlag=true → early return ──────────

    @Test
    public void testSummarizeStreamingErrorCancelled() throws Exception {
        promptBuilder.setExecutionMode("terminal");
        session.addMessage(AgentMessage.executionCliComplete(
                Arrays.asList("$ cmd", "out"), true));
        cancelFlag.set(true);  // Cancelled!

        AgentPlan plan = new AgentPlan("cancel-plan", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Cmd", "cmd")));

        LlmHttpClient mockClient = mock(LlmHttpClient.class);
        AIConfigProvider mockConfig = mock(AIConfigProvider.class);
        when(mockConfig.getModel()).thenReturn("test-model");
        when(mockConfig.getAdapter()).thenReturn(null);

        doAnswer(inv -> {
            LlmResult callback = inv.getArgument(2);
            callback.onError(new RuntimeException("cancelled"));
            return null;
        }).when(mockClient).chatStream(
                any(LlmRequest.class), any(), any(LlmResult.class), any());

        RecordingSummarizeCallback cb = new RecordingSummarizeCallback();
        SummaryUseCase uc = createUseCaseWithMocks(plan, 0, cb, mockClient, mockConfig);

        // When cancelled, onError returns early WITHOUT calling onSummarizeDone.
        // Use runSummarizeBriefly (not runSummarizeAndWait) since done will never fire.
        runSummarizeBriefly(uc);

        // Callback should NOT have fired when cancelled
        assertFalse("onSummarizeDone should NOT fire when cancelled", cb.done);
        // No listener callbacks should fire
        assertNull("onSummaryToken should NOT fire when cancelled", listener.summaryToken);
    }

    /** Helper: get the summary token recorded by StubAgentListener (may be null). */
    private String getResetToken() {
        // StubAgentListener records onSummaryToken via its `token` field — but the
        // listener has both `token` (streaming token) and `summaryToken` (summary token).
        // Return summaryToken to check whether onSummaryReset was followed by a token.
        return listener.summaryToken;
    }
}
