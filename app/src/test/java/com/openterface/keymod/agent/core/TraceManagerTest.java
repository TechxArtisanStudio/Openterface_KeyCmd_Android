package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import android.content.Context;

/**
 * Unit tests for {@link TraceManager}.
 *
 * <p>Tests the new explicit traceId passing API where each trace is independent.</p>
 */
@RunWith(RobolectricTestRunner.class)
public class TraceManagerTest {

    private TraceManager traceManager;

    @Before
    public void setUp() {
        Context ctx = RuntimeEnvironment.getApplication();
        traceManager = new TraceManager(ctx);
    }

    // ── Session Management ─────────────────────────────────────────────

    @Test
    public void testSessionIdNullBeforeStart() {
        assertNull(traceManager.getSessionId());
    }

    @Test
    public void testStartSessionReturnsUuid() {
        String sessionId = traceManager.startSession();
        assertNotNull(sessionId);
        // UUID format: 8-4-4-4-12 hex chars
        assertTrue("Session ID should be UUID format",
                sessionId.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
    }

    @Test
    public void testStartSessionSetsSessionId() {
        String sessionId = traceManager.startSession();
        assertEquals(sessionId, traceManager.getSessionId());
    }

    @Test
    public void testStartSessionGeneratesUniqueIds() {
        String id1 = traceManager.startSession();
        String id2 = traceManager.startSession();
        assertNotEquals("Each session should have unique ID", id1, id2);
    }

    @Test
    public void testEndSessionClearsSessionId() {
        traceManager.startSession();
        assertNotNull(traceManager.getSessionId());
        traceManager.endSession(true, null);
        assertNull(traceManager.getSessionId());
    }

    @Test
    public void testEndSessionWithReason() {
        traceManager.startSession();
        traceManager.endSession(false, "test_error");
        assertNull(traceManager.getSessionId());
    }

    @Test
    public void testEndSessionWithoutStartIsNoOp() {
        // Should not throw
        traceManager.endSession(true, null);
        traceManager.endSession(false, "error");
        assertNull(traceManager.getSessionId());
    }

    // ── Trace Management ───────────────────────────────────────────────

    @Test
    public void testNewTraceReturnsUuid() {
        traceManager.startSession();
        String traceId = traceManager.newTrace("test_op");
        assertNotNull(traceId);
        assertTrue("Trace ID should be UUID format",
                traceId.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
    }

    @Test
    public void testNewTraceGeneratesUniqueIds() {
        traceManager.startSession();
        String trace1 = traceManager.newTrace("op1");
        String trace2 = traceManager.newTrace("op2");
        assertNotEquals("Each trace should have unique ID", trace1, trace2);
    }

    @Test
    public void testEndTraceWithValidId() {
        traceManager.startSession();
        String traceId = traceManager.newTrace("test_op");
        // Should not throw
        traceManager.endTrace(traceId, true);
    }

    @Test
    public void testEndTraceWithUnknownIdIsNoOp() {
        traceManager.startSession();
        // Should not throw with unknown traceId
        traceManager.endTrace("unknown-trace-id", true);
        traceManager.endTrace("another-unknown", false);
    }

    @Test
    public void testEndTraceWithoutSessionIsNoOp() {
        // No session started
        String traceId = traceManager.newTrace("test_op");
        // Should not throw - just logs warning
        traceManager.endTrace(traceId, true);
    }

    @Test
    public void testTraceCounterIncrements() {
        traceManager.startSession();
        assertEquals(0, traceManager.getTraceCount());
        String trace1 = traceManager.newTrace("op1");
        assertEquals(1, traceManager.getTraceCount());
        traceManager.endTrace(trace1, true);
        String trace2 = traceManager.newTrace("op2");
        assertEquals(2, traceManager.getTraceCount());
    }

    @Test
    public void testTraceCounterResetsOnNewSession() {
        traceManager.startSession();
        String trace1 = traceManager.newTrace("op1");
        String trace2 = traceManager.newTrace("op2");
        assertEquals(2, traceManager.getTraceCount());

        traceManager.startSession(); // new session
        assertEquals(0, traceManager.getTraceCount());
    }

    @Test
    public void testMultipleTracesInSession() {
        traceManager.startSession();
        String trace1 = traceManager.newTrace("op1");
        traceManager.endTrace(trace1, true);
        String trace2 = traceManager.newTrace("op2");
        traceManager.endTrace(trace2, false);

        assertNotEquals(trace1, trace2);
        assertEquals(2, traceManager.getTraceCount());
    }

    @Test
    public void testConcurrentTraces() {
        traceManager.startSession();
        // Start multiple traces without ending them
        String trace1 = traceManager.newTrace("op1");
        String trace2 = traceManager.newTrace("op2");
        String trace3 = traceManager.newTrace("op3");

        // All should have unique IDs
        assertNotEquals(trace1, trace2);
        assertNotEquals(trace2, trace3);
        assertNotEquals(trace1, trace3);

        // End them in different order
        traceManager.endTrace(trace2, true);
        traceManager.endTrace(trace3, false);
        traceManager.endTrace(trace1, true);

        assertEquals(3, traceManager.getTraceCount());
    }

    // ── Log Formatting ─────────────────────────────────────────────────

    @Test
    public void testFormatLogMessageNoSession() {
        String result = traceManager.formatLogMessage("test message");
        assertEquals("test message", result);
    }

    @Test
    public void testFormatLogMessageWithSessionOnly() {
        traceManager.startSession();
        String result = traceManager.formatLogMessage("test message");
        assertTrue("Should contain session prefix", result.startsWith("[session:"));
        assertTrue("Should contain the message", result.endsWith("test message"));
    }

    @Test
    public void testFormatLogMessageWithSessionAndTrace() {
        traceManager.startSession();
        String traceId = traceManager.newTrace("test_op");
        String result = traceManager.formatLogMessage(traceId, "test message");
        assertTrue("Should contain session prefix", result.contains("[session:"));
        assertTrue("Should contain trace prefix", result.contains("[trace:"));
        assertTrue("Should contain the message", result.endsWith("test message"));
    }

    @Test
    public void testFormatLogMessageSessionTracePrefixOrder() {
        traceManager.startSession();
        String traceId = traceManager.newTrace("test_op");
        String result = traceManager.formatLogMessage(traceId, "msg");
        // Format: [session:xxxxxxxx][trace:xxxxxxxx] msg
        int sessionIdx = result.indexOf("[session:");
        int traceIdx = result.indexOf("[trace:");
        assertTrue("Session prefix should come before trace prefix",
                sessionIdx < traceIdx);
    }

    @Test
    public void testFormatLogMessageTruncatesIdsTo8Chars() {
        String sessionId = traceManager.startSession();
        String result = traceManager.formatLogMessage("msg");
        // Session ID in log should be truncated to 8 chars
        String expectedPrefix = "[session:" + sessionId.substring(0, 8) + "]";
        assertTrue("Should contain truncated session ID",
                result.contains(expectedPrefix));
    }

    @Test
    public void testFormatLogMessageWithNullTraceId() {
        traceManager.startSession();
        String result = traceManager.formatLogMessage(null, "msg");
        // Should only have session prefix, no trace prefix
        assertTrue("Should contain session prefix", result.contains("[session:"));
        assertFalse("Should not contain trace prefix", result.contains("[trace:"));
    }

    // ── End-to-End Session Lifecycle ───────────────────────────────────

    @Test
    public void testFullSessionLifecycle() {
        // Start session
        String sessionId = traceManager.startSession();
        assertNotNull(sessionId);
        assertEquals(sessionId, traceManager.getSessionId());
        assertEquals(0, traceManager.getTraceCount());

        // Generate plan trace
        String planTrace = traceManager.newTrace("generate_plan");
        assertNotNull(planTrace);
        assertEquals(1, traceManager.getTraceCount());
        traceManager.endTrace(planTrace, true, "steps", "3");

        // Execute step traces
        String step1Trace = traceManager.newTrace("execute_step_0");
        assertNotNull(step1Trace);
        assertEquals(2, traceManager.getTraceCount());
        traceManager.endTrace(step1Trace, true);

        String step2Trace = traceManager.newTrace("execute_step_1");
        assertEquals(3, traceManager.getTraceCount());
        traceManager.endTrace(step2Trace, false, "error", "command failed");

        // End session
        traceManager.endSession(false, "step_failure");
        assertNull(traceManager.getSessionId());
    }

    @Test
    public void testEndTraceWithMetadata() {
        traceManager.startSession();
        String traceId = traceManager.newTrace("llm_call");
        // Should not throw with metadata
        traceManager.endTrace(traceId, true, "model", "gpt-4", "tokens", "1500");
    }

    @Test
    public void testEndTraceWithNullMetadata() {
        traceManager.startSession();
        String traceId = traceManager.newTrace("llm_call");
        // Should not throw with null metadata
        traceManager.endTrace(traceId, true, (String[]) null);
    }

    @Test
    public void testEndSessionClearsOrphanedTraces() {
        traceManager.startSession();
        String trace1 = traceManager.newTrace("op1");
        String trace2 = traceManager.newTrace("op2");
        // Don't end the traces

        // End session should clear orphaned traces
        traceManager.endSession(true, null);

        // Starting a new session should have fresh state
        traceManager.startSession();
        assertEquals(0, traceManager.getTraceCount());
    }
}
