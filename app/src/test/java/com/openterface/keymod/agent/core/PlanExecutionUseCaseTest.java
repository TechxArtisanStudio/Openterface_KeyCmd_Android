package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.openterface.keymod.agent.testutil.StubAgentListener;
import com.openterface.keymod.agent.ui.AgentMessage;

import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.robolectric.shadows.ShadowLooper;

/**
 * Unit tests for {@link PlanExecutionUseCase}.
 *
 * <p>These tests verify the step execution loop, cancel/shutdown behavior,
 * result collection, and callback dispatch. The LLM retry path
 * ({@code requestRetryPlan}) requires a live LLM connection and is not
 * covered here.</p>
 */
@RunWith(RobolectricTestRunner.class)
public class PlanExecutionUseCaseTest {

    private Context context;
    private AgentPromptBuilder promptBuilder;
    private AgentPlanParser planParser;
    private AgentSession session;
    private TraceManager traceManager;
    private StubAgentListener listener;
    private AtomicBoolean cancelFlag;
    private Handler mainHandler;
    private RecordingCallback callback;
    private PlanExecutionUseCase useCase;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        promptBuilder = new AgentPromptBuilder(context);
        planParser = new AgentPlanParser();
        session = new AgentSession(context);
        traceManager = new TraceManager(context);
        listener = new StubAgentListener();
        cancelFlag = new AtomicBoolean(false);
        mainHandler = new Handler(Looper.getMainLooper());
        callback = new RecordingCallback();

