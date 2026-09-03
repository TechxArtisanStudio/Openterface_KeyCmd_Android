package com.openterface.keymod.agent.core;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;

import com.openterface.keymod.agent.llm.LlmHttpClient;
import com.openterface.keymod.agent.llm.ProviderAdapter;
import com.openterface.keymod.agent.settings.AIConfigProvider;
import com.openterface.keymod.agent.settings.AIKeyManager;
import com.openterface.keymod.agent.settings.AIProvider;
import com.openterface.keymod.agent.settings.AIProviderManager;
import com.openterface.keymod.agent.testutil.TestUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

/**
 * Unit tests for {@link LlmClientFactory}.
 *
 * <p>LlmClientFactory is package-private and delegates to {@link AIConfigProvider}
 * (a singleton) for API key, endpoint, and adapter. We reset all singletons in
 * setUp/tearDown and inject a plain-SharedPreferences-backed {@link AIKeyManager}
 * to bypass the AndroidKeyStore requirement of EncryptedSharedPreferences.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LlmClientFactoryTest {

    private Context context;

    @Before
    public void setUp() throws Exception {
        context = RuntimeEnvironment.getApplication();
        resetAllSingletons();
        injectStubKeyManager();
    }

    @After
    public void tearDown() throws Exception {
        resetAllSingletons();
    }

    private void resetAllSingletons() throws Exception {
        TestUtils.resetSingleton(AIConfigProvider.class);
        TestUtils.resetSingleton(AIProviderManager.class);
        TestUtils.resetSingleton(AIKeyManager.class);
        // Clear persisted SharedPreferences to prevent cross-test leakage
        context.getSharedPreferences("ai_provider_prefs", Context.MODE_PRIVATE)
                .edit().clear().commit();
        context.getSharedPreferences("test_ai_keys_prefs", Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    /**
     * Create an AIKeyManager without calling its real constructor (which requires
     * AndroidKeyStore), then set its prefs field to a plain SharedPreferences.
     */
    private void injectStubKeyManager() throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafeField = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafeField.setAccessible(true);
        Object unsafe = theUnsafeField.get(null);
        java.lang.reflect.Method allocateInstance =
                unsafeClass.getMethod("allocateInstance", Class.class);
        AIKeyManager stubManager =
                (AIKeyManager) allocateInstance.invoke(unsafe, AIKeyManager.class);

        SharedPreferences plainPrefs = context.getSharedPreferences(
                "test_ai_keys_prefs", Context.MODE_PRIVATE);
        Field prefsField = AIKeyManager.class.getDeclaredField("prefs");
        prefsField.setAccessible(true);
        prefsField.set(stubManager, plainPrefs);

        Field instanceField = AIKeyManager.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        instanceField.set(null, stubManager);
    }

    // ── Constant ─────────────────────────────────────────────────────────

    @Test
    public void testAgentReadTimeoutConstant() {
        assertEquals("Agent read timeout should be 60 seconds",
                60_000, LlmClientFactory.AGENT_READ_TIMEOUT_MS);
    }

    // ── Constructor ──────────────────────────────────────────────────────

    @Test
    public void testConstructorCreatesFactory() {
        LlmClientFactory factory = new LlmClientFactory(context);
        assertNotNull("Factory should be created", factory);
    }

    // ── getConfig() ──────────────────────────────────────────────────────

    @Test
    public void testGetConfigReturnsNonNull() {
        LlmClientFactory factory = new LlmClientFactory(context);
        AIConfigProvider config = factory.getConfig();
        assertNotNull("getConfig() should return non-null", config);
    }

    @Test
    public void testGetConfigReturnsSingleton() {
        LlmClientFactory factory = new LlmClientFactory(context);
        AIConfigProvider config1 = factory.getConfig();
        AIConfigProvider config2 = factory.getConfig();
        assertSame("getConfig() should return same instance", config1, config2);
    }

    @Test
    public void testGetConfigMatchesDirectLookup() {
        LlmClientFactory factory = new LlmClientFactory(context);
        AIConfigProvider fromFactory = factory.getConfig();
        AIConfigProvider direct = AIConfigProvider.getInstance(context);
        assertSame("getConfig() should match AIConfigProvider.getInstance()",
                fromFactory, direct);
    }

    // ── create() — basic behavior ────────────────────────────────────────

    @Test
    public void testCreateReturnsNonNullClient() {
        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();
        assertNotNull("create() should return non-null client", client);
    }

    @Test
    public void testCreateNewClientEachCall() {
        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client1 = factory.create();
        LlmHttpClient client2 = factory.create();
        assertNotSame("create() should return new instance each call", client1, client2);
    }

    // ── create() — timeout verification via reflection ───────────────────

    @Test
    public void testCreateClientHasCorrectConnectTimeout() throws Exception {
        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        int connectTimeout = readField(client, "connectTimeoutMs");
        assertEquals("Connect timeout should match LlmHttpClient default",
                LlmHttpClient.DEFAULT_CONNECT_TIMEOUT_MS, connectTimeout);
    }

    @Test
    public void testCreateClientHasCorrectReadTimeout() throws Exception {
        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        int readTimeout = readField(client, "readTimeoutMs");
        assertEquals("Read timeout should match AGENT_READ_TIMEOUT_MS",
                LlmClientFactory.AGENT_READ_TIMEOUT_MS, readTimeout);
    }

    // ── create() — config values flow through ────────────────────────────

    @Test
    public void testCreateClientUsesDefaultOpenAIEndpoint() throws Exception {
        // Default provider is OpenAI
        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        String endpoint = readField(client, "endpoint");
        assertEquals("Default endpoint should be OpenAI",
                "https://api.openai.com/v1", endpoint);
    }

    @Test
    public void testCreateClientUsesConfigApiKey() throws Exception {
        // Set up a provider with a known API key
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createOpenAI();
        manager.addProvider(provider); // auto-selects

        AIKeyManager keyManager = AIKeyManager.getInstance(context);
        keyManager.saveKey(provider.id, "sk-test-factory-key");

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        String apiKey = readField(client, "apiKey");
        assertEquals("API key should flow from config to client",
                "sk-test-factory-key", apiKey);
    }

    @Test
    public void testCreateClientWithEmptyApiKey() throws Exception {
        // Default OpenAI provider has no key saved
        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        String apiKey = readField(client, "apiKey");
        assertEquals("Empty API key should be empty string, not null", "", apiKey);
    }

    // ── create() — provider-specific adapter selection ───────────────────

    @Test
    public void testCreateClientWithAnthropicAdapter() throws Exception {
        selectProvider(AIProvider.createAnthropic());

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("Anthropic provider should yield Anthropic adapter",
                "Anthropic", adapter.name());
    }

    @Test
    public void testCreateClientWithGoogleAdapter() throws Exception {
        selectProvider(AIProvider.createGoogle());

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("Google provider should yield Google adapter",
                "Google", adapter.name());
    }

    @Test
    public void testCreateClientWithOpenAIAdapter() throws Exception {
        // Default is OpenAI
        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("OpenAI provider should yield OpenAI adapter",
                "OpenAI", adapter.name());
    }

    @Test
    public void testCreateClientWithMistralProvider() throws Exception {
        selectProvider(AIProvider.createMistral());

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("Mistral should use OpenAI-compatible adapter",
                "OpenAI", adapter.name());
    }

    @Test
    public void testCreateClientWithGroqProvider() throws Exception {
        selectProvider(AIProvider.createGroq());

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("Groq should use OpenAI-compatible adapter",
                "OpenAI", adapter.name());
    }

    @Test
    public void testCreateClientWithDeepSeekProvider() throws Exception {
        selectProvider(AIProvider.createDeepSeek());

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("DeepSeek should use OpenAI-compatible adapter",
                "OpenAI", adapter.name());
    }

    @Test
    public void testCreateClientWithDashScopeProvider() throws Exception {
        selectProvider(AIProvider.createDashScope());

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("DashScope should use OpenAI-compatible adapter",
                "OpenAI", adapter.name());
    }

    @Test
    public void testCreateClientWithLocalProvider() throws Exception {
        selectProvider(AIProvider.createOllamaLocal());

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("Local providers should map to Custom → OpenAI adapter",
                "OpenAI", adapter.name());

        String endpoint = readField(client, "endpoint");
        assertEquals("Local provider endpoint should flow through",
                "http://localhost:11434/v1", endpoint);
    }

    @Test
    public void testCreateClientWithCustomUserProvider() throws Exception {
        AIProvider custom = new AIProvider("MyCustomLLM",
                "https://my-custom-server.example.com/v1", "custom-model-v2", false);
        selectProvider(custom);

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        ProviderAdapter adapter = readField(client, "adapter");
        assertEquals("Custom provider should fall back to OpenAI adapter",
                "OpenAI", adapter.name());

        String endpoint = readField(client, "endpoint");
        assertEquals("Custom endpoint should flow through",
                "https://my-custom-server.example.com/v1", endpoint);
    }

    // ── create() — endpoint trailing slash normalization ─────────────────

    @Test
    public void testCreateClientStripsTrailingSlashFromEndpoint() throws Exception {
        AIProvider provider = new AIProvider("Test",
                "https://api.example.com/v1/", "test-model", true);
        selectProvider(provider);

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client = factory.create();

        String endpoint = readField(client, "endpoint");
        assertEquals("Trailing slash should be stripped",
                "https://api.example.com/v1", endpoint);
    }

    // ── create() — config change between calls ───────────────────────────

    @Test
    public void testCreateReflectsProviderChange() throws Exception {
        LlmClientFactory factory = new LlmClientFactory(context);

        // First client with default OpenAI
        LlmHttpClient client1 = factory.create();
        String endpoint1 = readField(client1, "endpoint");
        assertEquals("https://api.openai.com/v1", endpoint1);

        // Switch to Anthropic
        selectProvider(AIProvider.createAnthropic());

        // Second client should reflect the change
        LlmHttpClient client2 = factory.create();
        String endpoint2 = readField(client2, "endpoint");
        assertEquals("https://api.anthropic.com/v1", endpoint2);
    }

    @Test
    public void testCreateReflectsApiKeyChange() throws Exception {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createOpenAI();
        manager.addProvider(provider);
        AIKeyManager keyManager = AIKeyManager.getInstance(context);
        keyManager.saveKey(provider.id, "sk-first-key");

        LlmClientFactory factory = new LlmClientFactory(context);
        LlmHttpClient client1 = factory.create();
        assertEquals("sk-first-key", (String) readField(client1, "apiKey"));

        // Update the key
        keyManager.saveKey(provider.id, "sk-second-key");
        LlmHttpClient client2 = factory.create();
        assertEquals("sk-second-key", (String) readField(client2, "apiKey"));
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    /**
     * Add a provider and make it the selected one.
     */
    private void selectProvider(AIProvider provider) {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        manager.addProvider(provider); // auto-selects
    }

    /**
     * Read a private field from an object via reflection.
     */
    @SuppressWarnings("unchecked")
    private <T> T readField(Object target, String fieldName) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return (T) field.get(target);
    }
}
