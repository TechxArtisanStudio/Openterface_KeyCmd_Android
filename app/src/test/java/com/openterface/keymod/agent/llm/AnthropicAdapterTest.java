package com.openterface.keymod.agent.llm;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.net.HttpURLConnection;
import java.net.URL;

import static org.junit.Assert.*;

/**
 * Unit tests for {@link AnthropicAdapter}.
 */
@RunWith(RobolectricTestRunner.class)
public class AnthropicAdapterTest {

    private AnthropicAdapter adapter;

    @Before
    public void setUp() {
        adapter = new AnthropicAdapter();
    }

    // ── Provider metadata ──────────────────────────────────────────────

    @Test
    public void testName() {
        assertEquals("Anthropic", adapter.name());
    }

    @Test
    public void testSupportsStreaming() {
        assertTrue(adapter.supportsStreaming());
    }

    @Test
    public void testUnsupportedMessageIsNull() {
        assertNull(adapter.unsupportedMessage());
    }

    // ── URL building ───────────────────────────────────────────────────

    @Test
    public void testBuildUrlAppendsV1AndMessages() {
        String url = adapter.buildUrl("https://api.anthropic.com", "claude-3-sonnet");
        assertEquals("https://api.anthropic.com/v1/messages", url);
    }

    @Test
    public void testBuildUrlWithTrailingSlash() {
        String url = adapter.buildUrl("https://api.anthropic.com/", "claude-3-sonnet");
        assertEquals("https://api.anthropic.com/v1/messages", url);
    }

    @Test
    public void testBuildUrlAlreadyHasV1() {
        String url = adapter.buildUrl("https://api.anthropic.com/v1", "claude-3-sonnet");
        assertEquals("https://api.anthropic.com/v1/messages", url);
    }

    // ── Auth headers ───────────────────────────────────────────────────

    @Test
    public void testSetAuthHeaders() throws Exception {
        HttpURLConnection conn = (HttpURLConnection)
                new URL("https://api.anthropic.com/v1/messages").openConnection();
        adapter.setAuthHeaders(conn, "sk-ant-test");
        assertEquals("sk-ant-test", conn.getRequestProperty("x-api-key"));
        assertEquals("2023-06-01", conn.getRequestProperty("anthropic-version"));
        assertTrue(conn.getRequestProperty("Content-Type").contains("application/json"));
    }

    @Test
    public void testSetAuthHeadersNullKey() throws Exception {
        HttpURLConnection conn = (HttpURLConnection)
                new URL("https://api.anthropic.com/v1/messages").openConnection();
        adapter.setAuthHeaders(conn, null);
        assertNull(conn.getRequestProperty("x-api-key"));
        // anthropic-version should still be set
        assertEquals("2023-06-01", conn.getRequestProperty("anthropic-version"));
    }

    // ── Request body ───────────────────────────────────────────────────

    @Test
    public void testBuildBodySystemMessage() throws JSONException {
        LlmRequest request = new LlmRequest("claude-3-sonnet");
        request.addSystemMessage("You are helpful.");
        request.addUserMessage("Hello");
        request.maxTokens = 1024;

        JSONObject body = adapter.buildBody(request, false);
        assertEquals("claude-3-sonnet", body.getString("model"));
        assertEquals(1024, body.getInt("max_tokens"));
        assertFalse(body.getBoolean("stream"));

        // System should be top-level field
        assertEquals("You are helpful.", body.getString("system"));

        // Messages should not contain system role
        org.json.JSONArray msgs = body.getJSONArray("messages");
        assertEquals(1, msgs.length());
        assertEquals("user", msgs.getJSONObject(0).getString("role"));
    }

    @Test
    public void testBuildBodyUserAndAssistant() throws JSONException {
        LlmRequest request = new LlmRequest("claude-3-sonnet");
        request.addUserMessage("Hello");
        request.addAssistantMessage("Hi there!");
        request.addUserMessage("How are you?");

        JSONObject body = adapter.buildBody(request, false);
        org.json.JSONArray msgs = body.getJSONArray("messages");
        assertEquals(3, msgs.length());
        assertEquals("user", msgs.getJSONObject(0).getString("role"));
        assertEquals("assistant", msgs.getJSONObject(1).getString("role"));
        assertEquals("user", msgs.getJSONObject(2).getString("role"));
    }

    @Test
    public void testBuildBodyDefaultMaxTokens() throws JSONException {
        LlmRequest request = new LlmRequest("claude-3-sonnet");
        request.maxTokens = 0; // not set → should default to 4096
        request.addUserMessage("Hello");

        JSONObject body = adapter.buildBody(request, false);
        assertEquals(4096, body.getInt("max_tokens"));
    }

