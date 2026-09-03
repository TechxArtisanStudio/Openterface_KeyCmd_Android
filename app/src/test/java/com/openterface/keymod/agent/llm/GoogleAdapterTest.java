package com.openterface.keymod.agent.llm;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Unit tests for GoogleAdapter — covers URL building, role mapping,
 * system instruction extraction, and response parsing.
 */
@RunWith(RobolectricTestRunner.class)
public class GoogleAdapterTest {

    private GoogleAdapter adapter;

    @Before
    public void setUp() {
        adapter = new GoogleAdapter();
    }

    // ── URL building ───────────────────────────────────────────────────

    @Test
    public void testBuildUrlIncludesModel() {
        String url = adapter.buildUrl("https://generativelanguage.googleapis.com", "gemini-pro");
        assertTrue("URL should contain model path",
                url.contains("/v1beta/models/gemini-pro:generateContent"));
    }

    @Test
    public void testBuildUrlStripsTrailingSlash() {
        String url = adapter.buildUrl("https://generativelanguage.googleapis.com/", "gemini-pro");
        assertFalse("URL should not have double slashes",
                url.contains("googleapis.com//v1beta"));
        assertTrue(url.contains("/v1beta/models/gemini-pro:generateContent"));
    }

    // ── Stream URL building ────────────────────────────────────────────

    @Test
    public void testBuildStreamUrlFormat() {
        String url = adapter.buildStreamUrl(
                "https://generativelanguage.googleapis.com", "gemini-pro");
        assertTrue("Stream URL should contain :streamGenerateContent?alt=sse",
                url.contains(":streamGenerateContent?alt=sse"));
    }

    @Test
    public void testBuildStreamUrlTrailingSlashNormalized() {
        String url = adapter.buildStreamUrl(
                "https://generativelanguage.googleapis.com/", "gemini-pro");
        assertFalse("Stream URL should not have double slashes",
                url.contains("googleapis.com//v1beta"));
        assertTrue("Stream URL should contain full stream path",
                url.contains("/v1beta/models/gemini-pro:streamGenerateContent?alt=sse"));
    }

    @Test
    public void testBuildStreamUrlNoTrailingSlash() {
        String url = adapter.buildStreamUrl(
                "https://generativelanguage.googleapis.com", "gemini-2.0-flash");
        assertEquals(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:streamGenerateContent?alt=sse",
                url);
    }

    // ── Auth ───────────────────────────────────────────────────────────

    @Test
    public void testAppendAuthToUrlAppendsKey() {
        String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-pro:generateContent";
        String authed = adapter.appendAuthToUrl(url, "my-api-key");
        assertEquals("appendAuthToUrl should append key as query param",
                url + "?key=my-api-key", authed);
    }

    @Test
    public void testAppendAuthToUrlWithExistingParams() {
        String url = "https://example.com/api?alt=sse";
        String authed = adapter.appendAuthToUrl(url, "key123");
        assertEquals("appendAuthToUrl should append with & when ? already present",
                url + "&key=key123", authed);
    }

    @Test
    public void testSetAuthHeadersSetsContentTypeOnly() throws Exception {
        // Gemini auth uses query param (appendAuthToUrl), not header
        HttpURLConnection conn = (HttpURLConnection)
                new URL("https://generativelanguage.googleapis.com").openConnection();
        adapter.setAuthHeaders(conn, "my-api-key");
        assertEquals("application/json", conn.getRequestProperty("Content-Type"));
        // x-goog-api-key is NOT set as a header — it's appended to the URL instead
        assertNull("API key should not be in header for Gemini",
                conn.getRequestProperty("x-goog-api-key"));
    }

    @Test
    public void testSetAuthHeadersSkipsEmptyApiKey() throws Exception {
        HttpURLConnection conn = (HttpURLConnection)
                new URL("https://generativelanguage.googleapis.com").openConnection();
        adapter.setAuthHeaders(conn, "");
        assertNull("Empty API key should not set x-goog-api-key header",
                conn.getRequestProperty("x-goog-api-key"));
    }

    // ── Request body building ──────────────────────────────────────────

    @Test
    public void testBuildBodyRoles() throws JSONException {
        LlmRequest request = new LlmRequest("gemini-pro");
        request.addUserMessage("Hello");
        request.addAssistantMessage("Hi!");

        JSONObject body = adapter.buildBody(request, false);
        String bodyStr = body.toString();

        // "assistant" should be mapped to "model"
        assertTrue("Body should contain model role",
                bodyStr.contains("\"role\":\"model\""));
        assertFalse("Body should not contain assistant role",
                bodyStr.contains("\"role\":\"assistant\""));
        assertTrue("Body should contain user role",
                bodyStr.contains("\"role\":\"user\""));
    }

