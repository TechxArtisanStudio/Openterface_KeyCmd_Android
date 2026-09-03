package com.openterface.keymod.agent.settings;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;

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
 * Unit tests for {@link AIConfigProvider}.
 *
 * <p>AIKeyManager uses EncryptedSharedPreferences with AndroidKeyStore, which
 * is unavailable in Robolectric. We use reflection to inject a plain
 * SharedPreferences-backed AIKeyManager instance before AIConfigProvider
 * is constructed.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AIConfigProviderTest {

    private Context context;

    @Before
    public void setUp() throws Exception {
        context = RuntimeEnvironment.getApplication();
        // Reset all singletons to ensure test isolation
        resetAllSingletons();
        // Inject a plain-SharedPreferences AIKeyManager (bypasses AndroidKeyStore)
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
        // Allocate instance without calling constructor using reflection to access Unsafe
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafeField = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafeField.setAccessible(true);
        Object unsafe = theUnsafeField.get(null);
        java.lang.reflect.Method allocateInstance = unsafeClass.getMethod("allocateInstance", Class.class);
        AIKeyManager stubManager = (AIKeyManager) allocateInstance.invoke(unsafe, AIKeyManager.class);

        // Set prefs field to plain SharedPreferences
        SharedPreferences plainPrefs = context.getSharedPreferences(
                "test_ai_keys_prefs", Context.MODE_PRIVATE);
        Field prefsField = AIKeyManager.class.getDeclaredField("prefs");
        prefsField.setAccessible(true);
        prefsField.set(stubManager, plainPrefs);

        // Set the singleton instance
        Field instanceField = AIKeyManager.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        instanceField.set(null, stubManager);
    }

    // ── Singleton behavior ──────────────────────────────────────────────

    @Test
    public void testGetInstanceNotNull() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertNotNull("getInstance should return non-null", config);
    }

    @Test
    public void testGetInstanceSameObject() {
        AIConfigProvider first = AIConfigProvider.getInstance(context);
        AIConfigProvider second = AIConfigProvider.getInstance(context);
        assertSame("getInstance should return same object", first, second);
    }

    // ── getEndpoint ─────────────────────────────────────────────────────

    @Test
    public void testGetEndpointDefaultProvider() {
        // Default providers are loaded; OpenAI is first and auto-selected
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Default endpoint should be OpenAI",
                "https://api.openai.com/v1", config.getEndpoint());
    }

    @Test
    public void testGetEndpointWhenProviderSet() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createAnthropic();
        manager.addProvider(provider);
        // addProvider auto-selects; verify endpoint matches

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("https://api.anthropic.com/v1", config.getEndpoint());
    }

    // ── getModel ────────────────────────────────────────────────────────

    @Test
    public void testGetModelDefaultProvider() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Default model should be OpenAI's", "gpt-4o", config.getModel());
    }

    @Test
    public void testGetModelWhenProviderSet() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createGoogle();
        manager.addProvider(provider);

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("gemini-2.0-flash", config.getModel());
    }

    // ── getApiKey ───────────────────────────────────────────────────────

    @Test
    public void testGetApiKeyWhenNoKeySaved() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        // Default providers loaded, but no key saved
        assertEquals("", config.getApiKey());
    }

    @Test
    public void testGetApiKeyWhenKeyExists() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createOpenAI();
        manager.addProvider(provider);
        // addProvider auto-selects

        AIKeyManager keyManager = AIKeyManager.getInstance(context);
        keyManager.saveKey(provider.id, "sk-test-key-123");

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("sk-test-key-123", config.getApiKey());
    }

    // ── isConfigured ────────────────────────────────────────────────────

    @Test
    public void testIsConfiguredFalseNoProvider() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertFalse("Should not be configured without provider", config.isConfigured());
    }

    @Test
    public void testIsConfiguredFalseNoEndpoint() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = new AIProvider("Test", "", "model", false);
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertFalse("Should not be configured without endpoint", config.isConfigured());
    }

    @Test
    public void testIsConfiguredFalseNoKey() {
        // Default OpenAI provider selected but no API key saved
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertFalse("Should not be configured without API key", config.isConfigured());
    }

    @Test
    public void testIsConfiguredTrue() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createOpenAI();
        manager.addProvider(provider); // auto-selects

        AIKeyManager keyManager = AIKeyManager.getInstance(context);
        keyManager.saveKey(provider.id, "sk-test-key");

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertTrue("Should be configured with provider + endpoint + key",
                config.isConfigured());
    }

    @Test
    public void testIsConfiguredApiKeyOptional() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        // Local provider with apiKeyOptional = true
        AIProvider provider = new AIProvider("Local", "http://localhost:11434/v1",
                "qwen2.5:7b", true);
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertTrue("Should be configured even without key for optional providers",
                config.isConfigured());
    }

    // ── getProviderName ─────────────────────────────────────────────────

    @Test
    public void testGetProviderNameDefault() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Default provider should be OpenAI", "OpenAI", config.getProviderName());
    }

    @Test
    public void testGetProviderNameAnthropic() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createAnthropic();
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Anthropic", config.getProviderName());
    }

    @Test
    public void testGetProviderNameGoogle() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createGoogle();
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Google", config.getProviderName());
    }

    @Test
    public void testGetProviderNameLocalReturnsCustom() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createOllamaLocal();
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Local providers should map to Custom", "Custom",
                config.getProviderName());
    }

    @Test
    public void testGetProviderNameMistral() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createMistral();
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Mistral", config.getProviderName());
    }

    @Test
    public void testGetProviderNameGroq() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createGroq();
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Groq", config.getProviderName());
    }

    @Test
    public void testGetProviderNameDashScope() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createDashScope();
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("DashScope", config.getProviderName());
    }

    @Test
    public void testGetProviderNameDeepSeek() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createDeepSeek();
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("DeepSeek", config.getProviderName());
    }

    @Test
    public void testGetProviderNameCustomProvider() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider custom = new AIProvider("MyCustomLLM",
                "http://myserver/v1", "my-model", false);
        manager.addProvider(custom); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Unknown providers should map to Custom", "Custom",
                config.getProviderName());
    }

    // ── getAdapterNameByURL ─────────────────────────────────────────────

    @Test
    public void testGetAdapterNameByURLAnthropic() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Anthropic",
                config.getAdapterNameByURL("https://api.anthropic.com/v1/messages"));
    }

    @Test
    public void testGetAdapterNameByURLGoogle() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Google",
                config.getAdapterNameByURL("https://generativelanguage.googleapis.com/v1beta"));
    }

    @Test
    public void testGetAdapterNameByURLGoogleAlternate() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Google",
                config.getAdapterNameByURL("https://googleapis.com/some/path"));
    }

    @Test
    public void testGetAdapterNameByURLOpenAIDefault() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("OpenAI",
                config.getAdapterNameByURL("https://api.openai.com/v1"));
    }

    @Test
    public void testGetAdapterNameByURLCustomEndpoint() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("OpenAI",
                config.getAdapterNameByURL("http://localhost:11434/v1"));
    }

    @Test
    public void testGetAdapterNameByURLNull() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("OpenAI", config.getAdapterNameByURL(null));
    }

    @Test
    public void testGetAdapterNameByURLEmpty() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("OpenAI", config.getAdapterNameByURL(""));
    }

    // ── getAdapter ──────────────────────────────────────────────────────

    @Test
    public void testGetAdapterReturnsNonNull() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertNotNull("getAdapter should never return null", config.getAdapter());
    }

    @Test
    public void testGetAdapterMatchesProviderName() {
        AIProviderManager manager = AIProviderManager.getInstance(context);
        AIProvider provider = AIProvider.createAnthropic();
        manager.addProvider(provider); // auto-selects

        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertEquals("Anthropic", config.getAdapter().name());
    }

    // ── getProviderManager / getKeyManager ──────────────────────────────

    @Test
    public void testGetProviderManagerNotNull() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertNotNull(config.getProviderManager());
    }

    @Test
    public void testGetKeyManagerNotNull() {
        AIConfigProvider config = AIConfigProvider.getInstance(context);
        assertNotNull(config.getKeyManager());
    }
}
