package com.openterface.keymod.agent.testutil;

import com.openterface.keymod.agent.core.AgentController;
import com.openterface.keymod.agent.core.AgentPlan;
import com.openterface.keymod.agent.core.AgentState;

import java.util.ArrayList;
import java.util.List;

/**
 * Stub implementation of AgentController.AgentListener for testing.
 * <p>
 * Records all state changes and callback invocations for assertion.
 * All methods are no-ops by default.
 * </p>
 */
public class StubAgentListener implements AgentController.AgentListener {

    public final List<AgentState> stateChanges = new ArrayList<>();
    public AgentPlan planReady;
    public int executionProgressCurrentStep;
    public int executionProgressTotalSteps;
    public int retryAttempt;
    public int retryMaxAttempts;
    public boolean executionComplete;
    public String errorMessage;
    public int planTruncatedMax;
    public int stepStartIndex;
    public String stepStartTitle;
    public String token;
    public String summaryToken;

    @Override
    public void onStateChanged(AgentState state) {
        stateChanges.add(state);
    }

    @Override
    public void onPlanReady(AgentPlan plan) {
        this.planReady = plan;
    }

    @Override
    public void onExecutionProgress(int currentStep, int totalSteps) {
        this.executionProgressCurrentStep = currentStep;
        this.executionProgressTotalSteps = totalSteps;
    }

    @Override
    public void onRetry(int attempt, int maxAttempts) {
        this.retryAttempt = attempt;
        this.retryMaxAttempts = maxAttempts;
    }

    @Override
    public void onExecutionComplete() {
        this.executionComplete = true;
    }

    @Override
    public void onError(String message) {
        this.errorMessage = message;
    }

    @Override
    public void onPlanTruncated(int max) {
        this.planTruncatedMax = max;
    }

    @Override
    public void onStepStart(int index, String title) {
        this.stepStartIndex = index;
        this.stepStartTitle = title;
    }

    @Override
    public void onToken(String token) {
        this.token = token;
    }

    @Override
    public void onSummaryToken(String token) {
        this.summaryToken = token;
    }

    /**
     * Reset all recorded state.
     */
    public void reset() {
        stateChanges.clear();
        planReady = null;
        executionProgressCurrentStep = 0;
        executionProgressTotalSteps = 0;
        retryAttempt = 0;
        retryMaxAttempts = 0;
        executionComplete = false;
        errorMessage = null;
        planTruncatedMax = 0;
        stepStartIndex = 0;
        stepStartTitle = null;
        token = null;
        summaryToken = null;
    }
}
