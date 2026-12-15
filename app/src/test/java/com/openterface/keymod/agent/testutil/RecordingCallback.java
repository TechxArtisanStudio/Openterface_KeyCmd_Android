package com.openterface.keymod.agent.testutil;

import com.openterface.keymod.agent.core.AgentToolExecutor;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Recording callback for synchronous test assertions.
 * <p>
 * Captures success/failure results and progress updates from executor callbacks.
 * Provides latch-based await for synchronous testing of async operations.
 * </p>
 */
public class RecordingCallback implements AgentToolExecutor.ExecutionCallback {

    private final CountDownLatch latch = new CountDownLatch(1);
    public String success;
    public String failure;
    public boolean progressReported;
    public int progressStepIndex;
    public int progressTotalSteps;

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
        progressReported = true;
        progressStepIndex = stepIndex;
        progressTotalSteps = totalSteps;
    }

    /**
     * Wait for callback completion.
     *
     * @param timeout maximum time to wait
     * @param unit    time unit
     * @return true if completed, false if timeout
     * @throws InterruptedException if interrupted
     */
    public boolean awaitCompletion(long timeout, TimeUnit unit) throws InterruptedException {
        return latch.await(timeout, unit);
    }
}
