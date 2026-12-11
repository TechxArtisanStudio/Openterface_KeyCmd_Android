package com.openterface.keymod.agent.llm;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit tests for ConversationManager.
 */
@RunWith(RobolectricTestRunner.class)
public class ConversationManagerTest {

    @Test
    public void testBuildRequestWithSystemPrompt() {
        ConversationManager cm = new ConversationManager("You are helpful.");
        cm.addUserMessage("Hello");
        cm.addAssistantMessage("Hi there!");
        cm.addUserMessage("How are you?");

        LlmRequest req = cm.buildRequest("gpt-4o");
        assertEquals("gpt-4o", req.model);
        assertEquals(4, req.messages.size()); // system + 3 messages
        assertEquals("system", req.messages.get(0).role);
        assertEquals("You are helpful.", req.messages.get(0).content);
        assertEquals("user", req.messages.get(1).role);
        assertEquals("assistant", req.messages.get(2).role);
        assertEquals("user", req.messages.get(3).role);
    }

    @Test
    public void testBuildRequestWithoutSystemPrompt() {
        ConversationManager cm = new ConversationManager("");
        cm.addUserMessage("Hello");

        LlmRequest req = cm.buildRequest("gpt-4o");
        assertEquals(1, req.messages.size());
        assertEquals("user", req.messages.get(0).role);
    }

    @Test
    public void testBuildRequestWithSystemOverride() {
        ConversationManager cm = new ConversationManager("Default system");
        cm.addUserMessage("Hello");

        LlmRequest req = cm.buildRequest("gpt-4o", "Override system");
        assertEquals("Override system", req.messages.get(0).content);
        assertEquals(2, req.messages.size());
    }

    @Test
    public void testToolMessages() {
        ConversationManager cm = new ConversationManager("You have tools.");

        cm.addUserMessage("What's the weather?");
        cm.addAssistantMessage("");  // will have tool calls in real usage
        cm.addToolResult("call_1", "{\"temp\": 25}");
        cm.addAssistantMessage("It's 25°C in Beijing.");

        LlmRequest req = cm.buildRequest("gpt-4o");
        assertEquals(5, req.messages.size()); // system + 4
        assertEquals("tool", req.messages.get(3).role);
        assertEquals("call_1", req.messages.get(3).toolCallId);
    }

    @Test
    public void testClear() {
        ConversationManager cm = new ConversationManager("System");
        cm.addUserMessage("Hello");
        assertEquals(1, cm.size());

        cm.clear();
        assertEquals(0, cm.size());

        LlmRequest req = cm.buildRequest("gpt-4o");
        assertEquals(1, req.messages.size()); // only system prompt
    }

    @Test
    public void testTrimIfNeeded() {
        ConversationManager cm = new ConversationManager("System");
        cm.setMaxContextTokens(20);

        // Add messages that exceed the limit
        cm.addUserMessage("Hello");          // ~1 token
        cm.addAssistantMessage("Hi!");       // ~1 token
        cm.addUserMessage("Tell me a long story about the history of computing..."); // ~10 tokens
        cm.addAssistantMessage("Once upon a time in the world of computers...");     // ~8 tokens

        assertTrue(cm.estimateTokenCount() > 20);
        cm.trimIfNeeded();
        // Should have trimmed oldest messages, keeping at least 2
        assertTrue(cm.size() >= 2);
        assertTrue(cm.estimateTokenCount() <= 20 || cm.size() == 2);
    }

    @Test
    public void testGetHistoryIsUnmodifiable() {
        ConversationManager cm = new ConversationManager("System");
        cm.addUserMessage("Hello");

        try {
            cm.getHistory().add(new LlmRequest.Message("user", "injected"));
            fail("History should be unmodifiable");
        } catch (UnsupportedOperationException e) {
            // expected
        }
    }

    // ── Boundary tests (Step 8 supplement) ──────────────────────────────

    @Test
    public void testAddAssistantToolCalls() {
        ConversationManager cm = new ConversationManager("You have tools.");
        cm.addUserMessage("What's the weather?");

        List<LlmRequest.ToolCall> toolCalls = Collections.singletonList(
                new LlmRequest.ToolCall("call_1", "function",
                        new LlmRequest.FunctionCall("get_weather",
                                "{\"city\":\"Beijing\"}")));
        cm.addAssistantToolCalls("", toolCalls);

        LlmRequest req = cm.buildRequest("gpt-4o");
        assertEquals(3, req.messages.size());
        LlmRequest.Message msg = req.messages.get(2);
        assertEquals("assistant", msg.role);
        assertNotNull("Tool calls should be preserved", msg.toolCalls);
        assertEquals(1, msg.toolCalls.size());
        assertEquals("call_1", msg.toolCalls.get(0).id);
        assertEquals("get_weather", msg.toolCalls.get(0).function.name);
    }

    @Test
    public void testEstimateTokenCountAccuracy() {
        ConversationManager cm = new ConversationManager("System prompt");
        cm.addUserMessage("Hello world");        // 11 chars / 4 = ~2 tokens
        cm.addAssistantMessage("Hi there!");      // 9 chars / 4 = ~2 tokens

        int tokens = cm.estimateTokenCount();
        // 20 chars / 4 = 5 tokens exactly
        assertEquals("Token estimate should be chars/4", 5, tokens);
    }