    @Test
    public void testBuildBodySystem() throws JSONException {
        LlmRequest request = new LlmRequest("gemini-pro");
        request.addSystemMessage("You are helpful.");
        request.addUserMessage("Hello");

        JSONObject body = adapter.buildBody(request, false);

        // system should be extracted to systemInstruction
        assertTrue("Body should contain systemInstruction",
                body.has("systemInstruction"));
        JSONObject sysInst = body.getJSONObject("systemInstruction");
        assertTrue("systemInstruction should contain text",
                sysInst.toString().contains("You are helpful."));

        // System message should NOT be in contents
        JSONArray contents = body.getJSONArray("contents");
        for (int i = 0; i < contents.length(); i++) {
            JSONObject content = contents.getJSONObject(i);
            assertNotEquals("No system role in contents",
                    "system", content.optString("role"));
        }
    }

    @Test
    public void testBuildBodyGenerationConfig() throws JSONException {
        LlmRequest request = new LlmRequest("gemini-pro");
        request.maxTokens = 2048;
        request.temperature = 0.5;
        request.addUserMessage("Hello");

        JSONObject body = adapter.buildBody(request, false);
        assertTrue("Body should contain generationConfig",
                body.has("generationConfig"));

        JSONObject config = body.getJSONObject("generationConfig");
        assertEquals(2048, config.getInt("maxOutputTokens"));
        assertEquals(0.5, config.getDouble("temperature"), 0.001);
    }

    // ── Response parsing ───────────────────────────────────────────────

    @Test
    public void testParseResponse() throws JSONException {
        String body = "{"
                + "\"candidates\":[{"
                + "\"content\":{\"parts\":[{\"text\":\"I'm doing well!\"}],\"role\":\"model\"},"
                + "\"finishReason\":\"STOP\""
                + "}],"
                + "\"usageMetadata\":{\"promptTokenCount\":10,\"candidatesTokenCount\":5}"
                + "}";

        LlmResponse response = adapter.parseNonStreamingResponse(body);
        assertEquals("I'm doing well!", response.content);
        assertEquals("stop", response.finishReason);
        assertEquals(10, response.promptTokens);
        assertEquals(5, response.completionTokens);
    }

    @Test
    public void testParseResponseEmptyCandidates() throws JSONException {
        String body = "{\"candidates\":[],\"usageMetadata\":{\"promptTokenCount\":5,\"candidatesTokenCount\":0}}";

        LlmResponse response = adapter.parseNonStreamingResponse(body);
        assertEquals("", response.content);
        assertNull(response.finishReason);
    }

    // ── Tool role handling ───────────────────────────────────────────────

    @Test
    public void testGoogleToolRoleMessageFormat() throws JSONException {
        // NOTE: Current behavior maps tool role to "tool" which Gemini API may reject.
        // Gemini API expects roles to be "user" or "model". Tool results should be sent
        // as "user" role with functionResponse parts, but the current implementation
        // passes the "tool" role through unchanged.
        LlmRequest request = new LlmRequest("gemini-pro");
        request.addUserMessage("What's the weather?");
        request.addToolResult("call_123", "{\"temperature\": 72}");

        JSONObject body = adapter.buildBody(request, false);
        JSONArray contents = body.getJSONArray("contents");

        // Tool message is included but with role "tool" (not converted to "user")
        assertEquals("Tool message is included in contents", 2, contents.length());

        JSONObject toolMsg = contents.getJSONObject(1);
        assertEquals("Tool role passes through unchanged — Gemini API may reject this",
                "tool", toolMsg.getString("role"));

        // The content is in a "parts" array with "text" field
        JSONArray parts = toolMsg.getJSONArray("parts");
        assertEquals(1, parts.length());
        assertEquals("{\"temperature\": 72}", parts.getJSONObject(0).getString("text"));
    }