    @Test
    public void testBuildBodyTemperature() throws JSONException {
        LlmRequest request = new LlmRequest("claude-3-sonnet");
        request.temperature = 0.5;
        request.addUserMessage("Hello");

        JSONObject body = adapter.buildBody(request, false);
        assertEquals(0.5, body.getDouble("temperature"), 0.001);
    }

    // ── Response parsing ───────────────────────────────────────────────

    @Test
    public void testParseNonStreamingResponse() throws JSONException {
        String body = "{"
                + "\"id\":\"msg_01X\","
                + "\"type\":\"message\","
                + "\"role\":\"assistant\","
                + "\"model\":\"claude-3-sonnet\","
                + "\"content\":[{\"type\":\"text\",\"text\":\"Hello!\"}],"
                + "\"stop_reason\":\"end_turn\","
                + "\"usage\":{\"input_tokens\":10,\"output_tokens\":5}"
                + "}";

        LlmResponse resp = adapter.parseNonStreamingResponse(body);
        assertEquals("Hello!", resp.content);
        assertEquals("end_turn", resp.finishReason);
        assertEquals("claude-3-sonnet", resp.model);
        assertEquals(10, resp.promptTokens);
        assertEquals(5, resp.completionTokens);
    }

    @Test
    public void testParseNonStreamingResponseMultipleBlocks() throws JSONException {
        String body = "{"
                + "\"content\":["
                + "{\"type\":\"text\",\"text\":\"First paragraph\"},"
                + "{\"type\":\"text\",\"text\":\"Second paragraph\"}"
                + "],"
                + "\"stop_reason\":\"end_turn\","
                + "\"usage\":{\"input_tokens\":5,\"output_tokens\":10}"
                + "}";

        LlmResponse resp = adapter.parseNonStreamingResponse(body);
        assertTrue(resp.content.contains("First paragraph"));
        assertTrue(resp.content.contains("Second paragraph"));
        assertTrue(resp.content.contains("\n"));
    }

    // ── Tool role handling ───────────────────────────────────────────────

    @Test
    public void testAnthropicToolRoleMessageHandling() throws JSONException {
        // Tool result messages are converted to "user" role with tool_result content blocks.
        // This is the format required by the Anthropic Messages API.
        LlmRequest request = new LlmRequest("claude-3-sonnet");
        request.addUserMessage("What's the weather?");
        request.addToolResult("call_123", "{\"temperature\": 72}");

        JSONObject body = adapter.buildBody(request, false);
        org.json.JSONArray msgs = body.getJSONArray("messages");

        // Tool message should be converted to user role with tool_result content block
        assertEquals("Both messages should be present", 2, msgs.length());
        assertEquals("user", msgs.getJSONObject(0).getString("role"));
        assertEquals("What's the weather?", msgs.getJSONObject(0).getString("content"));

        // Tool result is converted to user role with tool_result content block
        assertEquals("user", msgs.getJSONObject(1).getString("role"));
        org.json.JSONArray contentBlocks = msgs.getJSONObject(1).getJSONArray("content");
        assertEquals(1, contentBlocks.length());
        assertEquals("tool_result", contentBlocks.getJSONObject(0).getString("type"));
        assertEquals("call_123", contentBlocks.getJSONObject(0).getString("tool_use_id"));
        assertEquals("{\"temperature\": 72}", contentBlocks.getJSONObject(0).getString("content"));
    }

    @Test
    public void testAnthropicMultiTurnToolConversation() throws JSONException {
        // Tool results are converted to "user" role with tool_result content blocks.
        // This ensures the full conversation context is preserved for the Anthropic API.
        LlmRequest request = new LlmRequest("claude-3-sonnet");

        // User asks a question
        request.addUserMessage("What's the weather in SF?");

        // Assistant responds with a tool call
        request.addAssistantMessage("Let me check the weather.");

        // Tool returns a result
        request.addToolResult("call_456", "{\"temp\": 65, \"condition\": \"foggy\"}");

        // Assistant provides final answer
        request.addAssistantMessage("It's 65°F and foggy in San Francisco.");

        JSONObject body = adapter.buildBody(request, false);
        org.json.JSONArray msgs = body.getJSONArray("messages");

        // All 4 messages should be present
        assertEquals("All messages should be included", 4, msgs.length());

        // Verify role mapping
        assertEquals("user", msgs.getJSONObject(0).getString("role"));
        assertEquals("What's the weather in SF?", msgs.getJSONObject(0).getString("content"));

        assertEquals("assistant", msgs.getJSONObject(1).getString("role"));
        assertEquals("Let me check the weather.", msgs.getJSONObject(1).getString("content"));

        // Tool result is converted to user role with tool_result content block
        assertEquals("user", msgs.getJSONObject(2).getString("role"));
        org.json.JSONArray toolContent = msgs.getJSONObject(2).getJSONArray("content");
        assertEquals("tool_result", toolContent.getJSONObject(0).getString("type"));
        assertEquals("call_456", toolContent.getJSONObject(0).getString("tool_use_id"));

        assertEquals("assistant", msgs.getJSONObject(3).getString("role"));
        assertEquals("It's 65°F and foggy in San Francisco.", msgs.getJSONObject(3).getString("content"));
    }

