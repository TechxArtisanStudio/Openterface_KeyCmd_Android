package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import android.content.Context;

import com.openterface.keymod.agent.ui.AgentMessage;
import com.openterface.keymod.agent.ui.AgentPlanStep;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit tests for {@link AgentSession}.
 */
@RunWith(RobolectricTestRunner.class)
public class AgentSessionTest {

    private AgentSession session;

    @Before
    public void setUp() {
        Context ctx = RuntimeEnvironment.getApplication();
        session = new AgentSession(ctx);
    }

    // ── Initial state ──────────────────────────────────────────────────

    @Test
    public void testInitialStateEmpty() {
        assertEquals(0, session.size());
        assertTrue(session.getMessages().isEmpty());
    }

    // ── Adding messages ────────────────────────────────────────────────

    @Test
    public void testAddUserMessage() {
        session.addUserMessage("Hello");
        assertEquals(1, session.size());
        assertEquals(AgentMessage.Type.USER, session.getMessages().get(0).type);
        assertEquals("Hello", session.getMessages().get(0).text.toString());
    }

    @Test
    public void testAddAssistantMessage() {
        session.addAssistantMessage("Hi there");
        assertEquals(1, session.size());
        assertEquals(AgentMessage.Type.ASSISTANT, session.getMessages().get(0).type);
        assertEquals("Hi there", session.getMessages().get(0).text.toString());
    }

    @Test
    public void testAddPlanMessage() {
        List<AgentPlanStep> steps = Arrays.asList(
                new AgentPlanStep(1, "Step 1", "ls", AgentPlanStep.Kind.TERMINAL));
        session.addPlanMessage(steps);
        assertEquals(1, session.size());
        assertEquals(AgentMessage.Type.PLAN, session.getMessages().get(0).type);
        assertEquals(1, session.getMessages().get(0).planSteps.size());
    }

    @Test
    public void testAddActBarMessage() {
        session.addActBarMessage();
        assertEquals(1, session.size());
        assertEquals(AgentMessage.Type.ACT_BAR, session.getMessages().get(0).type);
    }

    @Test
    public void testAddExecutionCliMessage() {
        session.addExecutionCliMessage(Arrays.asList("$ ls", "file1.txt", "file2.txt"));
        assertEquals(1, session.size());
        assertEquals(AgentMessage.Type.EXECUTION_CLI, session.getMessages().get(0).type);
        assertEquals(3, session.getMessages().get(0).terminalLines.size());
    }

    @Test
    public void testAddExecutionMacroMessage() {
        session.addExecutionMacroMessage(
                Arrays.asList("Step 1", "Step 2"), 50, 1, "Sending...");
        assertEquals(1, session.size());
        assertEquals(AgentMessage.Type.EXECUTION_MACRO, session.getMessages().get(0).type);
        assertEquals(50, session.getMessages().get(0).macroProgress);
        assertEquals(1, session.getMessages().get(0).macroCurrentStep);
    }

    @Test
    public void testAddRawMessage() {
        AgentMessage msg = AgentMessage.thinking("Processing...");
        session.addMessage(msg);
        assertEquals(1, session.size());
        assertEquals(AgentMessage.Type.THINKING, session.getMessages().get(0).type);
    }

    // ── Multiple messages ──────────────────────────────────────────────

    @Test
    public void testMultipleMessages() {
        session.addUserMessage("Q1");
        session.addAssistantMessage("A1");
        session.addUserMessage("Q2");
        assertEquals(3, session.size());
        assertEquals("Q1", session.getMessages().get(0).text.toString());
        assertEquals("A1", session.getMessages().get(1).text.toString());
        assertEquals("Q2", session.getMessages().get(2).text.toString());
    }

    // ── getMessages() is unmodifiable ──────────────────────────────────

    @Test(expected = UnsupportedOperationException.class)
    public void testGetMessagesIsUnmodifiable() {
        session.addUserMessage("Hello");
        session.getMessages().add(AgentMessage.assistant("hack"));
    }

    // ── clear() ────────────────────────────────────────────────────────

    @Test
    public void testClear() {
        session.addUserMessage("Hello");
        session.addAssistantMessage("Hi");
        assertEquals(2, session.size());

        session.clear();
        assertEquals(0, session.size());
        assertTrue(session.getMessages().isEmpty());
    }