    @Test
    public void testGoogleMultiTurnToolConversation() throws JSONException {
        // NOTE: Current behavior includes tool messages with "tool" role, which is not
        // a valid Gemini role. A proper implementation should convert tool results to
        // "user" role messages with functionResponse parts.
        LlmRequest request = new LlmRequest("gemini-pro");

        // User asks a question
        request.addUserMessage("What's the weather in SF?");

        // Model responds (will be mapped to "model" role)
        request.addAssistantMessage("Let me check the weather.");

        // Tool returns a result (stays as "tool" role)
        request.addToolResult("call_789", "{\"temp\": 65, \"condition\": \"foggy\"}");

        // Model provides final answer
        request.addAssistantMessage("It's 65°F and foggy in San Francisco.");

        JSONObject body = adapter.buildBody(request, false);
        JSONArray contents = body.getJSONArray("contents");

        // All 4 messages are included
        assertEquals("All messages are included in contents", 4, contents.length());

        // Verify role mapping
        assertEquals("user", contents.getJSONObject(0).getString("role"));
        assertEquals("model", contents.getJSONObject(1).getString("role")); // assistant → model
        assertEquals("tool", contents.getJSONObject(2).getString("role")); // tool stays as tool
        assertEquals("model", contents.getJSONObject(3).getString("role")); // assistant → model

        // Verify content
        assertEquals("What's the weather in SF?",
                contents.getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text"));
        assertEquals("Let me check the weather.",
                contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("text"));
        assertEquals("{\"temp\": 65, \"condition\": \"foggy\"}",
                contents.getJSONObject(2).getJSONArray("parts").getJSONObject(0).getString("text"));
        assertEquals("It's 65°F and foggy in San Francisco.",
                contents.getJSONObject(3).getJSONArray("parts").getJSONObject(0).getString("text"));
    }

    // ── SSE parser factory ─────────────────────────────────────────────

    @Test
    public void testCreateSseParser() {
        SseParser parser = adapter.createSseParser();
        assertNotNull(parser);
        assertTrue("Should return GeminiSseParser",
                parser instanceof GeminiSseParser);
    }

    // ── Provider metadata ──────────────────────────────────────────────

    @Test
    public void testUnsupportedMessage() {
        assertNull("Google adapter should be fully supported",
                adapter.unsupportedMessage());
    }

    @Test
    public void testSupportsStreaming() {
        assertTrue(adapter.supportsStreaming());
    }

    @Test
    public void testName() {
        assertEquals("Google", adapter.name());
    }

    // ── Malformed response handling ────────────────────────────────────

    @Test
    public void testParseNonStreamingEmptyCandidates() throws JSONException {
        // Empty candidates array — the guard (candidates != null && length > 0) skips
        // extraction, so text stays "" and finishReason stays null.
        String body = "{\"candidates\":[],\"usageMetadata\":{\"promptTokenCount\":3,\"candidatesTokenCount\":0}}";
        LlmResponse response = adapter.parseNonStreamingResponse(body);
        assertEquals("Empty candidates should yield empty content", "", response.content);
        assertNull("Empty candidates should yield null finishReason", response.finishReason);
        assertEquals(3, response.promptTokens);
        assertEquals(0, response.completionTokens);
    }

    @Test
    public void testParseNonStreamingNullContent() throws JSONException {
        // Candidate exists but content is JSON null.
        // optJSONObject("content") returns null → null check skips parts extraction → "".
        String body = "{\"candidates\":[{\"content\":null,\"finishReason\":\"STOP\"}],"
                + "\"usageMetadata\":{\"promptTokenCount\":5,\"candidatesTokenCount\":0}}";
        LlmResponse response = adapter.parseNonStreamingResponse(body);
        assertEquals("Null content should yield empty string", "", response.content);
        assertEquals("stop", response.finishReason);
    }

    // ── Auth header verification ───────────────────────────────────────

    @Test
    public void testGoogleAdapterAuthHeaders() throws Exception {
        // Google Gemini uses query-parameter auth (appendAuthToUrl), NOT header auth.
        // setAuthHeaders only sets Content-Type. The API key is appended to the URL
        // via appendAuthToUrl() as ?key=API_KEY.
        //
        // This test verifies:
        // 1. setAuthHeaders sets Content-Type but NOT x-goog-api-key header
        // 2. appendAuthToUrl correctly appends the key as a query parameter

        // Part 1: setAuthHeaders — only Content-Type, no API key header
        HttpURLConnection conn = (HttpURLConnection)
                new URL("https://generativelanguage.googleapis.com").openConnection();
        adapter.setAuthHeaders(conn, "my-api-key");

        assertEquals("Content-Type should be application/json",
                "application/json", conn.getRequestProperty("Content-Type"));
        assertNull("x-goog-api-key should NOT be set as a header "
                        + "(Gemini uses query-param auth)",
                conn.getRequestProperty("x-goog-api-key"));
        conn.disconnect();

        // Part 2: appendAuthToUrl — key appended as query param
        String baseUrl = "https://generativelanguage.googleapis.com"
                + "/v1beta/models/gemini-pro:generateContent";
        String authedUrl = adapter.appendAuthToUrl(baseUrl, "my-api-key");
        assertEquals("API key should be appended as ?key= query parameter",
                baseUrl + "?key=my-api-key", authedUrl);

        // Part 3: appendAuthToUrl with existing query params uses &
        String urlWithParams = baseUrl + "?alt=sse";
        String authedUrl2 = adapter.appendAuthToUrl(urlWithParams, "my-api-key");
        assertEquals("Should use & separator when ? already present",
                urlWithParams + "&key=my-api-key", authedUrl2);

        // Part 4: appendAuthToUrl with null/empty key returns URL unchanged
        assertEquals(baseUrl, adapter.appendAuthToUrl(baseUrl, null));
        assertEquals(baseUrl, adapter.appendAuthToUrl(baseUrl, ""));
    }
}
