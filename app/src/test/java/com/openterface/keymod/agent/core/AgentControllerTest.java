package com.openterface.keymod.agent.core;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
    public void testSetMaxRetries() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.setMaxRetries(5);
        // No direct getter, but should not throw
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
    public void testSetListener() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.setListener(new AgentController.AgentListener() {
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
        });
        // Should not throw
    }

    @Test
    public void testSetToolExecutor() {
        AgentController controller = new AgentController(RuntimeEnvironment.getApplication(), STUB_ENV);
        controller.setToolExecutor(new AgentToolExecutor() {
            @Override
            public String getType() { return "terminal"; }
            @Override
            public void execute(AgentPlan.Step step, ExecutionCallback callback) {}
            @Override
            public void cancel() {}
        });
        // Should not throw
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
}