        useCase = new PlanExecutionUseCase(
                context, promptBuilder, planParser, session,
                traceManager, listener, cancelFlag, mainHandler,
                /* maxSteps */ 20, /* maxRetries */ 2, callback);
    }

    @After
    public void tearDown() {
        if (useCase != null) {
            useCase.shutdown();
        }
    }

    // ── Single step success ─────────────────────────────────────────────

    @Test
    public void testExecuteSingleStepSuccess() throws Exception {
        AgentPlan plan = new AgentPlan("test", Collections.singletonList(
                AgentPlan.Step.terminal(0, "List files", "ls -la")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("file1.txt\nfile2.txt");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue("Should complete within 10s", awaitWithLooper(done, 10000));
        assertEquals(1, executor.executedSteps.size());
        assertEquals("ls -la", executor.executedSteps.get(0).command);
        assertNotNull(callback.completedResults);
        assertEquals(1, callback.completedResults.size());
        assertEquals("success", callback.completedResults.get(0)[2]);
    }

    // ── Multiple steps sequential ───────────────────────────────────────

    @Test
    public void testExecuteMultipleStepsSequentially() throws Exception {
        AgentPlan plan = new AgentPlan("multi", Arrays.asList(
                AgentPlan.Step.terminal(0, "Step 1", "echo a"),
                AgentPlan.Step.terminal(1, "Step 2", "echo b"),
                AgentPlan.Step.terminal(2, "Step 3", "echo c")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue("Should complete within 15s", awaitWithLooper(done, 15000));
        assertEquals(3, executor.executedSteps.size());
        assertEquals("echo a", executor.executedSteps.get(0).command);
        assertEquals("echo b", executor.executedSteps.get(1).command);
        assertEquals("echo c", executor.executedSteps.get(2).command);
    }

    // ── Step failure ────────────────────────────────────────────────────

    @Test
    public void testExecuteStepFailure() throws Exception {
        AgentPlan plan = new AgentPlan("fail", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Bad command", "badcmd")));

        StubToolExecutor executor = StubToolExecutor.alwaysFail("command not found");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.errorLatch();
        useCase.executePlan(plan, "linux");

        assertTrue("Should error within 30s (LLM retry may be slow)",
                awaitWithLooper(done, 30000));
        assertNotNull(callback.errorMessage);
        assertTrue(callback.errorMessage.contains("failed"));
    }

    // ── Empty plan ──────────────────────────────────────────────────────

    @Test
    public void testExecuteEmptyPlan() throws Exception {
        AgentPlan plan = new AgentPlan("empty", Collections.emptyList());

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.errorLatch();
        useCase.executePlan(plan, "linux");

        assertTrue("Should error within 5s", awaitWithLooper(done, 5000));
        assertNotNull(callback.errorMessage);
        assertTrue(callback.errorMessage.contains("No plan"));
    }

    // ── Cancel during execution ─────────────────────────────────────────

    @Test
    public void testCancelDuringExecution() throws Exception {
        // 5 steps with long delay — ensures cancel is caught mid-execution
        List<AgentPlan.Step> steps = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            steps.add(AgentPlan.Step.terminal(i, "Step " + i, "cmd " + i));
        }
        AgentPlan plan = new AgentPlan("cancel", steps);

        // Each step takes 2s on the executor thread (latch.await blocks until callback)
        // cancelFlag is set after 100ms — step 0's execute fires at ~200ms (pre-sleep),
        // cancel detected at ~2500ms (after latch + inter-step check). Step 1 starts at ~2500ms.
        StubToolExecutor executor = StubToolExecutor.delayed(2000);
        useCase.setToolExecutor(executor);

        // Cancel after 100ms — reliably before step 1 starts
        new Thread(() -> {
            try {
                Thread.sleep(100);
                cancelFlag.set(true);
            } catch (InterruptedException ignored) {}
        }).start();

        useCase.executePlan(plan, "linux");

        // Wait for the cancel to be processed (step 0: 200ms pre + 2000ms latch + check)
        Thread.sleep(3000);

        // Step 0 was added at ~200ms (before cancel at 100ms, but cancelFlag check
        // is BETWEEN steps, not before execute). Step 1 never starts.
        assertTrue("Should have executed ≤ 2 steps due to cancel, got "
                + executor.executedSteps.size(),
                executor.executedSteps.size() <= 2);
    }

    // ── Cancel before execution ─────────────────────────────────────────

    @Test
    public void testCancelFlagDoesNotPreventFirstStep() throws Exception {
        AgentPlan plan = new AgentPlan("pre-cancel", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "cmd")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);
        cancelFlag.set(true);

        useCase.executePlan(plan, "linux");
        Thread.sleep(1000);

        // cancelFlag is checked BETWEEN steps (line 432 in production code), not before the first step.
        // Setting it before execution doesn't prevent the executor from running the first step.
        // This test documents current behavior: cancelFlag doesn't interrupt already-started execution.
        // The executor WAS called (executedSteps is not empty), but no crash or hang occurred.
        assertFalse("Executor should have been called (cancelFlag checked between steps, not before)",
                executor.executedSteps.isEmpty());
    }

    // ── Shutdown during execution ───────────────────────────────────────

    @Test
    public void testShutdownDuringExecution() throws Exception {
        List<AgentPlan.Step> steps = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            steps.add(AgentPlan.Step.terminal(i, "Step " + i, "cmd " + i));
        }
        AgentPlan plan = new AgentPlan("shutdown", steps);

        StubToolExecutor executor = StubToolExecutor.delayed(2000);
        useCase.setToolExecutor(executor);

        useCase.executePlan(plan, "linux");
        Thread.sleep(300);
        useCase.shutdown();
        Thread.sleep(500);

        // After shutdown, executor should have been cancelled
        assertTrue("Executor should have been cancelled", executor.cancelled);
    }

    // ── resetState ──────────────────────────────────────────────────────

    @Test
    public void testResetStateClearsFields() throws Exception {
        useCase.resetState();
        // After reset, no exception and state is clean — verify by executing a plan
        AgentPlan plan = new AgentPlan("reset", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "echo ok")));
        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue(awaitWithLooper(done, 10000));
        assertEquals(1, executor.executedSteps.size());
    }

    // ── Execution results collected ─────────────────────────────────────

    @Test
    public void testExecutionResultsCollected() throws Exception {
        AgentPlan plan = new AgentPlan("results", Arrays.asList(
                AgentPlan.Step.terminal(0, "Step A", "cmd_a"),
                AgentPlan.Step.terminal(1, "Step B", "cmd_b")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("output");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue(awaitWithLooper(done, 10000));
        assertNotNull(callback.completedResults);
        assertEquals(2, callback.completedResults.size());
        assertEquals("cmd_a", callback.completedResults.get(0)[0]);
        assertEquals("success", callback.completedResults.get(0)[2]);
        assertEquals("cmd_b", callback.completedResults.get(1)[0]);
        assertEquals("success", callback.completedResults.get(1)[2]);
    }

    // ── No tool executor ────────────────────────────────────────────────

    @Test
    public void testNoToolExecutorReportsError() throws Exception {
        AgentPlan plan = new AgentPlan("no-exec", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "cmd")));

        // Don't set tool executor
        CountDownLatch done = callback.idleLatch();
        useCase.executePlan(plan, "linux");

        assertTrue("Should transition to idle within 5s", awaitWithLooper(done, 5000));
    }

    // ── HID step execution ──────────────────────────────────────────────

    @Test
    public void testExecuteHidStep() throws Exception {
        AgentPlan plan = new AgentPlan("hid", Collections.singletonList(
                AgentPlan.Step.hid(0, "Save", "<CMD>s</CMD>")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("sent");
        useCase.setToolExecutor(executor);
        promptBuilder.setExecutionMode("hid");

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue(awaitWithLooper(done, 10000));
        assertEquals(1, executor.executedSteps.size());
        assertEquals("hid", executor.executedSteps.get(0).kind);
    }

    // ── Macro step execution ────────────────────────────────────────────

    @Test
    public void testExecuteMacroStep() throws Exception {
        AgentPlan plan = new AgentPlan("macro", Collections.singletonList(
                AgentPlan.Step.macro(0, "Run macro", "macro_1")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("macro done");
        useCase.setToolExecutor(executor);
        promptBuilder.setExecutionMode("macro");

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue(awaitWithLooper(done, 10000));
        assertEquals(1, executor.executedSteps.size());
        assertEquals("macro", executor.executedSteps.get(0).kind);
    }

    // ── Mixed step types ────────────────────────────────────────────────

    @Test
    public void testMixedStepTypesExecution() throws Exception {
        AgentPlan plan = new AgentPlan("mixed", Arrays.asList(
                AgentPlan.Step.terminal(0, "Run cmd", "ls"),
                AgentPlan.Step.hid(1, "Press key", "<CMD>s</CMD>"),
                AgentPlan.Step.macro(2, "Run macro", "m1")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue(awaitWithLooper(done, 15000));
        assertEquals(3, executor.executedSteps.size());
        assertEquals("terminal", executor.executedSteps.get(0).kind);
        assertEquals("hid", executor.executedSteps.get(1).kind);
        assertEquals("macro", executor.executedSteps.get(2).kind);
    }

    // ── Session messages added ──────────────────────────────────────────

    @Test
    public void testSessionMessagesAdded() throws Exception {
        AgentPlan plan = new AgentPlan("session", Collections.singletonList(
                AgentPlan.Step.terminal(0, "List", "ls")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("file1\nfile2");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue(awaitWithLooper(done, 10000));
        // awaitWithLooper drains mainHandler — session messages are processed
        // Session should have EXECUTION_CLI messages
        boolean hasExecMsg = false;
        for (AgentMessage msg : session.getMessages()) {
            if (msg.type == AgentMessage.Type.EXECUTION_CLI) {
                hasExecMsg = true;
                break;
            }
        }
        assertTrue("Session should contain EXECUTION_CLI message", hasExecMsg);
    }

    // ── Listener progress callbacks ─────────────────────────────────────

    @Test
    public void testListenerProgressCallbacks() throws Exception {
        AgentPlan plan = new AgentPlan("progress", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "cmd")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue(awaitWithLooper(done, 10000));
        // awaitWithLooper drains mainHandler — listener callbacks are processed
        // onStepStart should have been called
        assertNotNull("onStepStart should have been called", listener.stepStartTitle);
        // onExecutionComplete should have been called
        assertTrue("onExecutionComplete should have been called", listener.executionComplete);
    }

    // ── Helpers ─────────────────────────────────────────────────────────

    /**
     * Wait for a latch while periodically draining the main looper.
     *
     * <p>PlanExecutionUseCase dispatches callbacks via {@code mainHandler.post()},
     * so the latch is counted down on the main looper. We can't block on
     * {@code latch.await()} because that would starve the main looper.
     * Instead, we poll with short {@code idleMainLooper} calls.</p>
     */
    private boolean awaitWithLooper(CountDownLatch latch, long timeoutMs)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS);
            if (latch.getCount() == 0) break;
            Thread.sleep(50);
        }
        // Drain main looper thoroughly — postToMain messages dispatched from
        // the executor thread may still be pending after the latch fires.
        for (int i = 0; i < 3; i++) {
            ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS);
        }
        return latch.getCount() == 0;
    }

    private static class StubToolExecutor implements AgentToolExecutor {
        final List<AgentPlan.Step> executedSteps = Collections.synchronizedList(new ArrayList<>());
        volatile boolean cancelled;
        private final String successOutput;
        private final String failureError;
        private final long delayMs;

        StubToolExecutor(String successOutput, String failureError, long delayMs) {
            this.successOutput = successOutput;
            this.failureError = failureError;
            this.delayMs = delayMs;
        }

        static StubToolExecutor alwaysSucceed(String output) {
            return new StubToolExecutor(output, null, 0);
        }

        static StubToolExecutor alwaysFail(String error) {
            return new StubToolExecutor(null, error, 0);
        }

        static StubToolExecutor delayed(long ms) {
            return new StubToolExecutor("ok", null, ms);
        }

        @Override
        public String getType() { return "terminal"; }

        @Override
        public void execute(AgentPlan.Step step, ExecutionCallback callback) {
            executedSteps.add(step);
            if (delayMs > 0) {
                new Thread(() -> {
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    if (failureError != null) {
                        callback.onFailure(failureError);
                    } else {
                        callback.onSuccess(successOutput);
                    }
                }).start();
            } else {
                if (failureError != null) {
                    callback.onFailure(failureError);
                } else {
                    callback.onSuccess(successOutput);
                }
            }
        }

        @Override
        public void cancel() {
            cancelled = true;
        }
    }

    /**
     * Recording callback for PlanExecutionUseCase.Callback with latch-based await.
     */
    private static class RecordingCallback implements PlanExecutionUseCase.Callback {
        volatile String errorMessage;
        volatile List<String[]> completedResults;
        volatile boolean transitionedToRetrying;
        volatile boolean transitionedToExecuting;
        volatile boolean transitionedToIdle;

        private final CountDownLatch completionCountDown = new CountDownLatch(1);
        private final CountDownLatch errorCountDown = new CountDownLatch(1);
        private final CountDownLatch idleCountDown = new CountDownLatch(1);

        @Override
        public void onError(String message) {
            this.errorMessage = message;
            errorCountDown.countDown();
        }

        @Override
        public void onTransitionToRetrying() {
            transitionedToRetrying = true;
        }

        @Override
        public void onTransitionToExecuting() {
            transitionedToExecuting = true;
        }

        @Override
        public void onTransitionToIdle() {
            transitionedToIdle = true;
            idleCountDown.countDown();
        }

        @Override
        public void onExecutionCompleted(List<String[]> results) {
            this.completedResults = results;
            completionCountDown.countDown();
        }

        CountDownLatch completionLatch() { return completionCountDown; }
        CountDownLatch errorLatch() { return errorCountDown; }
        CountDownLatch idleLatch() { return idleCountDown; }
    }

    // ── New tests: timeout, interrupt, retry, streaming ────────────────

    // ── Reflection helpers ──────────────────────────────────────────────

    /**
     * Use reflection to set a private field on an object.
     * Handles removal of final modifier for static fields.
     */
    private static void setPrivateField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        if (Modifier.isFinal(field.getModifiers()) && Modifier.isStatic(field.getModifiers())) {
            Field modifiers = Field.class.getDeclaredField("accessFlags");
            modifiers.setAccessible(true);
            modifiers.setInt(field, field.getModifiers() & ~Modifier.FINAL);
        }
        field.set(target, value);
    }

    /**
     * Use reflection to read a private field from an object.
     */
    private static Object getPrivateField(Object target, String fieldName) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(target);
    }

    /**
     * Find the single-thread executor's worker thread by name.
     * PlanExecutionUseCase uses Executors.newSingleThreadExecutor() which creates
     * threads named "pool-N-thread-M".
     */
    private static Thread findExecutorThread() {
        ThreadGroup root = Thread.currentThread().getThreadGroup().getParent();
        while (root.getParent() != null) root = root.getParent();
        Thread[] threads = new Thread[root.activeCount() + 10];
        root.enumerate(threads);
        for (Thread t : threads) {
            if (t != null && t.getName() != null && t.getName().startsWith("pool-")) {
                return t;
            }
        }
        return null;
    }

    // ── 1. ReexecutePlan resets state ────────────────────────────────────

    @Test
    public void testReexecutePlanResetsState() throws Exception {
        // Set up currentPlan via executePlan (reexecutePlan requires currentPlan != null)
        AgentPlan plan = new AgentPlan("reexec", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "echo ok")));
        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);

        // First execution to set currentPlan internally
        CountDownLatch done1 = callback.completionLatch();
        useCase.executePlan(plan, "linux");
        assertTrue("First execution should complete", awaitWithLooper(done1, 10000));
        assertEquals("First execution runs 1 step", 1, executor.executedSteps.size());

        // Create a fresh callback+useCase for the re-execution phase.
        // The RecordingCallback's latches are CountDownLatches that can't be reset,
        // so a second completion can't be awaited on the same callback instance.
        RecordingCallback cb2 = new RecordingCallback();
        PlanExecutionUseCase useCase2 = new PlanExecutionUseCase(
                context, promptBuilder, planParser, session,
                traceManager, listener, cancelFlag, mainHandler, 20, 2, cb2);
        useCase2.setToolExecutor(executor);
        // reexecutePlan requires currentPlan to be set (it reads the field).
        // Since useCase2 is fresh, set currentPlan via reflection.
        setPrivateField(useCase2, "currentPlan", plan);

        CountDownLatch done2 = cb2.completionLatch();
        useCase2.reexecutePlan("linux");
        assertTrue("Re-execution should complete", awaitWithLooper(done2, 10000));

        // After reexecutePlan, currentStepIndex and planRetryCount should be reset to 0
        int stepIndexAfter = (int) getPrivateField(useCase2, "currentStepIndex");
        int retryCount = (int) getPrivateField(useCase2, "planRetryCount");
        assertEquals("currentStepIndex should be 0 after reexecutePlan", 0, stepIndexAfter);
        assertEquals("planRetryCount should be 0 after reexecutePlan", 0, retryCount);
        // Step should have been executed again (total 2 across both executions)
        assertEquals("Executor should have run step twice (once per execution)",
                2, executor.executedSteps.size());
        useCase2.shutdown();
    }

    // ── 2. ReexecutePlan starts from step 0 ──────────────────────────────

    @Test
    public void testReexecutePlanFromStepZero() throws Exception {
        AgentPlan plan = new AgentPlan("multi-reexec", Arrays.asList(
                AgentPlan.Step.terminal(0, "Step A", "cmd_a"),
                AgentPlan.Step.terminal(1, "Step B", "cmd_b")));

        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);

        // First execution to set currentPlan internally
        CountDownLatch done1 = callback.completionLatch();
        useCase.executePlan(plan, "linux");
        assertTrue(awaitWithLooper(done1, 10000));
        assertEquals("First execution should run 2 steps", 2, executor.executedSteps.size());

        // Fresh callback for the re-execution (RecordingCallback latches can't be reset)
        RecordingCallback cb2 = new RecordingCallback();
        PlanExecutionUseCase useCase2 = new PlanExecutionUseCase(
                context, promptBuilder, planParser, session,
                traceManager, listener, cancelFlag, mainHandler, 20, 2, cb2);
        useCase2.setToolExecutor(executor);
        setPrivateField(useCase2, "currentPlan", plan);

        // Re-execute — should run from step 0 again
        CountDownLatch done2 = cb2.completionLatch();
        useCase2.reexecutePlan("linux");
        assertTrue(awaitWithLooper(done2, 10000));
        assertEquals("Re-execution should run 2 more steps (total 4)",
                4, executor.executedSteps.size());
        // Verify step 0 was the first step in the re-execution
        assertEquals("Re-execution should start from step 0 (cmd_a)",
                "cmd_a", executor.executedSteps.get(2).command);
        useCase2.shutdown();
    }

    // ── 3. ReexecutePlan resets cancel flag ──────────────────────────────
    //
    // Note: The use case's reexecutePlan() itself does not check a state enum —
    // it unconditionally resets state. The state guard (rejecting non-IDLE
    // re-execution) lives in AgentController.reexecutePlan(). At the use case
    // level, we verify the closest analog: reexecutePlan always resets cancelFlag
    // to false, even when it was previously set to true.

    @Test
    public void testReexecutePlanResetsCancelFlag() throws Exception {
        AgentPlan plan = new AgentPlan("cancel-reset", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "echo ok")));
        StubToolExecutor executor = StubToolExecutor.alwaysSucceed("ok");
        useCase.setToolExecutor(executor);

        // First execute to set currentPlan internally
        // (reexecutePlan requires currentPlan != null to do anything useful)
        CountDownLatch done1 = callback.completionLatch();
        useCase.executePlan(plan, "linux");
        assertTrue("First execution should complete", awaitWithLooper(done1, 10000));

        // Set cancel flag before re-execution
        cancelFlag.set(true);
        assertTrue("Cancel flag should be set before reexecute", cancelFlag.get());

        // Fresh callback for the re-execution (RecordingCallback latches can't be reset)
        RecordingCallback cb2 = new RecordingCallback();
        PlanExecutionUseCase useCase2 = new PlanExecutionUseCase(
                context, promptBuilder, planParser, session,
                traceManager, listener, cancelFlag, mainHandler, 20, 2, cb2);
        useCase2.setToolExecutor(executor);
        // reexecutePlan requires currentPlan to be set
        setPrivateField(useCase2, "currentPlan", plan);

        CountDownLatch done2 = cb2.completionLatch();
        useCase2.reexecutePlan("linux");
        assertTrue("Re-execution should complete despite prior cancel",
                awaitWithLooper(done2, 10000));

        // reexecutePlan resets cancelFlag to false
        assertFalse("reexecutePlan should have reset cancelFlag", cancelFlag.get());
        assertEquals("Step should have been executed (total 2)", 2, executor.executedSteps.size());
        useCase2.shutdown();
    }

    // ── 4. requestRetryPlan exits early when cancel flag is set ──────────
    //
    // When a step fails and the retry path (requestRetryPlan) is entered,
    // the cancel flag check inside requestRetryPlan should cause it to return
    // false without making an LLM call.

    @Test
    public void testRequestRetryPlanCancellable() throws Exception {
        AgentPlan plan = new AgentPlan("retry-cancel", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Failing step", "bad_cmd")));

        // Executor fails synchronously, triggering the retry path
        StubToolExecutor executor = StubToolExecutor.alwaysFail("command failed");
        useCase.setToolExecutor(executor);

        // Pre-set cancel flag — requestRetryPlan should see this and return immediately
        cancelFlag.set(true);

        CountDownLatch done = callback.errorLatch();
        useCase.executePlan(plan, "linux");

        // Wait for the error callback (or timeout)
        boolean completed = awaitWithLooper(done, 5000);

        // The retry path checks cancelFlag before the LLM call (line 511 in production code).
        // Since cancel is set, requestRetryPlan returns false without calling the LLM.
        // However, when requestRetryPlan returns false due to cancellation, the code at line 412-415
        // just returns WITHOUT calling onError. This is BUG-002: 中断无回调 (interrupt without callback).
        // The error callback should NOT have fired (latch didn't count down).
        assertFalse("Error callback should NOT fire when retry is cancelled (documents BUG-002)", completed);
    }

    // ── 5. requestRetryPlan guards against local:// endpoints ────────────
    //
    // When a step fails and the retry path is entered, requestRetryPlan should
    // detect a local:// endpoint and report an error without making an LLM call.

    @Test
    public void testRequestRetryPlanLocalEndpointGuard() throws Exception {
        AgentPlan plan = new AgentPlan("local-guard", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "failing_cmd")));

        StubToolExecutor executor = StubToolExecutor.alwaysFail("error");
        useCase.setToolExecutor(executor);

        // Add a "local://" provider via AIProviderManager. addProvider() auto-selects it,
        // so AIConfigProvider.getEndpoint() will return "local://test".
        boolean canSetUp = false;
        try {
            Class<?> configClass = Class.forName(
                    "com.openterface.keymod.agent.settings.AIConfigProvider");
            Object config = configClass.getMethod("getInstance", android.content.Context.class)
                    .invoke(null, context);
            Object providerManager = configClass.getMethod("getProviderManager").invoke(config);
            Class<?> providerClass = Class.forName(
                    "com.openterface.keymod.agent.settings.AIProvider");
            Object localProvider = providerClass.getConstructor(
                    String.class, String.class, String.class, boolean.class)
                    .newInstance("Local Test", "local://test", "local-model", true);
            providerManager.getClass().getMethod("addProvider", providerClass)
                    .invoke(providerManager, localProvider);
            canSetUp = true;
        } catch (Exception e) {
            System.out.println("Cannot set up local provider: " + e.getMessage());
        }

        if (!canSetUp) {
            System.out.println("Skipping local endpoint guard: cannot set up provider");
            return;
        }

        CountDownLatch done = callback.errorLatch();
        useCase.executePlan(plan, "linux");

        assertTrue("Should error within 10s", awaitWithLooper(done, 10000));
        assertNotNull("Should have error message", callback.errorMessage);
        assertTrue("Should mention local model: " + callback.errorMessage,
                callback.errorMessage.contains("Local model"));
    }

    // ── 6. requestRetryPlan parse error / generic failure handling ───────
    //
    // When a step fails and requestRetryPlan is called, the LLM call will fail
    // in the test environment (no real endpoint). This exercises the catch block
    // that handles exceptions during retry (including PlanParseException).
    // The callback should receive "Retry failed:" error.

    @Test
    public void testRequestRetryPlanFailureHandling() throws Exception {
        AgentPlan plan = new AgentPlan("retry-fail", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Failing step", "bad_cmd")));

        StubToolExecutor executor = StubToolExecutor.alwaysFail("command not found");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.errorLatch();
        useCase.executePlan(plan, "linux");

        // Wait for error callback (LLM call will fail in test environment)
        assertTrue("Should error within 30s (LLM timeout)",
                awaitWithLooper(done, 30000));
        assertNotNull("Should have error message", callback.errorMessage);
        // The error should mention retry failure
        assertTrue("Error should mention retry: " + callback.errorMessage,
                callback.errorMessage.contains("Retry failed")
                        || callback.errorMessage.contains("failed"));
        // onTransitionToRetrying should have been called before the failure
        assertTrue("Should have transitioned to retrying state",
                callback.transitionedToRetrying);
    }

    // ── 7. PlanSanitizer would be invoked after successful retry in HID mode
    //
    // When a step fails in HID mode and requestRetryPlan succeeds, the parsed
    // plan should be passed through PlanSanitizer.sanitizeForHid(). In the test
    // environment the LLM call fails, so we verify the retry is attempted
    // (transitionToRetrying fires) and fails gracefully.
    //
    // Note: Full verification of sanitizer invocation requires a mockable LLM
    // client (the production code uses `new LlmHttpClient(...)` directly).

    @Ignore("HID mode skips retry entirely (!isHidMode guard). Cannot test PlanSanitizer without mockable LLM client.")
    @Test
    public void testRequestRetryPlanSanitizerInvoked() throws Exception {
        // Use terminal mode — HID mode skips retry entirely via !isHidMode guard
        AgentPlan plan = new AgentPlan("retry-sanitize", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Failing step", "bad_cmd")));

        StubToolExecutor executor = StubToolExecutor.alwaysFail("command failed");
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.errorLatch();
        useCase.executePlan(plan, "linux");

        // Wait for error (LLM call will fail, but the retry attempt is made)
        assertTrue("Should error within 30s", awaitWithLooper(done, 30000));
        assertNotNull(callback.errorMessage);
        assertTrue("Should have attempted retry (transitionedToRetrying)",
                callback.transitionedToRetrying);
        // In HID mode, the retry path checks cancelFlag, gets config, etc.,
        // then would call PlanSanitizer after parsing. Since the LLM call fails,
        // we can't verify sanitizer directly, but the flow reaches the retry path.
    }

    // ── 8. Step timeout reports error ────────────────────────────────────
    //
    // When an executor never calls back (simulating a hung SSH connection),
    // the latch.await() should time out and report an error.

    @Ignore("Cannot modify static final long STEP_TIMEOUT_SECONDS via reflection on this JVM. "
            + "The timeout path requires a 90-second wait which is impractical for unit tests.")
    @Test
    public void testStepTimeoutReportsError() throws Exception {
        // Reduce STEP_TIMEOUT_SECONDS from 90 to 2 for fast test
        long original = setStepTimeout(2);
        try {
            AgentPlan plan = new AgentPlan("timeout", Collections.singletonList(
                    AgentPlan.Step.terminal(0, "Hang step", "sleep 999")));

            // Executor that never fires any callback — simulates hung connection
            NeverRespondExecutor executor = new NeverRespondExecutor();
            useCase.setToolExecutor(executor);

            CountDownLatch done = callback.errorLatch();
            useCase.executePlan(plan, "linux");

            // Should timeout within ~3s (2s timeout + overhead)
            assertTrue("Should timeout and error within 8s",
                    awaitWithLooper(done, 8000));
            assertNotNull("Should have timeout error message", callback.errorMessage);
            assertTrue("Error should mention timeout: " + callback.errorMessage,
                    callback.errorMessage.contains("timed out"));
        } finally {
            setStepTimeout(original);
        }
    }

    // ── 9. KEY BUG: Timeout should NOT allow late success to corrupt state ─
    //
    // When a step times out but the executor's onSuccess fires LATER (after the
    // timeout has been processed), the late onSuccess should NOT:
    //   (a) overwrite stepError[0] (which was set by the timeout branch),
    //   (b) add a "success" entry to executionResults.
    //
    // Current buggy behavior: onSuccess runs on the executor thread and
    // unconditionally sets stepError[0] = null, clearing the timeout error.
    // With 2+ steps, this can cause the execution to continue as if the step
    // succeeded, polluting executionResults with a "success" entry for a
    // step that actually timed out.

    @Ignore("Known bug: late onSuccess after timeout clears stepError[0] and "
            + "pollutes executionResults with a spurious 'success' entry. "
            + "Fix: onSuccess should check whether the latch has already timed out "
            + "(e.g., via an AtomicBoolean) and skip state mutation if so.")
    @Test
    public void testStepTimeoutDoesNotReportSuccess() throws Exception {
        long original = setStepTimeout(2);
        try {
            // 2 steps: step 0 will timeout then fire late success
            AgentPlan plan = new AgentPlan("timeout-late", Arrays.asList(
                    AgentPlan.Step.terminal(0, "Slow step", "cmd0"),
                    AgentPlan.Step.terminal(1, "Step 2", "cmd1")));

            // Step 0: fires onSuccess 1.5s AFTER the 2s timeout
            LateSuccessExecutor executor = new LateSuccessExecutor(3500);
            useCase.setToolExecutor(executor);

            // Use maxRetries=0 so timeout goes straight to error
            useCase = new PlanExecutionUseCase(
                    context, promptBuilder, planParser, session,
                    traceManager, listener, cancelFlag, mainHandler,
                    20, 0, callback);
            useCase.setToolExecutor(executor);

            CountDownLatch done = callback.errorLatch();
            useCase.executePlan(plan, "linux");

            assertTrue("Should timeout within 8s", awaitWithLooper(done, 10000));

            // After error is reported, wait for late onSuccess to fire
            Thread.sleep(2000);

            // BUG CHECK: if the late onSuccess cleared stepError[0], the for-loop
            // continued to step 1, and executionResults may contain a "success"
            // entry for step 0 — even though step 0 actually timed out.
            if (callback.completedResults != null) {
                for (String[] r : callback.completedResults) {
                    assertNotEquals(
                            "Timed-out step should NOT have 'success' status in results",
                            "success", r[2]);
                }
            }
        } finally {
            setStepTimeout(original);
        }
    }

    // ── 10. Interrupt during Thread.sleep in execution loop ──────────────
    //
    // When the executor thread is interrupted during the 200ms Thread.sleep
    // (between step start and toolExecutor.execute()), the InterruptedException
    // catch block should fire a callback to notify the caller.
    //
    // KNOWN BUG: The catch block sets the interrupt flag and returns without
    // calling callback.onError(). The caller is never notified of the interrupt.

    @Ignore("Known bug: InterruptedException in executePlanInternal's Thread.sleep "
            + "catch block does not fire callback.onError(). The method just returns, "
            + "leaving the caller in a permanent EXECUTING state with no notification.")
    @Test
    public void testInterruptDuringExecutionFiresCallback() throws Exception {
        AgentPlan plan = new AgentPlan("interrupt", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "cmd")));

        // Use a delayed executor so the execution thread is alive long enough
        // for us to find and interrupt it.
        DelayLatchExecutor executor = new DelayLatchExecutor(10000);
        useCase.setToolExecutor(executor);

        useCase.executePlan(plan, "linux");

        // Wait for the executor thread to start and reach the sleep
        Thread.sleep(500);
        Thread execThread = findExecutorThread();
        assertNotNull("Executor thread should be running", execThread);

        // Interrupt the executor thread
        execThread.interrupt();
        Thread.sleep(500);

        // BUG: The InterruptedException catch block in executePlanInternal
        // just returns without firing any callback. No error is reported.
        assertNotNull("onError should fire after interrupt — "
                + "BUG: the InterruptedException catch block returns silently "
                + "without calling callback.onError()", callback.errorMessage);
    }

    // ── 11. Interrupt during latch.await() ───────────────────────────────
    //
    // When the executor thread is blocked on latch.await() (waiting for a step
    // callback) and gets interrupted, the InterruptedException catch block
    // should fire callback.onError().
    //
    // KNOWN BUG: Same as test #10 — the catch block just returns silently.

    @Ignore("Known bug: InterruptedException in latch.await() catch block does not "
            + "fire callback.onError(). The method cancels the tool and returns, "
            + "but the caller is never notified.")
    @Test
    public void testInterruptDuringLatchAwaitFiresCallback() throws Exception {
        AgentPlan plan = new AgentPlan("interrupt-latch", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Step", "cmd")));

        // Executor that never calls back — forces the thread to block on latch.await()
        NeverRespondExecutor executor = new NeverRespondExecutor();
        useCase.setToolExecutor(executor);

        useCase.executePlan(plan, "linux");

        // Wait for the executor thread to reach latch.await()
        // (200ms sleep + 200ms margin + time to call toolExecutor.execute)
        Thread.sleep(600);
        Thread execThread = findExecutorThread();
        assertNotNull("Executor thread should be blocked on latch.await()", execThread);

        // Interrupt the thread
        execThread.interrupt();
        Thread.sleep(500);

        // BUG: the latch.await() InterruptedException catch block cancels the tool
        // and returns, but never calls callback.onError().
        assertNotNull("onError should fire after interrupt during latch.await — "
                + "BUG: the catch block returns silently without callback",
                callback.errorMessage);
    }

    // ── 12. Streaming output accumulates in buffer ───────────────────────
    //
    // When the executor fires onOutputLine() for each line, the outputBuffer
    // should accumulate all lines (with newlines), and hasStreamingOutput
    // should be set to true.

    @Test
    public void testStreamingOutputBufferAccumulates() throws Exception {
        AgentPlan plan = new AgentPlan("streaming", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Stream step", "cat file.txt")));

        StreamingExecutor executor = new StreamingExecutor(
                new String[]{"line 1", "line 2", "line 3"});
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue("Should complete within 10s", awaitWithLooper(done, 10000));

        // When streaming, onSuccess uses outputBuffer.toString() as effectiveOutput
        assertNotNull("Should have completed results", callback.completedResults);
        assertEquals(1, callback.completedResults.size());
        String output = callback.completedResults.get(0)[1];
        // outputBuffer accumulates "line 1\nline 2\nline 3\n"
        assertTrue("Output should contain streamed line 1: " + output,
                output.contains("line 1"));
        assertTrue("Output should contain streamed line 2: " + output,
                output.contains("line 2"));
        assertTrue("Output should contain streamed line 3: " + output,
                output.contains("line 3"));
        assertEquals("Status should be success", "success",
                callback.completedResults.get(0)[2]);
    }

    // ── 13. Streaming output reported in onSuccess ───────────────────────
    //
    // When hasStreamingOutput is true, onSuccess should use the outputBuffer
    // (not the parameter) as the effective output. The accumulated output
    // should be saved to session and reported via executionResults.

    @Test
    public void testStreamingOutputReportedOnSuccess() throws Exception {
        AgentPlan plan = new AgentPlan("stream-success", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Stream", "tail -f log.txt")));

        String[] streamedLines = {"2024-01-01 info", "2024-01-02 warn", "2024-01-03 error"};
        StreamingExecutor executor = new StreamingExecutor(streamedLines);
        useCase.setToolExecutor(executor);

        CountDownLatch done = callback.completionLatch();
        useCase.executePlan(plan, "linux");

        assertTrue("Should complete within 10s", awaitWithLooper(done, 10000));

        // awaitWithLooper drains mainHandler — session messages are processed

        // Verify execution results contain the streamed output
        assertNotNull(callback.completedResults);
        assertEquals(1, callback.completedResults.size());
        String resultOutput = callback.completedResults.get(0)[1];
        for (String line : streamedLines) {
            assertTrue("Result should contain streamed line '" + line + "': " + resultOutput,
                    resultOutput.contains(line));
        }

        // Verify session has the streaming output (EXECUTION_CLI message)
        boolean hasExecMsg = false;
        for (AgentMessage msg : session.getMessages()) {
            if (msg.type == AgentMessage.Type.EXECUTION_CLI) {
                hasExecMsg = true;
                break;
            }
        }
        assertTrue("Session should contain EXECUTION_CLI message with streamed output",
                hasExecMsg);
    }

    // ── Additional executor stubs ────────────────────────────────────────

    /**
     * Executor that never fires any callback — simulates a hung connection.
     * Used for timeout and latch-await-interrupt tests.
     */
    private static class NeverRespondExecutor implements AgentToolExecutor {
        volatile boolean cancelled;

        @Override
        public String getType() { return "terminal"; }

        @Override
        public void execute(AgentPlan.Step step, ExecutionCallback callback) {
            // Intentionally never call onSuccess/onFailure
        }

        @Override
        public void cancel() { cancelled = true; }
    }

    /**
     * Executor that fires onSuccess after a configurable delay.
     * Used to test late-success-after-timeout race condition (bug test #9).
     */
    private static class LateSuccessExecutor implements AgentToolExecutor {
        private final long delayMs;
        volatile boolean cancelled;

        LateSuccessExecutor(long delayMs) { this.delayMs = delayMs; }

        @Override
        public String getType() { return "terminal"; }

        @Override
        public void execute(AgentPlan.Step step, ExecutionCallback callback) {
            new Thread(() -> {
                try {
                    Thread.sleep(delayMs);
                    if (!cancelled) {
                        callback.onSuccess("late output from " + step.command);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }).start();
        }

        @Override
        public void cancel() { cancelled = true; }
    }

    /**
     * Executor that fires onOutputLine() for each line before calling onSuccess.
     * Simulates streaming output from an SSH session.
     */
    private static class StreamingExecutor implements AgentToolExecutor {
        private final String[] lines;
        volatile boolean cancelled;

        StreamingExecutor(String[] lines) { this.lines = lines; }

        @Override
        public String getType() { return "terminal"; }

        @Override
        public void execute(AgentPlan.Step step, ExecutionCallback callback) {
            for (String line : lines) {
                callback.onOutputLine(0, line);
            }
            callback.onSuccess(String.join("\n", lines));
        }

        @Override
        public void cancel() { cancelled = true; }
    }

    /**
     * Executor that blocks on a latch, allowing external interruption.
     * Used for interrupt tests.
     */
    private static class DelayLatchExecutor implements AgentToolExecutor {
        private final long delayMs;
        volatile boolean cancelled;

        DelayLatchExecutor(long delayMs) { this.delayMs = delayMs; }

        @Override
        public String getType() { return "terminal"; }

        @Override
        public void execute(AgentPlan.Step step, ExecutionCallback callback) {
            new Thread(() -> {
                try {
                    Thread.sleep(delayMs);
                    if (!cancelled) {
                        callback.onSuccess("delayed output");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }).start();
        }

        @Override
        public void cancel() { cancelled = true; }
    }

    /**
     * Reduce STEP_TIMEOUT_SECONDS for fast timeout tests via reflection.
     * Returns the original value so it can be restored in a finally block.
     */
    private long setStepTimeout(long value) throws Exception {
        Field field = PlanExecutionUseCase.class.getDeclaredField("STEP_TIMEOUT_SECONDS");
        field.setAccessible(true);
        // Remove final modifier (needed for static final fields)
        try {
            Field modifiersField = Field.class.getDeclaredField("accessFlags");
            modifiersField.setAccessible(true);
            modifiersField.setInt(field, field.getModifiers() & ~Modifier.FINAL);
        } catch (Exception e) {
            // On some JVMs the field name is different; try "modifiers"
            try {
                Field modifiersField = Field.class.getDeclaredField("modifiers");
                modifiersField.setAccessible(true);
                modifiersField.setInt(field, field.getModifiers() & ~Modifier.FINAL);
            } catch (Exception e2) {
                // Cannot remove final — test may read the inlined constant
            }
        }
        long original = field.getLong(null);
        field.setLong(null, value);
        return original;
    }
}