    // ── SSE parser factory ─────────────────────────────────────────────

    @Test
    public void testCreateSseParser() {
        SseParser parser = adapter.createSseParser();
        assertNotNull(parser);
        assertTrue(parser instanceof AnthropicSseParser);
    }

    // ── Malformed response handling ────────────────────────────────────

    @Test
    public void testParseNonStreamingEmptyContent() throws JSONException {
        // Empty "content" array — loop body never runs, StringBuilder stays empty.
        String body = "{\"content\":[],\"stop_reason\":\"end_turn\","
                + "\"usage\":{\"input_tokens\":5,\"output_tokens\":0}}";
        LlmResponse resp = adapter.parseNonStreamingResponse(body);
        assertEquals("Empty content array should yield empty string", "", resp.content);
        assertEquals("end_turn", resp.finishReason);
    }

    @Test(expected = JSONException.class)
    public void testParseNonStreamingMalformedJson() throws JSONException {
        // Invalid JSON — new JSONObject(body) throws JSONException.
        // The method declares throws JSONException so callers must handle it.
        adapter.parseNonStreamingResponse("not valid json{{{");
    }

    @Test
    public void testAnthropicSetAuthHeadersEmptyKey() throws Exception {
        // Empty string API key — the guard (!= null && !isEmpty()) should skip the header.
        HttpURLConnection conn = (HttpURLConnection)
                new URL("https://api.anthropic.com/v1/messages").openConnection();
        adapter.setAuthHeaders(conn, "");
        assertNull("Empty API key should not add x-api-key header",
                conn.getRequestProperty("x-api-key"));
        // anthropic-version should still be set regardless
        assertEquals("2023-06-01", conn.getRequestProperty("anthropic-version"));
    }

    // ── Temperature zero guard ───────────────────────────────────────────

    @Test
    public void testAnthropicTemperatureZeroOmitted() throws JSONException {
        // temperature=0.0 should be omitted from request body
        // because the guard in buildBody() is `request.temperature > 0`
        LlmRequest request = new LlmRequest("claude-3-sonnet");
        request.temperature = 0.0;
        request.addUserMessage("Hello");

        JSONObject body = adapter.buildBody(request, false);
        assertFalse("temperature=0.0 should be omitted from body (guard: > 0)",
                body.has("temperature"));
    }

    // ── Comprehensive auth header verification ─────────────────────────

    @Test
    public void testAnthropicAdapterAuthHeaders() throws Exception {
        // Verify that setAuthHeaders sets x-api-key and anthropic-version headers.
        // Uses a real HttpURLConnection to check header values via getRequestProperty().
        HttpURLConnection conn = (HttpURLConnection)
                new URL("https://api.anthropic.com/v1/messages").openConnection();

        adapter.setAuthHeaders(conn, "sk-ant-test-key-123");

        // x-api-key should be set to the API key
        assertEquals("x-api-key should be set to the provided API key",
                "sk-ant-test-key-123", conn.getRequestProperty("x-api-key"));

        // anthropic-version should always be "2023-06-01"
        assertEquals("anthropic-version should be set to 2023-06-01",
                "2023-06-01", conn.getRequestProperty("anthropic-version"));

        // Content-Type should be application/json
        String contentType = conn.getRequestProperty("Content-Type");
        assertNotNull("Content-Type should be set", contentType);
        assertTrue("Content-Type should contain application/json",
                contentType.contains("application/json"));

        conn.disconnect();
    }

    @Test
    public void testAnthropicAdapterAuthHeadersMultipleKeys() throws Exception {
        // Verify different API keys produce different headers
        HttpURLConnection conn1 = (HttpURLConnection)
                new URL("https://api.anthropic.com/v1/messages").openConnection();
        HttpURLConnection conn2 = (HttpURLConnection)
                new URL("https://api.anthropic.com/v1/messages").openConnection();

        adapter.setAuthHeaders(conn1, "key-alpha");
        adapter.setAuthHeaders(conn2, "key-beta");

        assertEquals("key-alpha", conn1.getRequestProperty("x-api-key"));
        assertEquals("key-beta", conn2.getRequestProperty("x-api-key"));

        // anthropic-version should be the same regardless of key
        assertEquals(conn1.getRequestProperty("anthropic-version"),
                conn2.getRequestProperty("anthropic-version"));

        conn1.disconnect();
        conn2.disconnect();
    }
}