    @Test
    public void testEstimateTokenCountEmpty() {
        ConversationManager cm = new ConversationManager("System");
        assertEquals("Empty history should have 0 tokens", 0, cm.estimateTokenCount());
    }

    @Test
    public void testTrimIfNeededExactLimit() {
        ConversationManager cm = new ConversationManager("System");
        cm.setMaxContextTokens(100);

        cm.addUserMessage("Short msg");          // ~2 tokens
        cm.addAssistantMessage("Short reply");    // ~3 tokens

        assertTrue("Should be well under limit", cm.estimateTokenCount() < 100);
        int sizeBefore = cm.size();
        cm.trimIfNeeded();
        assertEquals("Exact limit should not trim", sizeBefore, cm.size());
    }

    @Test
    public void testTrimIfNeededSystemPromptPreserved() {
        ConversationManager cm = new ConversationManager("Important system prompt");
        cm.setMaxContextTokens(5);

        cm.addUserMessage("First message with lots of content that takes many tokens");
        cm.addAssistantMessage("Response that also has lots of content");
        cm.addUserMessage("Another long message");
        cm.addAssistantMessage("Latest response");

        cm.trimIfNeeded();

        LlmRequest req = cm.buildRequest("gpt-4o");
        assertEquals("System prompt should always be preserved",
                "Important system prompt", req.messages.get(0).content);
        assertEquals("system", req.messages.get(0).role);
        // At least 2 history messages preserved
        assertTrue("Should preserve at least 2 history messages", cm.size() >= 2);
    }

    @Test
    public void testSetMaxContextTokensDynamic() {
        ConversationManager cm = new ConversationManager("System");
        cm.addUserMessage("Message 1");
        cm.addAssistantMessage("Message 2");
        cm.addUserMessage("Message 3");
        cm.addAssistantMessage("Message 4");
        cm.addUserMessage("Message 5");
        cm.addAssistantMessage("Message 6");

        int sizeBefore = cm.size();
        assertTrue("Should have 6 messages", sizeBefore == 6);

        // Set a very small limit — should trim
        cm.setMaxContextTokens(3);
        cm.trimIfNeeded();
        assertTrue("After trim with small limit, size should be reduced",
                cm.size() < sizeBefore);
        // But at least 2 messages preserved
        assertTrue("Should preserve at least 2 messages", cm.size() >= 2);

        // Increase limit — should not add back removed messages
        int sizeAfterTrim = cm.size();
        cm.setMaxContextTokens(Integer.MAX_VALUE);
        cm.trimIfNeeded();
        assertEquals("Increasing limit should not restore messages",
                sizeAfterTrim, cm.size());
    }

    @Test
    public void testClearResetsTokenCount() {
        ConversationManager cm = new ConversationManager("System");
        cm.addUserMessage("Some content here");
        cm.addAssistantMessage("More content here");

        assertTrue("Should have tokens", cm.estimateTokenCount() > 0);

        cm.clear();
        assertEquals("After clear, token count should be 0", 0, cm.estimateTokenCount());
        assertEquals("After clear, size should be 0", 0, cm.size());
    }

    @Test
    public void testTrimIfNeededPreservesLastTwoMessages() {
        ConversationManager cm = new ConversationManager("System");
        cm.setMaxContextTokens(2);

        // Add many messages — token count far exceeds limit
        for (int i = 0; i < 10; i++) {
            cm.addUserMessage("User message number " + i + " with some extra text");
            cm.addAssistantMessage("Assistant response " + i + " with extra text");
        }

        cm.trimIfNeeded();
        assertEquals("trimIfNeeded should never go below 2 messages",
                2, cm.size());
        // The last 2 messages should be preserved
        List<LlmRequest.Message> history = cm.getHistory();
        assertEquals("assistant", history.get(history.size() - 1).role);
        assertEquals("user", history.get(history.size() - 2).role);
    }

    // ── Null/empty boundary guard tests ───────────────────────────────────

    @Test
    public void testNullSystemPromptGuard() {
        // Constructor with null system prompt should not cause NPE
        ConversationManager cm = new ConversationManager(null);
        cm.addUserMessage("Hello");
        cm.addAssistantMessage("Hi!");

        LlmRequest req = cm.buildRequest("gpt-4o");
        // No system message should be added when systemPrompt is null
        assertEquals(2, req.messages.size());
        assertEquals("user", req.messages.get(0).role);
        assertEquals("assistant", req.messages.get(1).role);
    }

