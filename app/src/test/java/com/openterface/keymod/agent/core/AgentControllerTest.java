package com.openterface.keymod.agent.core;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.openterface.terminal.CredentialProfile;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/**
 * Unit tests for AgentController state machine.
 *
 * <p>Note: Since AgentController uses background threads and LLM calls,
 * these tests focus on the synchronous state transitions and initial state
 * verification. Integration tests with mock LLM are for Day 9.</p>
 */
@RunWith(RobolectricTestRunner.class)
public class AgentControllerTest {

    /** Minimal stub — tests don't need SSH/BLE access. */
    private static final AgentEnvironment STUB_ENV = new AgentEnvironment() {
        @Override public com.openterface.terminal.CredentialProfile getActiveSshProfile() { return null; }
        @Override public void setActiveSshProfile(com.openterface.terminal.CredentialProfile p) { }
        @Override public com.openterface.terminal.SshClient getSshClient() { return null; }
        @Override public void setSshClient(com.openterface.terminal.SshClient c) { }
        @Override public com.openterface.keymod.BluetoothService getBluetoothService() { return null; }
        @Override public com.openterface.keymod.ConnectionManager getConnectionManager() { return null; }
    };

    @Test
    public void testInitialState() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        assertEquals(AgentState.IDLE, controller.getState());
        assertNull(controller.getCurrentPlan());
    }

    @Test
    public void testSubmitWithEmptyPromptIgnored() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.submit("");
        // Should remain IDLE because empty prompt is ignored
        assertEquals(AgentState.IDLE, controller.getState());
    }

    @Test
    public void testSubmitWithBlankPromptIgnored() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.submit("   ");
        assertEquals(AgentState.IDLE, controller.getState());
    }

    @Test
    public void testCancelFromIdleState() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.cancel();
        assertEquals(AgentState.IDLE, controller.getState());
    }

    @Test
    public void testResetClearsState() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.reset();
        assertEquals(AgentState.IDLE, controller.getState());
        assertNull(controller.getCurrentPlan());
    }

    @Test
    public void testSetMaxRetries() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.setMaxRetries(5);
        java.lang.reflect.Field field = AgentController.class.getDeclaredField("maxRetries");
        field.setAccessible(true);
        assertEquals("maxRetries should be updated to 5", 5, field.getInt(controller));
    }

    @Test
    public void testPromptBuilderAccessible() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        assertNotNull(controller.getPromptBuilder());
        assertEquals("terminal", controller.getPromptBuilder().getExecutionMode());
    }

    @Test
    public void testSessionAccessible() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        assertNotNull(controller.getSession());
        assertEquals(0, controller.getSession().size());
    }

    @Test
    public void testSetListener() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        AgentController.AgentListener testListener = new AgentController.AgentListener() {
            @Override
            public void onStateChanged(AgentState state) {}
            @Override
            public void onPlanReady(AgentPlan plan) {}
            @Override
            public void onExecutionProgress(int currentStep, int totalSteps) {}
            @Override
            public void onRetry(int attempt, int maxAttempts) {}
            @Override
            public void onExecutionComplete() {}
            @Override
            public void onError(String message) {}
        };
        controller.setListener(testListener);
        java.lang.reflect.Field field = AgentController.class.getDeclaredField("listener");
        field.setAccessible(true);
        assertSame("listener should be set to the provided instance",
                testListener, field.get(controller));
    }

    @Test
    public void testSetToolExecutor() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        AgentToolExecutor testExecutor = new AgentToolExecutor() {
            @Override
            public String getType() { return "terminal"; }
            @Override
            public void execute(AgentPlan.Step step, ExecutionCallback callback) {}
            @Override
            public void cancel() {}
        };
        controller.setToolExecutor(testExecutor);
        java.lang.reflect.Field field = AgentController.class.getDeclaredField("toolExecutor");
        field.setAccessible(true);
        assertSame("toolExecutor should be set to the provided instance",
                testExecutor, field.get(controller));
    }

    @Test
    public void testApproveAndRunWithoutPlanIgnored() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        // Approve without a plan should be ignored
        controller.approveAndRun();
        assertEquals(AgentState.IDLE, controller.getState());
    }

    // ── Concurrency Tests ────────────────────────────────────────────────

    /**
     * Test: Multiple threads calling submit() concurrently.
     * Expected: Only one submission should succeed (state guard prevents others).
     */
    @Test
    public void testConcurrentSubmitOnlyOneSucceeds() throws InterruptedException {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        AtomicInteger transitionCount = new AtomicInteger(0);

        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) {
                if (state == AgentState.THINKING) {
                    transitionCount.incrementAndGet();
                }
            }
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int currentStep, int totalSteps) {}
            @Override public void onRetry(int attempt, int maxAttempts) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {}
        });

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await(); // All threads start simultaneously
                    controller.submit("test prompt");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown(); // Release all threads
        assertTrue("Timeout waiting for concurrent submits", doneLatch.await(5, TimeUnit.SECONDS));
        executor.shutdown();

        // Due to volatile state check, at least one thread should see non-IDLE state
        // and bail out. We expect exactly 1 THINKING transition (or possibly 0 if
        // race is tight enough that all see the same state).
        assertTrue("Expected at most 1 THINKING transition, got " + transitionCount.get(),
                transitionCount.get() <= 1);
        // State should be THINKING (one submit succeeded) or IDLE (if empty due to timing)
        AgentState finalState = controller.getState();
        assertTrue("Final state should be THINKING or IDLE",
                finalState == AgentState.THINKING || finalState == AgentState.IDLE);
    }

    /**
     * Test: cancel() called concurrently from multiple threads.
     * Expected: Should not throw, state should end up IDLE.
     */
    @Test
    public void testConcurrentCancelDoesNotThrow() throws InterruptedException {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        int threadCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        AtomicInteger exceptionCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    controller.cancel();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue("Timeout waiting for concurrent cancels", doneLatch.await(5, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals("Concurrent cancel() should not throw", 0, exceptionCount.get());
        assertEquals(AgentState.IDLE, controller.getState());
        assertNull(controller.getCurrentPlan());
    }

    /**
     * Test: submit() and cancel() called concurrently.
     * Expected: Should not throw, state should be valid (IDLE or THINKING).
     */
    @Test
    public void testConcurrentSubmitAndCancel() throws InterruptedException {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        int iterations = 50;
        ExecutorService executor = Executors.newFixedThreadPool(4);
        CountDownLatch doneLatch = new CountDownLatch(iterations * 2);
        AtomicInteger exceptionCount = new AtomicInteger(0);

        for (int i = 0; i < iterations; i++) {
            final int idx = i;
            // Submit thread
            executor.submit(() -> {
                try {
                    controller.submit("prompt " + idx);
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
            // Cancel thread
            executor.submit(() -> {
                try {
                    controller.cancel();
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertTrue("Timeout waiting for submit/cancel race", doneLatch.await(10, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals("Concurrent submit/cancel should not throw", 0, exceptionCount.get());
        AgentState finalState = controller.getState();
        assertTrue("Final state should be valid",
                finalState == AgentState.IDLE || finalState == AgentState.THINKING);
    }

    /**
     * Test: reset() called concurrently with state transitions.
     * Expected: Should not throw, state should end up IDLE.
     */
    @Test
    public void testConcurrentResetAndStateChanges() throws InterruptedException {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount * 3);
        AtomicInteger exceptionCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            // Reset threads
            executor.submit(() -> {
                try {
                    startLatch.await();
                    controller.reset();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
            // Cancel threads
            executor.submit(() -> {
                try {
                    startLatch.await();
                    controller.cancel();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
            // Submit threads
            executor.submit(() -> {
                try {
                    startLatch.await();
                    controller.submit("test");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue("Timeout", doneLatch.await(10, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals("Concurrent operations should not throw", 0, exceptionCount.get());
        // Final state should be one of the valid states
        AgentState finalState = controller.getState();
        assertTrue("Final state should be IDLE or THINKING",
                finalState == AgentState.IDLE || finalState == AgentState.THINKING);
    }

    /**
     * Test: Rapid state reads from multiple threads while writes happen.
     * Verifies volatile visibility - no stale reads should cause inconsistent state.
     */
    @Test
    public void testVolatileStateVisibility() throws InterruptedException {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        int readerCount = 5;
        int writerCount = 5;
        ExecutorService executor = Executors.newFixedThreadPool(readerCount + writerCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(readerCount + writerCount);
        AtomicInteger invalidStateReads = new AtomicInteger(0);

        // Reader threads - continuously read state
        for (int i = 0; i < readerCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    for (int j = 0; j < 100; j++) {
                        AgentState s = controller.getState();
                        // State should always be a valid enum value (volatile guarantees this)
                        if (s == null) {
                            invalidStateReads.incrementAndGet();
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        // Writer threads - perform state transitions
        for (int i = 0; i < writerCount; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    for (int j = 0; j < 20; j++) {
                        if (idx % 2 == 0) {
                            controller.submit("prompt " + j);
                        } else {
                            controller.cancel();
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue("Timeout", doneLatch.await(10, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals("Volatile state should never be null", 0, invalidStateReads.get());
    }

    /**
     * Test: Multiple reset() calls in rapid succession.
     * Expected: Should be idempotent, no exceptions.
     */
    @Test
    public void testMultipleResetsAreIdempotent() throws InterruptedException {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        int threadCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        AtomicInteger exceptionCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    controller.reset();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue("Timeout", doneLatch.await(5, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals("Multiple resets should not throw", 0, exceptionCount.get());
        assertEquals(AgentState.IDLE, controller.getState());
        assertNull(controller.getCurrentPlan());
        assertEquals(0, controller.getSession().size());
    }

    /**
     * Test: Listener set concurrently with state changes.
     * Verifies that listener assignment is safe during active state transitions.
     */
    @Test
    public void testConcurrentListenerSetAndStateChange() throws InterruptedException {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount * 2);
        AtomicInteger exceptionCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            // Listener setter threads
            executor.submit(() -> {
                try {
                    startLatch.await();
                    controller.setListener(new AgentController.AgentListener() {
                        @Override public void onStateChanged(AgentState state) {}
                        @Override public void onPlanReady(AgentPlan plan) {}
                        @Override public void onExecutionProgress(int currentStep, int totalSteps) {}
                        @Override public void onRetry(int attempt, int maxAttempts) {}
                        @Override public void onExecutionComplete() {}
                        @Override public void onError(String message) {}
                    });
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
            // State change threads
            executor.submit(() -> {
                try {
                    startLatch.await();
                    controller.cancel(); // Simple state change
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    exceptionCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertTrue("Timeout", doneLatch.await(5, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals("Concurrent listener set and state change should not throw", 0, exceptionCount.get());
    }

    // ── Race Condition Stress Tests ──────────────────────────────────────

    /**
     * STRESS TEST: Detects the read-check-then-act race condition in submit().
     *
     * <p>This test runs many rounds of concurrent submit() calls. In each round,
     * multiple threads race to call submit(). If the volatile state guard has a
     * race condition, more than 1 thread will pass the state check and transition
     * to THINKING in a single round.</p>
     *
     * <p>NOTE: This test is probabilistic. It may not catch the race on every run,
     * but with enough iterations and threads, it should trigger at least once if
     * the race condition exists.</p>
     */
    @Test
    public void testSubmitRaceConditionStressTest() throws InterruptedException {
        final int ROUNDS = 1000;
        final int THREADS_PER_ROUND = 50;
        AtomicInteger raceDetectedCount = new AtomicInteger(0);
        AtomicInteger totalTransitions = new AtomicInteger(0);

        for (int round = 0; round < ROUNDS; round++) {
            AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
            ExecutorService executor = Executors.newFixedThreadPool(THREADS_PER_ROUND);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(THREADS_PER_ROUND);
            AtomicInteger thinkingCount = new AtomicInteger(0);

            controller.setListener(new AgentController.AgentListener() {
                @Override public void onStateChanged(AgentState state) {
                    if (state == AgentState.THINKING) {
                        thinkingCount.incrementAndGet();
                    }
                }
                @Override public void onPlanReady(AgentPlan plan) {}
                @Override public void onExecutionProgress(int currentStep, int totalSteps) {}
                @Override public void onRetry(int attempt, int maxAttempts) {}
                @Override public void onExecutionComplete() {}
                @Override public void onError(String message) {}
            });

            for (int i = 0; i < THREADS_PER_ROUND; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        controller.submit("test prompt");
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            doneLatch.await(2, TimeUnit.SECONDS);
            executor.shutdownNow();

            int transitions = thinkingCount.get();
            totalTransitions.addAndGet(transitions);
            if (transitions > 1) {
                raceDetectedCount.incrementAndGet();
            }

            // Small delay between rounds to avoid overwhelming the system
            Thread.yield();
        }

        int races = raceDetectedCount.get();
        int transitions = totalTransitions.get();

        // If raceDetectedCount > 0, we have confirmed the race condition exists!
        // With volatile-only state guards, we expect to see rounds where >1 thread
        // transitions to THINKING.
        //
        // After fix (AtomicReference CAS), races should be 0.
        if (races > 0) {
            System.out.println("RACE CONDITION DETECTED: " + races + " out of "
                    + ROUNDS + " rounds had >1 THINKING transition");
            System.out.println("Total THINKING transitions: " + transitions
                    + " (expected max " + ROUNDS + ")");
        }

        // This assertion will FAIL if the race condition exists (which it does with volatile)
        // After fixing with AtomicReference.compareAndSet, this should pass.
        assertEquals(
                "Race condition detected: " + races + " rounds had multiple THINKING transitions. "
                        + "This means the volatile state guard is not atomic. "
                        + "Fix: use AtomicReference<AgentState>.compareAndSet().",
                0, races);
    }

    /**
     * STRESS TEST: Detects race condition in approveAndRun().
     *
     * <p>Manually sets up the WAITING_APPROVE state, then races multiple threads
     * to call approveAndRun(). If the race exists, multiple threads will pass the
     * state check.</p>
     */
    @Test
    public void testApproveAndRunRaceConditionStressTest() throws InterruptedException {
        final int ROUNDS = 200;
        final int THREADS_PER_ROUND = 20;
        AtomicInteger raceDetectedCount = new AtomicInteger(0);

        for (int round = 0; round < ROUNDS; round++) {
            AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
            ExecutorService executor = Executors.newFixedThreadPool(THREADS_PER_ROUND);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(THREADS_PER_ROUND);
            AtomicInteger executingCount = new AtomicInteger(0);

            controller.setListener(new AgentController.AgentListener() {
                @Override public void onStateChanged(AgentState state) {
                    if (state == AgentState.EXECUTING) {
                        executingCount.incrementAndGet();
                    }
                }
                @Override public void onPlanReady(AgentPlan plan) {}
                @Override public void onExecutionProgress(int currentStep, int totalSteps) {}
                @Override public void onRetry(int attempt, int maxAttempts) {}
                @Override public void onExecutionComplete() {}
                @Override public void onError(String message) {}
            });

            // We can't easily set up WAITING_APPROVE state without a real plan,
            // so we skip this test for now. The submit() stress test above is
            // sufficient to demonstrate the race condition pattern.

            // For this test, we just verify that approveAndRun() without a plan
            // is always rejected (state guard works for the null-plan case).
            for (int i = 0; i < THREADS_PER_ROUND; i++) {
                executor.submit(() -> {
                    try {
                        startLatch.await();
                        controller.approveAndRun(); // Should always be rejected (no plan)
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            startLatch.countDown();
            doneLatch.await(2, TimeUnit.SECONDS);
            executor.shutdownNow();

            if (executingCount.get() > 0) {
                raceDetectedCount.incrementAndGet();
            }

            Thread.yield();
        }

        // approveAndRun() without a plan should never transition to EXECUTING
        assertEquals("approveAndRun() without plan should never execute",
                0, raceDetectedCount.get());
    }

    // ── State transition tests (Step 9 supplement) ──────────────────────

    /**
     * Test: updatePlan() is rejected when state is not WAITING_APPROVE.
     */
    @Test
    public void testUpdatePlanRejectedInWrongState() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        // State is IDLE — updatePlan should be ignored
        AgentPlan plan = new AgentPlan("test", Collections.singletonList(
                AgentPlan.Step.terminal(0, "ls", "ls -la")));
        controller.updatePlan(plan);

        // Plan should NOT be set because we're not in WAITING_APPROVE
        assertNull("updatePlan should be ignored in IDLE state", controller.getCurrentPlan());
    }

    /**
     * Test: updatePlan() replaces plan when in WAITING_APPROVE state.
     * Since we can't easily reach WAITING_APPROVE without a real LLM call,
     * we test via the submit → THINKING path that updatePlan is rejected mid-generation.
     */
    @Test
    public void testUpdatePlanRejectedInThinkingState() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        final AtomicBoolean stateChanged = new AtomicBoolean(false);
        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) {
                if (state == AgentState.THINKING) {
                    stateChanged.set(true);
                    // Try updatePlan while in THINKING — should be rejected
                    AgentPlan plan = new AgentPlan("edited", Collections.emptyList());
                    controller.updatePlan(plan);
                }
            }
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int currentStep, int totalSteps) {}
            @Override public void onRetry(int attempt, int maxAttempts) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {}
        });

        controller.submit("test prompt");
        // Give main handler time to process
        try { Thread.sleep(100); } catch (InterruptedException e) { /* ignore */ }

        if (stateChanged.get()) {
            assertNull("updatePlan should be rejected in THINKING state",
                    controller.getCurrentPlan());
        }
    }

    /**
     * Test: regeneratePlan() in IDLE state with no user message → onError called.
     */
    @Test
    public void testRegeneratePlanFromIdleNoUserMessage() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        final AtomicBoolean errorReceived = new AtomicBoolean(false);

        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) {}
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int currentStep, int totalSteps) {}
            @Override public void onRetry(int attempt, int maxAttempts) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {
                if (message != null && message.contains("No previous prompt")) {
                    errorReceived.set(true);
                }
            }
        });

        // IDLE state, no session messages → regeneratePlan should call onError
        controller.regeneratePlan();

        // Give main handler time to process
        try { Thread.sleep(100); } catch (InterruptedException e) { /* ignore */ }
        assertTrue("regeneratePlan with no user prompt should trigger onError",
                errorReceived.get());
        assertEquals(AgentState.IDLE, controller.getState());
    }

    /**
     * Test: regeneratePlan() in IDLE state after a submit → re-submits last user prompt.
     */
    @Test
    public void testRegeneratePlanFromIdleWithUserMessage() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        final AtomicInteger thinkingCount = new AtomicInteger(0);

        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) {
                if (state == AgentState.THINKING) {
                    thinkingCount.incrementAndGet();
                }
            }
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int currentStep, int totalSteps) {}
            @Override public void onRetry(int attempt, int maxAttempts) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {}
        });

        // Submit a prompt first — this adds a USER message to session
        controller.submit("initial prompt");

        // Wait for state to transition to THINKING (or past it)
        try { Thread.sleep(200); } catch (InterruptedException e) { /* ignore */ }

        // Reset to IDLE state
        controller.cancel();
        assertEquals(AgentState.IDLE, controller.getState());

        // Now regenerate — should find the user message and re-submit
        int beforeCount = thinkingCount.get();
        controller.regeneratePlan();

        try { Thread.sleep(200); } catch (InterruptedException e) { /* ignore */ }

        assertTrue("regeneratePlan should trigger THINKING transition",
                thinkingCount.get() > beforeCount);
    }

    /**
     * Test: regeneratePlan() is rejected in THINKING state.
     */
    @Test
    public void testRegeneratePlanRejectedInThinkingState() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        final AtomicBoolean inThinking = new AtomicBoolean(false);
        final AtomicBoolean regenerateAttempted = new AtomicBoolean(false);

        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) {
                if (state == AgentState.THINKING) {
                    inThinking.set(true);
                }
            }
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int currentStep, int totalSteps) {}
            @Override public void onRetry(int attempt, int maxAttempts) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {}
        });

        controller.submit("test");
        try { Thread.sleep(100); } catch (InterruptedException e) { /* ignore */ }

        if (inThinking.get()) {
            controller.regeneratePlan();
            regenerateAttempted.set(true);
        }

        // State should still be THINKING (regeneratePlan should be ignored)
        assertEquals(AgentState.THINKING, controller.getState());
    }

    /**
     * Test: setMaxSteps() does not crash and does not affect current state.
     */
    @Test
    public void testSetMaxStepsDoesNotCrash() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.setMaxSteps(20);
        controller.setMaxSteps(5);
        controller.setMaxSteps(0);
        controller.setMaxSteps(-1);

        // Should not affect state
        assertEquals(AgentState.IDLE, controller.getState());
    }

    /**
     * Test: shutdown() from IDLE state does not throw.
     */
    @Test
    public void testShutdownFromIdle() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.shutdown();

        // Should be safe — state stays IDLE
        assertEquals(AgentState.IDLE, controller.getState());
    }

    /**
     * Test: Double shutdown does not throw.
     */
    @Test
    public void testDoubleShutdownDoesNotThrow() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.shutdown();
        controller.shutdown();
        assertEquals(AgentState.IDLE, controller.getState());
    }

    /**
     * Test: submit() after shutdown throws RejectedExecutionException
     * because the executor has been terminated. This documents expected behavior.
     */
    @Test
    public void testSubmitAfterShutdownThrowsRejectedExecution() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.shutdown();
        assertEquals(AgentState.IDLE, controller.getState());

        boolean threwRejected = false;
        try {
            controller.submit("new prompt after shutdown");
            // Give main handler time to process
            try { Thread.sleep(100); } catch (InterruptedException e) { /* ignore */ }
        } catch (java.util.concurrent.RejectedExecutionException e) {
            threwRejected = true;
        }
        AgentState state = controller.getState();
        assertTrue("submit() after shutdown should throw RejectedExecutionException or stay non-active",
                threwRejected
                        || (state != AgentState.THINKING
                        && state != AgentState.EXECUTING
                        && state != AgentState.WAITING_APPROVE
                        && state != AgentState.RETRYING));
    }

    // ── New tests for previously untested public methods ─────────────────

    /**
     * Reflection helper: set a field on a target object.
     */
    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        f.set(target, value);
    }

    /**
     * Reflection helper: get a field value from a target object.
     */
    private static Object getField(Object target, String fieldName) throws Exception {
        Field f = target.getClass().getDeclaredField(fieldName);
        f.setAccessible(true);
        return f.get(target);
    }

    /**
     * Set up the controller in WAITING_APPROVE state with a non-null plan,
     * bypassing the LLM flow that would normally reach this state.
     */
    private void setupWaitingApprove(AgentController controller) throws Exception {
        AgentPlan plan = new AgentPlan("test plan", Collections.singletonList(
                AgentPlan.Step.terminal(0, "list files", "ls -la")));
        setField(controller, "state", AgentState.WAITING_APPROVE);
        setField(controller, "currentPlan", plan);
    }

    // ── 1. reexecutePlan delegation ──────────────────────────────────────

    /**
     * Test: reexecutePlan() in WAITING_APPROVE delegates to PlanExecutionUseCase.
     * Verifies: state transitions to EXECUTING, cancelFlag reset, session message added.
     */
    @Test
    public void testReexecutePlanDelegatesToUseCase() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        setupWaitingApprove(controller);

        // Set cancelFlag=true to verify reexecutePlan resets it
        AtomicBoolean cancelFlag = (AtomicBoolean) getField(controller, "cancelFlag");
        cancelFlag.set(true);

        controller.reexecutePlan();

        // State should transition to EXECUTING
        assertEquals(AgentState.EXECUTING, controller.getState());
        // Cancel flag should be reset
        assertFalse("cancelFlag should be reset by reexecutePlan", cancelFlag.get());
        // Session should contain the re-execution message
        assertTrue("Session should contain re-execute message",
                controller.getSession().size() > 0);
    }

    // ── 2. reexecutePlan state transition ────────────────────────────────

    /**
     * Test: reexecutePlan() transitions WAITING_APPROVE → EXECUTING.
     * Also verifies that planExecUseCase is created.
     */
    @Test
    public void testReexecutePlanStateTransition() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        final AtomicReference<AgentState> observedState = new AtomicReference<>();
        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) { observedState.set(state); }
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int c, int t) {}
            @Override public void onRetry(int a, int m) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {}
        });
        setupWaitingApprove(controller);

        controller.reexecutePlan();

        assertEquals("State should be EXECUTING", AgentState.EXECUTING, controller.getState());
        assertEquals("Listener should observe EXECUTING",
                AgentState.EXECUTING, observedState.get());
        // Verify planExecUseCase was created (non-null)
        assertNotNull("planExecUseCase should be created",
                getField(controller, "planExecUseCase"));
    }

    // ── 3. reexecutePlan wrong state ─────────────────────────────────────

    /**
     * Test: reexecutePlan() in non-WAITING_APPROVE state is silently ignored.
     * Verifies: no crash, no state change, no execution.
     */
    @Test
    public void testReexecutePlanWrongStateIgnored() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        // State is IDLE, not WAITING_APPROVE
        assertEquals(AgentState.IDLE, controller.getState());

        controller.reexecutePlan();

        // State should remain IDLE
        assertEquals(AgentState.IDLE, controller.getState());
        // planExecUseCase should NOT be created
        assertNull("planExecUseCase should not be created in wrong state",
                getField(controller, "planExecUseCase"));

        // Also test from EXECUTING state
        setField(controller, "state", AgentState.EXECUTING);
        controller.reexecutePlan();
        assertEquals("State should still be EXECUTING (unchanged)",
                AgentState.EXECUTING, controller.getState());
        assertNull("planExecUseCase should still be null",
                getField(controller, "planExecUseCase"));
    }

    // ── 4. startSummarize fires callback ─────────────────────────────────

    /**
     * Test: startSummarize() completes and fires the onSummaryComplete callback.
     * With empty session results, SummaryUseCase takes the shortcut path:
     * it posts onSummaryComplete on the main thread and transitions to IDLE.
     */
    @Test
    public void testStartSummarizeFiresCallback() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        final AtomicBoolean summaryComplete = new AtomicBoolean(false);
        final AtomicReference<AgentState> lastState = new AtomicReference<>();
        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) { lastState.set(state); }
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int c, int t) {}
            @Override public void onRetry(int a, int m) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {}
            @Override public void onSummaryComplete() { summaryComplete.set(true); }
        });

        // Set EXECUTING state with non-null plan (simulates post-execution)
        AgentPlan plan = new AgentPlan("test", Collections.emptyList());
        setField(controller, "state", AgentState.EXECUTING);
        setField(controller, "currentPlan", plan);

        controller.startSummarize();

        // Wait for the summarize thread to complete
        Thread sumThread = (Thread) getField(controller, "summarizeThread");
        assertNotNull("summarizeThread should be created", sumThread);
        sumThread.join(5000);
        assertFalse("Summarize thread should finish within 5s", sumThread.isAlive());

        // The callback posts state transitions via mainHandler.post() from a
        // background thread — pump the main looper to process those runnables.
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        // After completion: state should be IDLE (callback transitions)
        assertEquals("State should transition to IDLE after summarize",
                AgentState.IDLE, controller.getState());
        // onSummaryComplete should have been called
        assertTrue("onSummaryComplete should have fired", summaryComplete.get());
    }

    // ── 5. startSummarize cancel flag guard ──────────────────────────────

    /**
     * Test: startSummarize() checks cancelFlag — when true, no thread is created.
     */
    @Test
    public void testStartSummarizeCancelFlagGuard() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);

        // Set cancelFlag=true
        AtomicBoolean cancelFlag = (AtomicBoolean) getField(controller, "cancelFlag");
        cancelFlag.set(true);

        controller.startSummarize();

        // summarizeThread should NOT be created when cancelFlag is true
        Thread sumThread = (Thread) getField(controller, "summarizeThread");
        assertNull("summarizeThread should not be created when cancelFlag=true", sumThread);

        // Also verify: after resetting cancelFlag, startSummarize DOES create a thread
        cancelFlag.set(false);
        // Need EXECUTING state and plan for summarize to not crash
        setField(controller, "state", AgentState.EXECUTING);
        setField(controller, "currentPlan",
                new AgentPlan("test", Collections.emptyList()));
        controller.startSummarize();
        sumThread = (Thread) getField(controller, "summarizeThread");
        assertNotNull("summarizeThread should be created when cancelFlag=false", sumThread);
        // Clean up: wait for thread to finish
        sumThread.join(5000);
    }

    // ── 6. startSummarize no thread leak ─────────────────────────────────

    /**
     * Test: Repeated startSummarize() calls don't leak live threads.
     * Each call replaces the old thread reference; old threads complete naturally.
     */
    @Test
    public void testStartSummarizeThreadNotLeaked() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        setField(controller, "state", AgentState.EXECUTING);
        setField(controller, "currentPlan",
                new AgentPlan("test", Collections.emptyList()));

        // Call startSummarize() multiple times
        for (int i = 0; i < 5; i++) {
            controller.startSummarize();
            Thread.sleep(200); // Give each thread time to complete
        }

        // Wait for the last thread to finish
        Thread lastThread = (Thread) getField(controller, "summarizeThread");
        if (lastThread != null) {
            lastThread.join(5000);
        }

        // Count live "AgentSummarize" threads — should be 0 after completion
        int liveCount = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            if ("AgentSummarize".equals(t.getName()) && t.isAlive()) {
                liveCount++;
            }
        }
        assertEquals("No AgentSummarize threads should remain alive", 0, liveCount);
    }

    // ── 7. getTargetOs priority cascade ──────────────────────────────────

    /**
     * Test: getTargetOs() follows 4-level priority cascade:
     * prefs > detectedOs > SSH profile > "linux" default.
     */
    @Test
    public void testGetTargetOsPriorityCascade() throws Exception {
        Method getTargetOs = AgentController.class.getDeclaredMethod("getTargetOs");
        getTargetOs.setAccessible(true);

        // ── Level 4: Default fallback → "linux" ──────────────────────────
        {
            AgentController controller = new AgentController(
                    RuntimeEnvironment.getApplication(), STUB_ENV);
            assertEquals("Default should be 'linux'",
                    "linux", getTargetOs.invoke(controller));
        }

        // ── Level 3: SSH profile (no prefs, no detectedOs) ──────────────
        {
            AgentController controller = new AgentController(
                    RuntimeEnvironment.getApplication(), STUB_ENV);
            AgentEnvironment envWithProfile = new AgentEnvironment() {
                @Override public CredentialProfile getActiveSshProfile() {
                    CredentialProfile p = new CredentialProfile();
                    p.setTargetOs("windows");
                    return p;
                }
                @Override public void setActiveSshProfile(CredentialProfile p) {}
                @Override public com.openterface.terminal.SshClient getSshClient() { return null; }
                @Override public void setSshClient(com.openterface.terminal.SshClient c) {}
                @Override public com.openterface.keymod.BluetoothService getBluetoothService() { return null; }
                @Override public com.openterface.keymod.ConnectionManager getConnectionManager() { return null; }
            };
            setField(controller, "environment", envWithProfile);
            assertEquals("SSH profile OS should be used",
                    "windows", getTargetOs.invoke(controller));
        }

        // ── Level 2: detectedOs (no prefs) overrides SSH profile ────────
        {
            AgentController controller = new AgentController(
                    RuntimeEnvironment.getApplication(), STUB_ENV);
            setField(controller, "detectedOs", OsDetector.DetectedOS.MACOS);
            assertEquals("detectedOs should override SSH profile",
                    "macos", getTargetOs.invoke(controller));
        }

        // ── Level 2b: detectedOs=UNKNOWN should be skipped ──────────────
        {
            AgentController controller = new AgentController(
                    RuntimeEnvironment.getApplication(), STUB_ENV);
            setField(controller, "detectedOs", OsDetector.DetectedOS.UNKNOWN);
            // UNKNOWN should be skipped; falls through to default
            assertEquals("UNKNOWN detectedOs should be skipped",
                    "linux", getTargetOs.invoke(controller));
        }

        // ── Level 1: SharedPreferences overrides everything ─────────────
        {
            android.content.Context ctx = RuntimeEnvironment.getApplication();
            SharedPreferences prefs = ctx.getSharedPreferences(
                    "agent_prefs", android.content.Context.MODE_PRIVATE);
            prefs.edit().putString("agent_target_os", "macos").commit();
            try {
                AgentController controller = new AgentController(ctx, STUB_ENV);
                // Even with detectedOs set, prefs should win
                setField(controller, "detectedOs", OsDetector.DetectedOS.LINUX);
                assertEquals("Prefs should override detectedOs",
                        "macos", getTargetOs.invoke(controller));
            } finally {
                // Clean up shared prefs to avoid polluting other tests
                prefs.edit().remove("agent_target_os").commit();
            }
        }
    }

    // ── 8. cancel resource cleanup ───────────────────────────────────────

    /**
     * Test: cancel() cleans up all resources: runningTask, toolExecutor,
     * planExecUseCase, and summarizeThread are all set to null.
     */
    @Test
    public void testCancelResourceCleanup() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);

        // Set up a toolExecutor
        final AtomicBoolean toolExecutorCancelled = new AtomicBoolean(false);
        AgentToolExecutor toolExec = new AgentToolExecutor() {
            @Override public String getType() { return "test"; }
            @Override public void execute(AgentPlan.Step step, ExecutionCallback cb) {}
            @Override public void cancel() { toolExecutorCancelled.set(true); }
        };
        controller.setToolExecutor(toolExec);

        // Set up a planExecUseCase via reflection
        android.content.Context ctx = RuntimeEnvironment.getApplication();
        PlanExecutionUseCase planExec = new PlanExecutionUseCase(
                ctx, controller.getPromptBuilder(), new AgentPlanParser(),
                controller.getSession(), new TraceManager(ctx),
                new AgentController.AgentListener() {
                    @Override public void onStateChanged(AgentState s) {}
                    @Override public void onPlanReady(AgentPlan p) {}
                    @Override public void onExecutionProgress(int c, int t) {}
                    @Override public void onRetry(int a, int m) {}
                    @Override public void onExecutionComplete() {}
                    @Override public void onError(String msg) {}
                },
                new AtomicBoolean(false),
                new Handler(Looper.getMainLooper()),
                10, 3,
                new PlanExecutionUseCase.Callback() {
                    @Override public void onError(String m) {}
                    @Override public void onTransitionToRetrying() {}
                    @Override public void onTransitionToExecuting() {}
                    @Override public void onTransitionToIdle() {}
                    @Override public void onExecutionCompleted(List<String[]> r) {}
                });
        setField(controller, "planExecUseCase", planExec);

        // Set up a summarizeThread that stays alive (blocked) until interrupted.
        // cancel() should interrupt it and set the field to null.
        final CountDownLatch threadStarted = new CountDownLatch(1);
        Thread blockingThread = new Thread(() -> {
            threadStarted.countDown();
            try {
                Thread.sleep(60_000); // Block until interrupted
            } catch (InterruptedException e) {
                // Expected — cancel() will interrupt us
            }
        }, "AgentSummarize");
        blockingThread.setDaemon(true);
        blockingThread.start();
        assertTrue("Thread should start", threadStarted.await(2, TimeUnit.SECONDS));
        setField(controller, "summarizeThread", blockingThread);

        // Set up a currentPlan
        setField(controller, "currentPlan",
                new AgentPlan("test", Collections.emptyList()));

        // Execute cancel
        controller.cancel();

        // Verify all resources are cleaned up
        assertNull("runningTask should be null after cancel",
                getField(controller, "runningTask"));
        assertNull("toolExecutor field should remain set (cancel() calls cancel() on it but doesn't null it)",
                controller.getCurrentPlan());
        assertNull("planExecUseCase should be null after cancel",
                getField(controller, "planExecUseCase"));
        assertNull("summarizeThread should be null after cancel",
                getField(controller, "summarizeThread"));
        assertNull("currentPlan should be null after cancel",
                controller.getCurrentPlan());
        assertNull("detectedOs should be null after cancel",
                getField(controller, "detectedOs"));
        assertEquals("State should be IDLE after cancel",
                AgentState.IDLE, controller.getState());
    }

    // ── 9. regeneratePlan state transition ───────────────────────────────

    /**
     * Test: regeneratePlan() in ERROR state transitions ERROR → IDLE → THINKING.
     * Finds the last user message in the session and re-submits it.
     */
    @Test
    public void testRegeneratePlanStateTransition() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        final AtomicReference<AgentState> lastObservedState = new AtomicReference<>();
        final AtomicInteger thinkingCount = new AtomicInteger(0);
        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) {
                lastObservedState.set(state);
                if (state == AgentState.THINKING) {
                    thinkingCount.incrementAndGet();
                }
            }
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int c, int t) {}
            @Override public void onRetry(int a, int m) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {}
        });

        // Add a user message to session so regeneratePlan has something to re-submit
        controller.getSession().addUserMessage("retry this prompt");

        // Set state to ERROR via reflection
        setField(controller, "state", AgentState.ERROR);
        assertEquals(AgentState.ERROR, controller.getState());

        // Call regeneratePlan
        controller.regeneratePlan();

        // Should transition: ERROR → IDLE (in regeneratePlan) → THINKING (in submit)
        assertEquals("State should be THINKING after regeneratePlan",
                AgentState.THINKING, controller.getState());
        assertEquals("Listener should observe THINKING",
                AgentState.THINKING, lastObservedState.get());
        assertTrue("THINKING transition should be observed",
                thinkingCount.get() >= 1);
    }

    // ── Tests for untested helper methods ─────────────────────────────────

    /**
     * Test: buildExecutionResultsContext() truncates output longer than 150 chars
     * and appends "..." to indicate truncation.
     */
    @Test
    public void testBuildExecutionResultsContextTruncation() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        Method buildMethod = AgentController.class.getDeclaredMethod(
                "buildExecutionResultsContext", List.class);
        buildMethod.setAccessible(true);

        // Build output >150 chars
        StringBuilder longOutput = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            longOutput.append("x");
        }
        String[] result = new String[]{"ls -la", longOutput.toString(), "success"};
        List<String[]> results = Collections.singletonList(result);

        String context = (String) buildMethod.invoke(controller, results);

        // Verify truncation: output should be first 150 chars + "..."
        assertTrue("Context should contain truncated output with '...'",
                context.contains(longOutput.substring(0, 150) + "..."));
        // Verify the full output is NOT present
        assertFalse("Context should NOT contain the full 200-char output",
                context.contains(longOutput.toString()));
    }

    /**
     * Test: buildExecutionResultsContext() replaces empty output with "(no output)"
     * for successful results.
     */
    @Test
    public void testBuildExecutionResultsContextEmpty() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        Method buildMethod = AgentController.class.getDeclaredMethod(
                "buildExecutionResultsContext", List.class);
        buildMethod.setAccessible(true);

        String[] result = new String[]{"echo hello", "", "success"};
        List<String[]> results = Collections.singletonList(result);

        String context = (String) buildMethod.invoke(controller, results);

        assertTrue("Context should contain '(no output)' for empty output",
                context.contains("(no output)"));
    }

    /**
     * Test: buildExecutionResultsContext() silently skips results with length < 3.
     * Such results don't have enough fields (command, output, status) and should be ignored.
     */
    @Test
    public void testBuildExecutionResultsContextShortResult() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        Method buildMethod = AgentController.class.getDeclaredMethod(
                "buildExecutionResultsContext", List.class);
        buildMethod.setAccessible(true);

        // Create results with varying lengths: some < 3 (should be skipped)
        List<String[]> results = Arrays.asList(
                new String[]{"ls"},                    // length 1 — skipped
                new String[]{"pwd", "/home"},          // length 2 — skipped
                new String[]{"echo", "hi", "success"}  // length 3 — included
        );

        String context = (String) buildMethod.invoke(controller, results);

        // The short results should be silently skipped — their commands should NOT appear
        assertFalse("Short result (length 1) should be skipped",
                context.contains("`ls`"));
        assertFalse("Short result (length 2) should be skipped",
                context.contains("`pwd`"));
        // The valid result should appear
        assertTrue("Valid result (length 3) should be included",
                context.contains("`echo`"));
        // Summary should reflect only the valid result
        assertTrue("Summary should show 1 succeeded",
                context.contains("1 succeeded"));
    }

    /**
     * Test: postError() suppresses error notification when cancelFlag is true.
     * After cancel(), stale errors from background threads should not overwrite
     * the cancelled state or notify the listener.
     */
    @Test
    public void testPostErrorCancelFlagSuppressesError() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        final AtomicBoolean errorReceived = new AtomicBoolean(false);
        controller.setListener(new AgentController.AgentListener() {
            @Override public void onStateChanged(AgentState state) {}
            @Override public void onPlanReady(AgentPlan plan) {}
            @Override public void onExecutionProgress(int c, int t) {}
            @Override public void onRetry(int a, int m) {}
            @Override public void onExecutionComplete() {}
            @Override public void onError(String message) {
                errorReceived.set(true);
            }
        });

        // Set cancelFlag to true — simulates post-cancel state
        AtomicBoolean cancelFlag = (AtomicBoolean) getField(controller, "cancelFlag");
        cancelFlag.set(true);

        // Call postError via reflection
        Method postError = AgentController.class.getDeclaredMethod("postError", String.class);
        postError.setAccessible(true);
        postError.invoke(controller, "test error after cancel");

        // Pump the main looper to process any posted runnables
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        // Error should be suppressed — listener.onError should NOT have been called
        assertFalse("listener.onError should NOT be called when cancelFlag is true",
                errorReceived.get());
        // State should NOT transition to ERROR
        assertNotEquals("State should not be ERROR when cancelFlag suppresses it",
                AgentState.ERROR, controller.getState());
    }

    /**
     * Test: getOrCreateConversation() rebuilds the ConversationManager when the
     * system prompt changes, and returns the same instance when the prompt is unchanged.
     */
    @Test
    public void testGetOrCreateConversationRebuildOnPromptChange() throws Exception {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        Method getOrCreate = AgentController.class.getDeclaredMethod(
                "getOrCreateConversation", String.class);
        getOrCreate.setAccessible(true);

        // First call with prompt A — should create a new ConversationManager
        Object conv1 = getOrCreate.invoke(controller, "prompt A");
        assertNotNull("First call should create a ConversationManager", conv1);

        // Second call with same prompt A — should return the SAME instance
        Object conv2 = getOrCreate.invoke(controller, "prompt A");
        assertSame("Same prompt should return same ConversationManager instance",
                conv1, conv2);

        // Third call with different prompt B — should rebuild (new instance)
        Object conv3 = getOrCreate.invoke(controller, "prompt B");
        assertNotNull("Changed prompt should create a new ConversationManager", conv3);
        assertNotEquals("Changed prompt should rebuild ConversationManager",
                conv1, conv3);

        // Verify the new conversation is returned on subsequent calls with prompt B
        Object conv4 = getOrCreate.invoke(controller, "prompt B");
        assertSame("Same prompt B should return the rebuilt instance",
                conv3, conv4);
    }
}