    // ── save() + load() persistence ────────────────────────────────────

    @Test
    public void testSaveAndLoad() {
        session.addUserMessage("Hello");
        session.addAssistantMessage("Hi there");
        session.save();

        // Create a new session pointing to same prefs
        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        assertEquals(0, session2.size()); // fresh instance has no in-memory messages

        session2.load();
        assertEquals(2, session2.size());
        assertEquals("Hello", session2.getMessages().get(0).text.toString());
        assertEquals("Hi there", session2.getMessages().get(1).text.toString());
    }

    @Test
    public void testLoadWithNoSavedData() {
        // Should not throw — no data in prefs
        session.load();
        assertEquals(0, session.size());
    }

    @Test
    public void testLoadPreservesTypes() {
        session.addUserMessage("user text");
        session.addAssistantMessage("assistant text");
        session.save();

        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        session2.load();
        assertEquals(AgentMessage.Type.USER, session2.getMessages().get(0).type);
        assertEquals(AgentMessage.Type.ASSISTANT, session2.getMessages().get(1).type);
    }

    // ── Corrupt/edge case handling ───────────────────────────────────────

    /**
     * Test: load() with corrupt JSON should not crash and should leave
     * the session empty (or with existing in-memory messages preserved).
     */
    @Test
    public void testLoadCorruptJson() {
        // Write corrupt JSON directly to SharedPreferences
        android.content.SharedPreferences prefs =
                RuntimeEnvironment.getApplication()
                        .getSharedPreferences("agent_session", Context.MODE_PRIVATE);
        prefs.edit().putString("messages_json", "{corrupt json}}[").commit();

        // Should not throw
        session.load();

        // Session should remain empty (corrupt data is ignored)
        assertEquals(0, session.size());
    }

    /**
     * Test: load() with unknown message type should fallback to ASSISTANT.
     */
    @Test
    public void testLoadUnknownTypeFallback() {
        // Write a message with unknown type
        android.content.SharedPreferences prefs =
                RuntimeEnvironment.getApplication()
                        .getSharedPreferences("agent_session", Context.MODE_PRIVATE);
        String json = "[{\"type\":\"UNKNOWN_FUTURE_TYPE\",\"text\":\"hello\"}]";
        prefs.edit().putString("messages_json", json).commit();

        session.load();
        assertEquals(1, session.size());
        assertEquals(AgentMessage.Type.ASSISTANT, session.getMessages().get(0).type);
    }

    // ── EXECUTION_CLI roundtrip ──────────────────────────────────────────

    /**
     * Test: save/load preserves EXECUTION_CLI in 3 states:
     * in-progress, complete with success, and retried.
     */
    @Test
    public void testSaveLoadExecutionCli() {
        // In-progress CLI
        session.addExecutionCliMessage(Arrays.asList("$ ls", "file.txt"));

        // Complete CLI with success=true
        session.addMessage(AgentMessage.executionCliComplete(
                Arrays.asList("$ pwd", "/home"), true));

        // Complete CLI with success=false
        session.addMessage(AgentMessage.executionCliComplete(
                Arrays.asList("$ fail", "error"), false));

        // Retried CLI
        session.addMessage(AgentMessage.executionCliRetried(
                Arrays.asList("$ retry", "retried")));

        session.save();

        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        session2.load();
        assertEquals(4, session2.size());

        // In-progress
        AgentMessage msg0 = session2.getMessages().get(0);
        assertEquals(AgentMessage.Type.EXECUTION_CLI, msg0.type);
        assertFalse(msg0.isComplete);
        assertEquals(2, msg0.terminalLines.size());

        // Complete success
        AgentMessage msg1 = session2.getMessages().get(1);
        assertEquals(AgentMessage.Type.EXECUTION_CLI, msg1.type);
        assertTrue(msg1.isComplete);
        assertTrue(msg1.cliSuccess);

        // Complete failure
        AgentMessage msg2 = session2.getMessages().get(2);
        assertEquals(AgentMessage.Type.EXECUTION_CLI, msg2.type);
        assertTrue(msg2.isComplete);
        assertFalse(msg2.cliSuccess);

        // Retried
        AgentMessage msg3 = session2.getMessages().get(3);
        assertEquals(AgentMessage.Type.EXECUTION_CLI, msg3.type);
        assertTrue(msg3.cliRetried);
    }