    @Test
    public void testAddToolCallsNullContent() {
        // addAssistantToolCalls with null content should not crash
        ConversationManager cm = new ConversationManager("System");
        cm.addUserMessage("Do something");

        List<LlmRequest.ToolCall> toolCalls = Collections.singletonList(
                new LlmRequest.ToolCall("call_1", "function",
                        new LlmRequest.FunctionCall("do_thing", "{}")));
        cm.addAssistantToolCalls(null, toolCalls);

        LlmRequest req = cm.buildRequest("gpt-4o");
        assertEquals(3, req.messages.size());
        LlmRequest.Message msg = req.messages.get(2);
        assertEquals("assistant", msg.role);
        assertNull("Content should be null", msg.content);
        assertNotNull("Tool calls should be preserved", msg.toolCalls);
        assertEquals(1, msg.toolCalls.size());
    }

    @Test
    public void testBuildRequestNullOverride() {
        // buildRequest(model, null) should not add a system message
        ConversationManager cm = new ConversationManager("Default system");
        cm.addUserMessage("Hello");

        LlmRequest req = cm.buildRequest("gpt-4o", null);
        assertEquals("gpt-4o", req.model);
        // null override means no system message is prepended
        assertEquals(1, req.messages.size());
        assertEquals("user", req.messages.get(0).role);
        assertEquals("Hello", req.messages.get(0).content);
    }

    @Test
    public void testEstimateTokenCountNullContent() {
        // Messages with null content should not cause NPE in estimateTokenCount
        ConversationManager cm = new ConversationManager("System");
        cm.addUserMessage("Hello");
        // Add a tool-call message with null content
        List<LlmRequest.ToolCall> toolCalls = Collections.singletonList(
                new LlmRequest.ToolCall("call_1", "function",
                        new LlmRequest.FunctionCall("fn", "{}")));
        cm.addAssistantToolCalls(null, toolCalls);
        cm.addToolResult("call_1", null); // null content for tool result

        // Should not throw NPE; null content contributes 0 chars
        int tokens = cm.estimateTokenCount();
        // Only "Hello" (5 chars / 4 = 1 token) should count
        assertEquals(1, tokens);
    }

    @Test
    public void testTrimDefaultStateFastPath() {
        // Default maxContextTokens is Integer.MAX_VALUE; trimIfNeeded should
        // take the fast-path return and not trim anything
        ConversationManager cm = new ConversationManager("System");
        cm.addUserMessage("Message 1");
        cm.addAssistantMessage("Message 2");
        cm.addUserMessage("Message 3");

        int sizeBefore = cm.size();
        cm.trimIfNeeded(); // fast path: maxContextTokens == MAX_VALUE → immediate return
        assertEquals("Fast path should not trim any messages", sizeBefore, cm.size());
        assertEquals(3, cm.size());
    }

    @Test
    public void testTrimMinimalHistoryCannotTrim() {
        // With only 1-2 messages exceeding the budget, the guard
        // (history.size() > 2) should prevent trimming and no crash occurs
        ConversationManager cm = new ConversationManager("System");
        cm.setMaxContextTokens(1);

        // Add 2 messages whose content far exceeds the budget
        cm.addUserMessage("This is a very long user message that definitely exceeds the one token budget");
        cm.addAssistantMessage("This is a very long assistant response that also exceeds the budget");

        assertEquals(2, cm.size());
        assertTrue("Token count should exceed budget", cm.estimateTokenCount() > 1);

        // trimIfNeeded should not crash; guard keeps size >= 2
        cm.trimIfNeeded();
        assertEquals("Cannot trim below 2 messages", 2, cm.size());
    }

    @Test
    public void testTrimMaxContextTokensZero() {
        // maxContextTokens=0 means every non-empty history exceeds the budget;
        // trim should remove down to the minimum 2 messages
        ConversationManager cm = new ConversationManager("System");
        cm.setMaxContextTokens(0);

        cm.addUserMessage("First");
        cm.addAssistantMessage("Second");
        cm.addUserMessage("Third");
        cm.addAssistantMessage("Fourth");
        cm.addUserMessage("Fifth");

        assertTrue(cm.estimateTokenCount() > 0);
        cm.trimIfNeeded();
        // Should trim down to exactly 2 (the minimum preserved)
        assertEquals("maxContextTokens=0 should trim to minimum 2 messages",
                2, cm.size());
        // The last 2 messages should remain (trimmed from front)
        List<LlmRequest.Message> history = cm.getHistory();
        assertEquals("Fourth", history.get(0).content);
        assertEquals("Fifth", history.get(1).content);
    }

    // ── Request isolation tests ──────────────────────────────────────────────

    @Test
    public void testBuildRequestIsolation() {
        // Modifying the returned LlmRequest's message list should not affect
        // the ConversationManager's internal history.
        ConversationManager cm = new ConversationManager("System");
        cm.addUserMessage("Hello");
        cm.addAssistantMessage("Hi");

        LlmRequest req = cm.buildRequest("gpt-4o");
        int originalSize = req.messages.size();

        // Add a new message to the request's list
        req.messages.add(new LlmRequest.Message("user", "injected"));

        // The internal history should be unchanged because
        // request.messages.addAll(history) copies references into a new list
        assertEquals("Internal history should not be affected by request modification",
                2, cm.size());
        // Build a new request and verify no leakage
        LlmRequest req2 = cm.buildRequest("gpt-4o");
        assertEquals("New request should not contain injected message",
                originalSize, req2.messages.size());
    }
}
