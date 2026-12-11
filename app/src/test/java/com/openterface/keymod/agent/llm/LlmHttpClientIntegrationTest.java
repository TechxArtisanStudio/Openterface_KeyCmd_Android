package com.openterface.keymod.agent.llm;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import static org.junit.Assert.*;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Integration tests for LlmHttpClient using a local Ollama instance.
 * Requires Ollama running on http://localhost:11434 with qwen2.5:7b.
 *
 * <p>Tests that require Ollama are skipped automatically via {@link Assume}
 * when the service is not reachable, so CI without Ollama still passes.</p>
 *
 * Run with:
 *   ./gradlew testDebugUnitTest --tests "com.openterface.keymod.agent.llm.LlmHttpClientIntegrationTest"
 */
@RunWith(RobolectricTestRunner.class)
public class LlmHttpClientIntegrationTest {

    private static final String OLLAMA_ENDPOINT = "http://localhost:11434/v1";
    private static final String TEST_MODEL = "qwen2.5:7b";

    /**
     * Skip the current test when Ollama is not reachable on localhost:11434.
     * Uses JUnit {@link Assume} so the test is reported as "skipped" rather than "failed".
     */
    private static void assumeOllamaAvailable() {
        try {
            HttpURLConnection conn = (HttpURLConnection)
                    new URL("http://localhost:11434/v1/models").openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            int code = conn.getResponseCode();
            conn.disconnect();
            Assume.assumeTrue("Ollama not reachable at localhost:11434 — skipping",
                    code >= 200 && code < 500);
        } catch (Exception e) {
            Assume.assumeNoException("Ollama not available — skipping", e);
        }
    }

    @Test
    public void testConnectionSuccess() throws Exception {
        assumeOllamaAvailable();
        LlmHttpClient client = new LlmHttpClient("", OLLAMA_ENDPOINT);
        String model = client.testConnection(TEST_MODEL, "Custom");
        assertEquals(TEST_MODEL, model);
    }

    @Test
    public void testChatSync() throws Exception {
        assumeOllamaAvailable();
        LlmHttpClient client = new LlmHttpClient("", OLLAMA_ENDPOINT);
        LlmRequest req = new LlmRequest(TEST_MODEL);
        req.addUserMessage("Reply with only the word 'pong'");
        req.maxTokens = 10;

        LlmResponse resp = client.chatSync(req);
        assertNotNull("Response should not be null", resp);
        assertNotNull("Content should not be null", resp.content);
        assertFalse("Content should not be empty", resp.content.isEmpty());
    }

    @Test
    public void testChatStream() throws Exception {
        assumeOllamaAvailable();
        LlmHttpClient client = new LlmHttpClient("", OLLAMA_ENDPOINT);
        LlmRequest req = new LlmRequest(TEST_MODEL);
        req.addUserMessage("Reply with only the word 'pong'");
        req.maxTokens = 10;

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<LlmResponse> finalRef = new AtomicReference<>();
        AtomicReference<Exception> errorRef = new AtomicReference<>();
        StringBuilder streamed = new StringBuilder();

        client.chatStream(req, new LlmResult() {
            @Override
            public void onChunk(LlmResponse chunk) {
                if (!chunk.content.isEmpty()) {
                    streamed.append(chunk.content);
                }
            }
            @Override
            public void onComplete(LlmResponse fullResponse) {
                finalRef.set(fullResponse);
                latch.countDown();
            }
            @Override
            public void onError(Exception e) {
                errorRef.set(e);
                latch.countDown();
            }
        });

        boolean finished = latch.await(60, TimeUnit.SECONDS);
        assertTrue("Stream should complete within 60s", finished);
        assertNull("No error expected: " + errorRef.get(), errorRef.get());
        assertNotNull("Final response should not be null", finalRef.get());
        assertFalse("Streamed content should not be empty", streamed.toString().isEmpty());
    }

    @Test
    public void testInvalidEndpoint() {
        // Does not require Ollama — uses a non-routable IP to verify error handling
        LlmHttpClient client = new LlmHttpClient("fake-key",
                "http://192.0.2.1:9999/v1"); // non-routable IP
        try {
            client.testConnection("gpt-4", "Custom");
            fail("Expected an exception for invalid endpoint");
        } catch (Exception e) {
            // Expected — any exception means the invalid endpoint was correctly rejected
        }
    }

    @Test
    public void testAnthropicNowSupported() {
        // Does not require Ollama — pure factory check
        assertTrue("Anthropic should be supported",
                ProviderAdapterFactory.isSupported("Anthropic"));
        assertTrue("Google should be supported",
                ProviderAdapterFactory.isSupported("Google"));
    }

    @Test
    public void testWithExplicitAdapter() throws Exception {
        assumeOllamaAvailable();
        // Verify the new adapter-based constructor works
        LlmHttpClient client = new LlmHttpClient("", OLLAMA_ENDPOINT, new OpenAIAdapter());
        LlmRequest req = new LlmRequest(TEST_MODEL);
        req.addUserMessage("Say hi");
        req.maxTokens = 5;

        LlmResponse resp = client.chatSync(req);
        assertNotNull(resp);
        assertFalse(resp.content.isEmpty());
    }
}
