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

import java.lang.reflect.Field;

/**
 * JVM unit tests for {@link AIKeyManager}.
 *
 * <p>AIKeyManager uses EncryptedSharedPreferences with AndroidKeyStore, which
 * is unavailable in Robolectric. We use reflection to allocate an instance
 * without calling the real constructor, then inject a plain
 * SharedPreferences as the {@code prefs} field.</p>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AIKeyManagerTest {

    private AIKeyManager manager;
    private Context context;
    private SharedPreferences plainPrefs;

    @Before
    public void setUp() throws Exception {
        context = RuntimeEnvironment.getApplication();

        // Reset singleton for clean state
        TestUtils.resetSingleton(AIKeyManager.class);

        // Clear shared preferences to prevent cross-test leakage
        context.getSharedPreferences("test_ai_keys_prefs", Context.MODE_PRIVATE)
                .edit().clear().commit();

        // Inject a plain-SharedPreferences-backed AIKeyManager (bypasses AndroidKeyStore)
        manager = createStubKeyManager();
    }

    @After
    public void tearDown() throws Exception {
        TestUtils.resetSingleton(AIKeyManager.class);
    }

    /**
     * Create an AIKeyManager without calling its real constructor (which requires
     * AndroidKeyStore), then set its prefs field to a plain SharedPreferences.
     */
    private AIKeyManager createStubKeyManager() throws Exception {
        // Allocate instance without calling constructor using sun.misc.Unsafe
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafeField = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafeField.setAccessible(true);
        Object unsafe = theUnsafeField.get(null);
        java.lang.reflect.Method allocateInstance = unsafeClass.getMethod("allocateInstance", Class.class);
        AIKeyManager stubManager = (AIKeyManager) allocateInstance.invoke(unsafe, AIKeyManager.class);

        // Set prefs field to plain SharedPreferences
        plainPrefs = context.getSharedPreferences("test_ai_keys_prefs", Context.MODE_PRIVATE);
        Field prefsField = AIKeyManager.class.getDeclaredField("prefs");
        prefsField.setAccessible(true);
        prefsField.set(stubManager, plainPrefs);

        // Set the singleton instance so getInstance() returns our stub
        Field instanceField = AIKeyManager.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        instanceField.set(null, stubManager);

        return stubManager;
    }

    // =====================================================================
    // Save and Get Tests
    // =====================================================================

    @Test
    public void testSaveAndGetKey() {
        manager.saveKey("provider1", "sk-test-key-123");
        String key = manager.getKey("provider1");
        assertEquals("Should retrieve saved key", "sk-test-key-123", key);
    }

    @Test
    public void testSaveKey_overwrite() {
        manager.saveKey("provider1", "first-key");
        manager.saveKey("provider1", "second-key");
        String key = manager.getKey("provider1");
        assertEquals("Should retrieve overwritten key", "second-key", key);
    }

    @Test
    public void testGetKey_notExists() {
        String key = manager.getKey("non-existent-provider");
        assertNull("Non-existent key should return null", key);
    }

    @Test
    public void testGetKey_nullProviderId() {
        String key = manager.getKey(null);
        assertNull("Null provider ID should return null", key);
    }

    @Test
    public void testSaveKey_nullProviderId() {
        // Should not throw, should be a no-op
        manager.saveKey(null, "some-key");
        // Verify nothing was stored
        assertNull(manager.getKey(null));
    }

    @Test
    public void testSaveKey_nullKey_deletesExisting() {
        manager.saveKey("provider1", "some-key");
        manager.saveKey("provider1", null);
        String key = manager.getKey("provider1");
        assertNull("Saving null key should delete it", key);
    }

    @Test
    public void testSaveKey_emptyKey_deletesExisting() {
        manager.saveKey("provider1", "some-key");
        manager.saveKey("provider1", "");
        String key = manager.getKey("provider1");
        assertNull("Saving empty key should delete it", key);
    }

    // =====================================================================
    // HasKey Tests
    // =====================================================================

    @Test
    public void testHasKey_true() {
        manager.saveKey("provider1", "sk-test-key");
        assertTrue("Should return true for saved key", manager.hasKey("provider1"));
    }

    @Test
    public void testHasKey_false_notSaved() {
        assertFalse("Should return false for non-existent key", manager.hasKey("provider1"));
    }

    @Test
    public void testHasKey_false_afterDelete() {
        manager.saveKey("provider1", "sk-test-key");
        manager.deleteKey("provider1");
        assertFalse("Should return false after deletion", manager.hasKey("provider1"));
    }

    @Test
    public void testHasKey_false_afterSaveEmpty() {
        manager.saveKey("provider1", "sk-test-key");
        manager.saveKey("provider1", "");
        assertFalse("Should return false after saving empty", manager.hasKey("provider1"));
    }

    @Test
    public void testHasKey_false_afterSaveNull() {
        manager.saveKey("provider1", "sk-test-key");
        manager.saveKey("provider1", null);
        assertFalse("Should return false after saving null", manager.hasKey("provider1"));
    }

    @Test
    public void testHasKey_nullProviderId() {
        assertFalse("Should return false for null provider ID", manager.hasKey(null));
    }

    // =====================================================================
    // Delete Tests
    // =====================================================================

    @Test
    public void testDeleteKey() {
        manager.saveKey("provider1", "sk-test-key");
        manager.deleteKey("provider1");
        String key = manager.getKey("provider1");
        assertNull("Deleted key should return null", key);
    }

    @Test
    public void testDeleteKey_notExists() {
        // Should not throw
        manager.deleteKey("non-existent-provider");
    }

    @Test
    public void testDeleteKey_nullProviderId() {
        // Should not throw
        manager.deleteKey(null);
    }

    // =====================================================================
    // Multiple Providers Tests
    // =====================================================================

    @Test
    public void testMultipleProviders_independent() {
        manager.saveKey("provider1", "key1");
        manager.saveKey("provider2", "key2");
        manager.saveKey("provider3", "key3");

        assertEquals("Provider 1 key", "key1", manager.getKey("provider1"));
        assertEquals("Provider 2 key", "key2", manager.getKey("provider2"));
        assertEquals("Provider 3 key", "key3", manager.getKey("provider3"));
    }

    @Test
    public void testMultipleProviders_deleteOne() {
        manager.saveKey("provider1", "key1");
        manager.saveKey("provider2", "key2");

        manager.deleteKey("provider1");

        assertNull("Provider 1 should be deleted", manager.getKey("provider1"));
        assertEquals("Provider 2 should remain", "key2", manager.getKey("provider2"));
    }

    @Test
    public void testMultipleProviders_overwriteOneDoesNotAffectOthers() {
        manager.saveKey("provider1", "key1");
        manager.saveKey("provider2", "key2");

        manager.saveKey("provider1", "new-key1");

        assertEquals("Provider 1 should be overwritten", "new-key1", manager.getKey("provider1"));
        assertEquals("Provider 2 should remain unchanged", "key2", manager.getKey("provider2"));
    }

    // =====================================================================
    // Singleton Tests
    // =====================================================================

    @Test
    public void testSingletonInstance() {
        AIKeyManager manager2 = AIKeyManager.getInstance(context);
        assertSame("getInstance should return same instance", manager, manager2);
    }

    @Test
    public void testSingleton_persistsData() throws Exception {
        manager.saveKey("provider1", "persistent-key");

        // Reset singleton and get new instance (same stub injection pattern)
        TestUtils.resetSingleton(AIKeyManager.class);
        AIKeyManager newManager = createStubKeyManager();

        assertEquals("Data should persist across singleton resets via SharedPreferences",
                "persistent-key", newManager.getKey("provider1"));
    }

    // =====================================================================
    // Edge Cases
    // =====================================================================

    @Test
    public void testSaveKey_specialCharacters() {
        String specialKey = "sk-test-key-with-special-chars!@#$%^&*()_+-=[]{}|;':\",./<>?";
        manager.saveKey("provider1", specialKey);
        assertEquals("Should handle special characters", specialKey, manager.getKey("provider1"));
    }

    @Test
    public void testSaveKey_unicodeCharacters() {
        String unicodeKey = "sk-test-key-中文-テスト-한국어";
        manager.saveKey("provider1", unicodeKey);
        assertEquals("Should handle unicode characters", unicodeKey, manager.getKey("provider1"));
    }

    @Test
    public void testSaveKey_longKey() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 1000; i++) {
            sb.append("a");
        }
        String longKey = sb.toString();
        manager.saveKey("provider1", longKey);
        assertEquals("Should handle long keys", longKey, manager.getKey("provider1"));
    }

    @Test
    public void testSaveKey_emptyProviderId() {
        manager.saveKey("", "some-key");
        // Empty string is a valid key in SharedPreferences
        String key = manager.getKey("");
        assertEquals("Should handle empty provider ID", "some-key", key);
    }

    @Test
    public void testSaveKey_whitespaceKey() {
        manager.saveKey("provider1", "   ");
        String key = manager.getKey("provider1");
        assertEquals("Whitespace-only key should be stored as-is", "   ", key);
    }

    @Test
    public void testHasKey_whitespaceKey() {
        manager.saveKey("provider1", "   ");
        assertTrue("Whitespace-only key should be considered present", manager.hasKey("provider1"));
    }

    @Test
    public void testSaveKey_rapidOverwrite() {
        for (int i = 0; i < 50; i++) {
            manager.saveKey("provider1", "key-" + i);
        }
        assertEquals("Should have the last overwritten value", "key-49", manager.getKey("provider1"));
    }

    @Test
    public void testDeleteKey_idempotent() {
        manager.saveKey("provider1", "some-key");
        manager.deleteKey("provider1");
        manager.deleteKey("provider1");
        manager.deleteKey("provider1");
        assertNull("Multiple deletes should not cause issues", manager.getKey("provider1"));
        assertFalse("hasKey should return false", manager.hasKey("provider1"));
    }
}