    // ── EXECUTION_MACRO roundtrip ────────────────────────────────────────

    /**
     * Test: save/load preserves EXECUTION_MACRO with all fields.
     */
    @Test
    public void testSaveLoadExecutionMacro() {
        session.addExecutionMacroMessage(
                Arrays.asList("Step 1", "Step 2", "Step 3"), 66, 2, "Waiting...");
        session.save();

        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        session2.load();
        assertEquals(1, session2.size());

        AgentMessage msg = session2.getMessages().get(0);
        assertEquals(AgentMessage.Type.EXECUTION_MACRO, msg.type);
        assertEquals(3, msg.macroSteps.size());
        assertEquals("Step 1", msg.macroSteps.get(0));
        assertEquals(66, msg.macroProgress);
        assertEquals(2, msg.macroCurrentStep);
        assertEquals("Waiting...", msg.macroStatusChip);
    }

    // ── PLAN with isHidMode roundtrip ────────────────────────────────────

    /**
     * Test: save/load preserves PLAN messages including isHidMode flag.
     */
    @Test
    public void testSaveLoadPlanWithHidMode() {
        List<AgentPlanStep> steps = Arrays.asList(
                new AgentPlanStep(1, "List files", "ls -la", AgentPlanStep.Kind.TERMINAL),
                new AgentPlanStep(2, "Show pwd", "pwd", AgentPlanStep.Kind.TERMINAL));

        session.addMessage(AgentMessage.plan(steps, true));
        session.save();

        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        session2.load();
        assertEquals(1, session2.size());

        AgentMessage msg = session2.getMessages().get(0);
        assertEquals(AgentMessage.Type.PLAN, msg.type);
        assertTrue("isHidMode should be preserved", msg.isHidMode);
        assertEquals(2, msg.planSteps.size());
    }

    // ── ASSISTANT error state roundtrip ──────────────────────────────────

    /**
     * Test: save/load preserves ASSISTANT error state with canRetry flag.
     */
    @Test
    public void testSaveLoadAssistantError() {
        session.addMessage(AgentMessage.assistantError("Something failed", true));
        session.save();

        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        session2.load();
        assertEquals(1, session2.size());

        AgentMessage msg = session2.getMessages().get(0);
        assertEquals(AgentMessage.Type.ASSISTANT, msg.type);
        assertTrue("isError should be preserved", msg.isError);
        assertTrue("canRetry should be preserved", msg.canRetry);
    }

    // ── Transient type fallback ──────────────────────────────────────────

    /**
     * Test: ACT_BAR and THINKING messages are transient — after save/load
     * they should be restored as ASSISTANT messages.
     */
    @Test
    public void testSaveLoadTransientTypes() {
        session.addActBarMessage();
        session.addMessage(AgentMessage.thinking("Processing..."));
        session.save();

        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        session2.load();
        assertEquals(2, session2.size());

        // ACT_BAR → ASSISTANT
        assertEquals(AgentMessage.Type.ASSISTANT, session2.getMessages().get(0).type);
        // THINKING → ASSISTANT
        assertEquals(AgentMessage.Type.ASSISTANT, session2.getMessages().get(1).type);
    }

    // ── Empty save/load ──────────────────────────────────────────────────

    /**
     * Test: save() with empty messages and load() should preserve empty state.
     */
    @Test
    public void testSaveLoadEmpty() {
        session.save();

        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        session2.load();
        assertEquals(0, session2.size());
        assertTrue(session2.getMessages().isEmpty());
    }

    /**
     * Test: clear() + save() followed by load() in new session should be empty.
     */
    @Test
    public void testClearThenSaveAndLoad() {
        session.addUserMessage("Hello");
        session.addAssistantMessage("Hi");
        session.save();

        // Clear and re-save
        session.clear();

        AgentSession session2 = new AgentSession(RuntimeEnvironment.getApplication());
        session2.load();
        assertEquals(0, session2.size());
    }
}
