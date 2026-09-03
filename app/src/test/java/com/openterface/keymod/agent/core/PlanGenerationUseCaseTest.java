package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.openterface.keymod.agent.llm.ConversationManager;
import com.openterface.keymod.agent.testutil.StubAgentEnvironment;
import com.openterface.keymod.agent.testutil.StubAgentListener;
import com.openterface.terminal.CredentialProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Unit tests for {@link PlanGenerationUseCase}.
 *
 * <p>Focuses on testable methods: {@code getTargetOs()} priority chain
 * and {@code estimateTaskComplexity()} scoring. The full
 * {@code generatePlan()} flow requires a live LLM connection and is
 * covered by integration tests.</p>
 */
@RunWith(RobolectricTestRunner.class)
public class PlanGenerationUseCaseTest {

    private Context context;
    private StubAgentEnvironment environment;
    private AgentPromptBuilder promptBuilder;
    private AgentPlanParser planParser;
    private AgentSession session;
    private TraceManager traceManager;
    private StubAgentListener listener;
    private AtomicBoolean cancelFlag;
    private Handler mainHandler;
    private TestCallback callback;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        // Reset prefs to known state — remove target OS key
        context.getSharedPreferences("agent_prefs", Context.MODE_PRIVATE)
                .edit().remove("agent_target_os").commit();
        environment = new StubAgentEnvironment();
        promptBuilder = new AgentPromptBuilder(context);
        planParser = new AgentPlanParser();
        session = new AgentSession(context);
        traceManager = new TraceManager(context);
        listener = new StubAgentListener();
        cancelFlag = new AtomicBoolean(false);
        mainHandler = new Handler(Looper.getMainLooper());
        callback = new TestCallback();

