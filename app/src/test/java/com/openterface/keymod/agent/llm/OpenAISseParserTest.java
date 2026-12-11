package com.openterface.keymod.agent.llm;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.List;

import static org.junit.Assert.*;

/**
 * Unit tests for {@link OpenAISseParser} — covers the OpenAI-compatible SSE format:
 * {@code data:} prefix, {@code [DONE]} termination, {@code choices[0].delta.content},
 * incremental tool-call assembly, raw NDJSON fallback, and edge cases.
 *
 * <p>OpenAISseParser inherits all logic from {@link SseParser}; these tests verify
 * behaviour through the concrete subclass type that production code actually uses.
 */
@RunWith(RobolectricTestRunner.class)
public class OpenAISseParserTest {

    private OpenAISseParser parser;

    @Before
    public void setUp() {
        parser = new OpenAISseParser();
    }

    // ── Basic text deltas ────────────────────────────────────────────────

    @Test
    public void testParseNormalDelta() {
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}");
        assertNotNull(resp);
        assertEquals("Hello", resp.content);
        assertNull(resp.finishReason);
        assertFalse(resp.isTerminal());
    }

    @Test
    public void testMultipleDeltasConcatenate() {
        LlmResponse r1 = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}");
        LlmResponse r2 = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"content\":\" world\"}}]}");
        LlmResponse r3 = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"content\":\"!\"}}]}");

        assertNotNull(r1);
        assertNotNull(r2);
        assertNotNull(r3);

        // Consumer concatenates deltas, just like LlmHttpClient.chatStream does
        String fullText = r1.content + r2.content + r3.content;
        assertEquals("Hello world!", fullText);
    }

    @Test
    public void testEmptyContentDelta() {
        // Role-only delta with no content field → content defaults to ""
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}");
        assertNotNull(resp);
        assertEquals("", resp.content);
        assertNull(resp.finishReason);
    }

    // ── Terminal chunks ──────────────────────────────────────────────────

    @Test
    public void testTerminalChunkWithStopReason() {
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"content\":\"done\"},\"finish_reason\":\"stop\"}]}");
        assertNotNull(resp);
        assertEquals("done", resp.content);
        assertEquals("stop", resp.finishReason);
        assertTrue(resp.isTerminal());
    }

    @Test
    public void testTerminalChunkWithLengthFinish() {
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"length\"}]}");
        assertNotNull(resp);
        assertEquals("length", resp.finishReason);
        assertTrue(resp.isTerminal());
    }

    @Test
    public void testTerminalChunkWithContentFilter() {
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"content_filter\"}]}");
        assertNotNull(resp);
        assertEquals("content_filter", resp.finishReason);
        assertTrue(resp.isTerminal());
    }

    @Test
    public void testTerminalNoDelta() {
        // Terminal event with no delta object at all
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[{\"finish_reason\":\"stop\"}]}");
        assertNotNull(resp);
        assertEquals("", resp.content);
        assertEquals("stop", resp.finishReason);
        assertTrue(resp.isTerminal());
    }

    @Test
    public void testTerminalToolCallsFinishReason() {
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}");
        assertNotNull(resp);
        assertEquals("tool_calls", resp.finishReason);
        assertTrue(resp.isTerminal());
    }

    // ── [DONE] stream termination ────────────────────────────────────────

    @Test(expected = SseParser.StreamDoneException.class)
    public void testDoneMarkerWithDataPrefix() {
        parser.parseLine("data: [DONE]");
    }

    @Test(expected = SseParser.StreamDoneException.class)
    public void testDoneMarkerWithoutPrefix() {
        // Some providers send bare [DONE] without "data: " prefix
        parser.parseLine("[DONE]");
    }

    @Test(expected = SseParser.StreamDoneException.class)
    public void testDoneMarkerWithWhitespace() {
        parser.parseLine("data:  [DONE]  ");
    }

    // ── Tool call streaming assembly ─────────────────────────────────────

    @Test
    public void testStreamToolCallAssembly() {
        // Chunk 1: id + function name
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_abc\",\"type\":\"function\",\"function\":{\"name\":\"get_weather\"}}]}}]}");
        // Chunk 2: first arguments fragment
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{\\\"city\\\":\"}}]}}]}");
        // Chunk 3: second arguments fragment
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"Beijing\\\"}\"}}]}}]}");
        // Terminal
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}");

        List<LlmRequest.ToolCall> toolCalls = parser.collectToolCalls();
        assertEquals(1, toolCalls.size());

        LlmRequest.ToolCall tc = toolCalls.get(0);
        assertEquals("call_abc", tc.id);
        assertEquals("function", tc.type);
        assertEquals("get_weather", tc.function.name);
        assertEquals("{\"city\":\"Beijing\"}", tc.function.arguments);
    }

    @Test
    public void testStreamToolCallWithTextContent() {
        // Some models emit text alongside tool_calls in the same stream
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"content\":\"Let me check\"}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"search\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{}\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}");

        List<LlmRequest.ToolCall> toolCalls = parser.collectToolCalls();
        assertEquals(1, toolCalls.size());
        assertEquals("search", toolCalls.get(0).function.name);
        assertEquals("{}", toolCalls.get(0).function.arguments);
    }

    @Test
    public void testMultipleToolCallsInOneStream() {
        // Two parallel tool calls at different indices
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"search\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":1,\"id\":\"call_2\",\"type\":\"function\",\"function\":{\"name\":\"calc\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{\\\"q\\\":\\\"weather\\\"}\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":1,\"function\":{\"arguments\":\"{\\\"expr\\\":\\\"2+2\\\"}\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}");

        List<LlmRequest.ToolCall> toolCalls = parser.collectToolCalls();
        assertEquals(2, toolCalls.size());

        assertEquals("call_1", toolCalls.get(0).id);
        assertEquals("search", toolCalls.get(0).function.name);
        assertEquals("{\"q\":\"weather\"}", toolCalls.get(0).function.arguments);

        assertEquals("call_2", toolCalls.get(1).id);
        assertEquals("calc", toolCalls.get(1).function.name);
        assertEquals("{\"expr\":\"2+2\"}", toolCalls.get(1).function.arguments);
    }

    @Test
    public void testToolCallArgumentsStreamedAcrossManyChunks() {
        // Simulate a long arguments string split across many small fragments
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_x\",\"type\":\"function\",\"function\":{\"name\":\"echo\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{\\\"msg\\\":\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"hello\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\" world\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"}\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}");

        List<LlmRequest.ToolCall> toolCalls = parser.collectToolCalls();
        assertEquals(1, toolCalls.size());
        assertEquals("{\"msg\":\"hello world\"}", toolCalls.get(0).function.arguments);
    }

    // ── Edge cases: blank, null, comment, non-data lines ─────────────────

    @Test
    public void testParseNullLine() {
        assertNull(parser.parseLine(null));
    }

    @Test
    public void testParseEmptyLine() {
        assertNull(parser.parseLine(""));
    }

    @Test
    public void testParseCommentLine() {
        assertNull(parser.parseLine(": keepalive"));
    }

    @Test
    public void testParseNonDataLineIgnored() {
        assertNull(parser.parseLine("event: message"));
        assertNull(parser.parseLine("id: 123"));
        assertNull(parser.parseLine("retry: 5000"));
    }

    @Test
    public void testParseMalformedJson() {
        assertNull("Malformed JSON should be skipped",
                parser.parseLine("data: {bad json!!!"));
    }

    @Test
    public void testParseEmptyPayload() {
        assertNull(parser.parseLine("data: "));
    }

    // ── Raw NDJSON fallback (no "data: " prefix) ────────────────────────

    @Test
    public void testRawNdjsonDelta() {
        // Ollama and some proxies send bare JSON without "data: " prefix
        LlmResponse resp = parser.parseLine(
                "{\"choices\":[{\"delta\":{\"content\":\"raw\"}}]}");
        assertNotNull(resp);
        assertEquals("raw", resp.content);
    }

    @Test
    public void testRawNdjsonTerminal() {
        LlmResponse resp = parser.parseLine(
                "{\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}");
        assertNotNull(resp);
        assertTrue(resp.isTerminal());
        assertEquals("stop", resp.finishReason);
    }

    // ── Token tracking (always 0 for OpenAI base parser) ─────────────────

    @Test
    public void testTokenCountsInitiallyZero() {
        assertEquals(0, parser.getPromptTokens());
        assertEquals(0, parser.getCompletionTokens());
    }

    @Test
    public void testTokenCountsRemainZero() {
        // OpenAI's base SseParser does not extract usage from stream chunks
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}");
        assertEquals(0, parser.getPromptTokens());
        assertEquals(0, parser.getCompletionTokens());
    }

    // ── reset() ──────────────────────────────────────────────────────────

    @Test
    public void testResetClearsToolCalls() {
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"test\"}}]}}]}");
        assertEquals(1, parser.collectToolCalls().size());

        parser.reset();
        assertEquals(0, parser.collectToolCalls().size());
    }

    @Test
    public void testResetAllowsReuse() {
        // First stream
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_old\",\"type\":\"function\",\"function\":{\"name\":\"old_fn\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{}\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}");

        List<LlmRequest.ToolCall> first = parser.collectToolCalls();
        assertEquals(1, first.size());
        assertEquals("old_fn", first.get(0).function.name);

        // Reset and parse a new stream
        parser.reset();
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_new\",\"type\":\"function\",\"function\":{\"name\":\"new_fn\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{\\\"x\\\":1}\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}");

        List<LlmRequest.ToolCall> second = parser.collectToolCalls();
        assertEquals(1, second.size());
        assertEquals("new_fn", second.get(0).function.name);
        assertEquals("call_new", second.get(0).id);
        assertEquals("{\"x\":1}", second.get(0).function.arguments);
    }

    // ── Full stream simulation ───────────────────────────────────────────

    @Test
    public void testFullStreamSequence() {
        // Simulate a realistic complete OpenAI stream

        // 1. Role-only first chunk
        LlmResponse r0 = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"\"}}]}");
        assertNotNull(r0);
        assertEquals("", r0.content);

        // 2. Content deltas
        LlmResponse r1 = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"content\":\"The \"}}]}");
        LlmResponse r2 = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"content\":\"answer \"}}]}");
        LlmResponse r3 = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"content\":\"is 42.\"}}]}");

        // 3. Terminal chunk
        LlmResponse rTerm = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}");
        assertTrue(rTerm.isTerminal());
        assertEquals("stop", rTerm.finishReason);

        // 4. [DONE] marker
        try {
            parser.parseLine("data: [DONE]");
            fail("Expected StreamDoneException");
        } catch (SseParser.StreamDoneException e) {
            // expected
        }

        // Verify text assembly
        String fullText = r0.content + r1.content + r2.content + r3.content;
        assertEquals("The answer is 42.", fullText);
    }

    @Test
    public void testFullStreamWithToolCalls() {
        // Realistic tool-call stream from OpenAI
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":null}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_weather\",\"type\":\"function\",\"function\":{\"name\":\"get_weather\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{\\n\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"  \\\"location\\\": \\\"Paris\\\",\\n\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"  \\\"unit\\\": \\\"celsius\\\"\\n\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"}\"}}]}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}");

        try {
            parser.parseLine("data: [DONE]");
            fail("Expected StreamDoneException");
        } catch (SseParser.StreamDoneException e) {
            // expected
        }

        List<LlmRequest.ToolCall> toolCalls = parser.collectToolCalls();
        assertEquals(1, toolCalls.size());

        LlmRequest.ToolCall tc = toolCalls.get(0);
        assertEquals("call_weather", tc.id);
        assertEquals("function", tc.type);
        assertEquals("get_weather", tc.function.name);
        assertTrue(tc.function.arguments.contains("\"location\": \"Paris\""));
        assertTrue(tc.function.arguments.contains("\"unit\": \"celsius\""));
    }

    // ── Null content in delta ────────────────────────────────────────────

    @Test
    public void testDeltaWithNullContent() {
        // OpenAI sometimes sends content: null in the first chunk.
        // org.json optString returns the string "null" for an explicit JSON null
        // (the default value only applies when the key is absent entirely).
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":null}}]}");
        assertNotNull(resp);
        // This is a known quirk — the LlmResponse constructor guards against
        // Java-null but not the string "null". Documented here for awareness.
        assertEquals("null", resp.content);
    }

    // ── Empty choices array ──────────────────────────────────────────────

    @Test
    public void testEmptyChoicesArray() {
        // Defensive: empty choices → JSONException → null
        LlmResponse resp = parser.parseLine(
                "data: {\"choices\":[]}");
        assertNull("Empty choices array should be skipped", resp);
    }

    // ── collectToolCalls with no tool calls ──────────────────────────────

    @Test
    public void testCollectToolCallsEmptyByDefault() {
        List<LlmRequest.ToolCall> toolCalls = parser.collectToolCalls();
        assertNotNull(toolCalls);
        assertTrue(toolCalls.isEmpty());
    }

    @Test
    public void testCollectToolCallsEmptyAfterTextOnlyStream() {
        parser.parseLine("data: {\"choices\":[{\"delta\":{\"content\":\"just text\"}}]}");
        parser.parseLine("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}");

        List<LlmRequest.ToolCall> toolCalls = parser.collectToolCalls();
        assertNotNull(toolCalls);
        assertTrue(toolCalls.isEmpty());
    }

    // ── Whitespace handling in data prefix ───────────────────────────────

    @Test
    public void testDataPrefixWithExtraWhitespace() {
        // "data: " prefix strips then trims the payload
        LlmResponse resp = parser.parseLine(
                "data:   {\"choices\":[{\"delta\":{\"content\":\"spaced\"}}]}  ");
        assertNotNull(resp);
        assertEquals("spaced", resp.content);
    }
}