        // Clear any leftover agent_prefs
        SharedPreferences prefs = context.getSharedPreferences("agent_prefs", Context.MODE_PRIVATE);
        prefs.edit().remove("agent_target_os").apply();
    }

    // ── getTargetOs: Priority 1 — User's explicit choice ────────────────

    @Test
    public void testGetTargetOsFromUserPrefs() {
        SharedPreferences prefs = context.getSharedPreferences("agent_prefs", Context.MODE_PRIVATE);
        prefs.edit().putString("agent_target_os", "windows").apply();

        PlanGenerationUseCase uc = createUseCase();
        assertEquals("windows", uc.getTargetOs());
    }

    @Test
    public void testGetTargetOsUserPrefsOverridesAll() {
        // Set user pref AND profile AND detectedOs
        SharedPreferences prefs = context.getSharedPreferences("agent_prefs", Context.MODE_PRIVATE);
        prefs.edit().putString("agent_target_os", "linux").commit();

        CredentialProfile profile = new CredentialProfile();
        profile.setTargetOs("macos");
        environment.withSshProfile(profile);

        PlanGenerationUseCase uc = createUseCase();
        assertEquals("User pref should have highest priority", "linux", uc.getTargetOs());
    }

    // ── getTargetOs: Priority 3 — Profile's targetOs ────────────────────

    @Test
    public void testGetTargetOsFromProfile() {
        CredentialProfile profile = new CredentialProfile();
        profile.setTargetOs("linux");
        environment.withSshProfile(profile);

        PlanGenerationUseCase uc = createUseCase();
        assertEquals("linux", uc.getTargetOs());
    }

    @Test
    public void testGetTargetOsFromProfileEmpty() {
        CredentialProfile profile = new CredentialProfile();
        profile.setTargetOs(""); // empty — should fall through to default
        environment.withSshProfile(profile);

        PlanGenerationUseCase uc = createUseCase();
        assertEquals("Empty profile OS should fall through to default",
                "macos", uc.getTargetOs());
    }

    @Test
    public void testGetTargetOsFromProfileNull() {
        CredentialProfile profile = new CredentialProfile();
        profile.setTargetOs(null); // null — should not crash
        environment.withSshProfile(profile);

        PlanGenerationUseCase uc = createUseCase();
        // With null profile targetOs, should fall through to either detected OS
        // or default ("macos"). Just verify it returns a non-null, non-empty value.
        String os = uc.getTargetOs();
        assertNotNull("getTargetOs should never return null", os);
        assertFalse("getTargetOs should never return empty", os.isEmpty());
    }

    // ── getTargetOs: Priority 4 — Default fallback ──────────────────────

    @Test
    public void testGetTargetOsFallbackToMacos() {
        // No prefs, no profile, no detected OS
        PlanGenerationUseCase uc = createUseCase();
        assertEquals("macos", uc.getTargetOs());
    }

    @Test
    public void testGetTargetOsNoProfile() {
        environment.withSshProfile(null);
        PlanGenerationUseCase uc = createUseCase();
        assertEquals("macos", uc.getTargetOs());
    }

    // ── estimateTaskComplexity: already tested in AgentPlanTest ─────────
    // These tests verify a few additional edge cases

    @Test
    public void testEstimateComplexityNonTerminalStep() {
        // HID and macro steps (no command) should still score +1
        AgentPlan plan = new AgentPlan("test", Arrays.asList(
                AgentPlan.Step.hid(0, "Press key", "<CMD>s</CMD>"),
                AgentPlan.Step.macro(1, "Run macro", "m1")));
        int score = PlanGenerationUseCase.estimateTaskComplexity(plan);
        assertEquals("2 non-terminal steps → score 2", 2, score);
    }

    @Test
    public void testEstimateComplexityCombinedFeatures() {
        // pipe + redirect + conditional = 1 + 2 + 1 + 2 = 6 per step
        AgentPlan plan = new AgentPlan("test", Collections.singletonList(
                AgentPlan.Step.terminal(0, "Complex",
                        "cat file | grep pattern > output && echo done")));
        int score = PlanGenerationUseCase.estimateTaskComplexity(plan);
        // 1 (baseline) + 2 (pipe) + 1 (redirect) + 2 (conditional) + 1 (grep) = 7
        assertEquals(7, score);
    }

    @Test
    public void testEstimateComplexityCeiling() {
        // Many complex steps should cap at 15
        java.util.List<AgentPlan.Step> steps = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            steps.add(AgentPlan.Step.terminal(i, "Step " + i,
                    "cmd | grep a && find . -name x > out"));
        }
        AgentPlan plan = new AgentPlan("huge", steps);
        int score = PlanGenerationUseCase.estimateTaskComplexity(plan);
        assertEquals("Complexity should be capped at 15", 15, score);
    }

    // ── getCustomPromptForMode (tested indirectly via generatePlan) ─────

    @Test
    public void testGetCustomPromptForModeTerminal() throws Exception {
        // Use reflection to test private method
        java.lang.reflect.Method method = PlanGenerationUseCase.class.getDeclaredMethod(
                "getCustomPromptForMode", String.class, String.class, String.class);
        method.setAccessible(true);

        PlanGenerationUseCase uc = createUseCase();
        String result = (String) method.invoke(uc, "terminal", "custom terminal", "custom hid");
        assertEquals("custom terminal", result);
    }

    @Test
    public void testGetCustomPromptForModeHid() throws Exception {
        java.lang.reflect.Method method = PlanGenerationUseCase.class.getDeclaredMethod(
                "getCustomPromptForMode", String.class, String.class, String.class);
        method.setAccessible(true);

        PlanGenerationUseCase uc = createUseCase();
        String result = (String) method.invoke(uc, "hid", "custom terminal", "custom hid");
        assertEquals("custom hid", result);
    }

    @Test
    public void testGetCustomPromptForModeUnknown() throws Exception {
        java.lang.reflect.Method method = PlanGenerationUseCase.class.getDeclaredMethod(
                "getCustomPromptForMode", String.class, String.class, String.class);
        method.setAccessible(true);

        PlanGenerationUseCase uc = createUseCase();
        String result = (String) method.invoke(uc, "macro", "custom terminal", "custom hid");
        assertEquals("", result);
    }

    // ── Helpers ─────────────────────────────────────────────────────────

    private PlanGenerationUseCase createUseCase() {
        return new PlanGenerationUseCase(
                context, environment, promptBuilder, planParser,
                session, traceManager, listener, cancelFlag, mainHandler,
                /* maxSteps */ 10, callback);
    }

    /**
     * Test callback that returns a simple ConversationManager.
     */
    private static class TestCallback implements PlanGenerationUseCase.Callback {
        volatile AgentPlan planReady;
        volatile String errorMessage;
        volatile int truncatedMax;
        volatile OsDetector.DetectedOS detectedOs;

        @Override
        public void onPlanReady(AgentPlan plan) {
            this.planReady = plan;
        }

        @Override
        public void onError(String message) {
            this.errorMessage = message;
        }

        @Override
        public void onPlanTruncated(int maxSteps) {
            this.truncatedMax = maxSteps;
        }

        @Override
        public void onOsDetected(OsDetector.DetectedOS os) {
            this.detectedOs = os;
        }

        @Override
        public ConversationManager onGetConversation(String systemPrompt) {
            return new ConversationManager(systemPrompt);
        }
    }
}
