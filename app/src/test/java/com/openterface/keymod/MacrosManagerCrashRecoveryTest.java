package com.openterface.keymod;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Unit tests for MacrosManager crash recovery and migration.
 *
 * Tests cover:
 * - recoverFromCrash() resets stale isRecording/isPlaying flags
 * - loadMacros() handles corrupted JSON gracefully
 * - migrateMacro() handles old schema versions (0, 1 → 2)
 * - saveMacros() handles serialization errors
 * - Validation of macro data during load/import
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class MacrosManagerCrashRecoveryTest {

    private Context context;
    private SharedPreferences prefs;
    private Gson gson;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication().getApplicationContext();
        prefs = context.getSharedPreferences("MacrosPrefs", Context.MODE_PRIVATE);
        gson = new Gson();
        // Clear preferences before each test
        prefs.edit().clear().apply();
    }

    /**
     * Test that recoverFromCrash resets stale isRecording flag.
     * Simulates app crash during recording.
     */
    @Test
    public void recoverFromCrash_staleRecordingFlag_reset() {
        // Simulate crash during recording
        prefs.edit().putBoolean("is_recording", true).apply();
        prefs.edit().putBoolean("is_playing", false).apply();

        // Create MacrosManager - should recover from crash
        MacrosManager manager = new MacrosManager(context);

        // Verify flags are reset
        assertFalse("isRecording should be reset after crash recovery", manager.isRecording());
        assertFalse("isPlaying should be false", manager.isPlaying());

        // Verify preferences are cleared
        assertFalse("is_recording preference should be cleared",
                prefs.getBoolean("is_recording", false));
    }

    /**
     * Test that recoverFromCrash resets stale isPlaying flag.
     * Simulates app crash during playback.
     */
    @Test
    public void recoverFromCrash_stalePlayingFlag_reset() {
        // Simulate crash during playback
        prefs.edit().putBoolean("is_recording", false).apply();
        prefs.edit().putBoolean("is_playing", true).apply();

        // Create MacrosManager - should recover from crash
        MacrosManager manager = new MacrosManager(context);

        // Verify flags are reset
        assertFalse("isRecording should be false", manager.isRecording());
        assertFalse("isPlaying should be reset after crash recovery", manager.isPlaying());

        // Verify preferences are cleared
        assertFalse("is_playing preference should be cleared",
                prefs.getBoolean("is_playing", false));
    }

    /**
     * Test that recoverFromCrash resets both flags if both are stale.
     */
    @Test
    public void recoverFromCrash_bothFlagsStale_reset() {
        // Simulate crash with both flags set
        prefs.edit().putBoolean("is_recording", true).apply();
        prefs.edit().putBoolean("is_playing", true).apply();

        // Create MacrosManager - should recover from crash
        MacrosManager manager = new MacrosManager(context);

        // Verify both flags are reset
        assertFalse("isRecording should be reset", manager.isRecording());
        assertFalse("isPlaying should be reset", manager.isPlaying());
    }

    /**
     * Test that recoverFromCrash doesn't affect normal state.
     * If flags are already false, they should remain false.
     */
    @Test
    public void recoverFromCrash_normalState_unchanged() {
        // Normal state: both flags false
        prefs.edit().putBoolean("is_recording", false).apply();
        prefs.edit().putBoolean("is_playing", false).apply();

        // Create MacrosManager
        MacrosManager manager = new MacrosManager(context);

        // Verify flags remain false
        assertFalse("isRecording should remain false", manager.isRecording());
        assertFalse("isPlaying should remain false", manager.isPlaying());
    }

    /**
     * Test that loadMacros handles corrupted JSON gracefully.
     */
    @Test
    public void loadMacros_corruptedJson_returnsEmptyList() {
        // Write corrupted JSON to preferences
        prefs.edit().putString("macros_list", "{invalid json}}}").apply();

        // Create MacrosManager - should handle corruption gracefully
        MacrosManager manager = new MacrosManager(context);

        // Verify empty list is returned (no crash)
        List<MacrosManager.Macro> macros = manager.getAllMacros();
        assertNotNull("Should return non-null list", macros);
        assertTrue("Should return empty list for corrupted JSON", macros.isEmpty());
    }

    /**
     * Test that loadMacros handles null JSON gracefully.
     */
    @Test
    public void loadMacros_nullJson_returnsEmptyList() {
        // No macros saved yet (null)
        MacrosManager manager = new MacrosManager(context);

        List<MacrosManager.Macro> macros = manager.getAllMacros();
        assertNotNull("Should return non-null list", macros);
        assertTrue("Should return empty list when no macros saved", macros.isEmpty());
    }

    /**
     * Test that loadMacros handles Gson returning null.
     */
    @Test
    public void loadMacros_gsonReturnsNull_returnsEmptyList() {
        // Write "null" to preferences (Gson will return null)
        prefs.edit().putString("macros_list", "null").apply();

        MacrosManager manager = new MacrosManager(context);

        List<MacrosManager.Macro> macros = manager.getAllMacros();
        assertNotNull("Should return non-null list", macros);
        assertTrue("Should return empty list when Gson returns null", macros.isEmpty());
    }

    /**
     * Test that loadMacros skips invalid macros (null or missing keyEvents).
     */
    @Test
    public void loadMacros_invalidMacros_skipped() {
        // Create JSON with one valid and one invalid macro
        List<MacrosManager.Macro> macros = new ArrayList<>();

        // Valid macro
        MacrosManager.Macro valid = new MacrosManager.Macro();
        valid.id = 1;
        valid.name = "Valid";
        valid.keyEvents = new ArrayList<>();
        valid.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0, "tap"));
        macros.add(valid);

        // Invalid macro (null keyEvents) - we'll simulate this with JSON manipulation
        String json = gson.toJson(macros);
        // Manually add an invalid macro to JSON
        json = json.replace("]", ",{\"id\":2,\"name\":\"Invalid\",\"keyEvents\":null}]");

        prefs.edit().putString("macros_list", json).apply();

        MacrosManager manager = new MacrosManager(context);

        List<MacrosManager.Macro> loaded = manager.getAllMacros();
        assertEquals("Should load only valid macro", 1, loaded.size());
        assertEquals("Should load valid macro", "Valid", loaded.get(0).name);
    }


    /**
     * Test migration from schema version 1 to version 2.
     */
    @Test
    public void migrateMacro_schemaVersion1_migratedTo2() {
        // Create macro with schemaVersion 1
        MacrosManager.Macro macro = new MacrosManager.Macro();
        macro.id = 1;
        macro.name = "Version 1";
        macro.schemaVersion = 1;
        macro.keyEvents = new ArrayList<>();
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0, "tap"));

        List<MacrosManager.Macro> macros = new ArrayList<>();
        macros.add(macro);

        prefs.edit().putString("macros_list", gson.toJson(macros)).apply();

        MacrosManager manager = new MacrosManager(context);

        List<MacrosManager.Macro> loaded = manager.getAllMacros();
        assertEquals("Should load macro", 1, loaded.size());
        assertEquals("Schema version should be migrated to 2", 2, loaded.get(0).schemaVersion);
    }

    /**
     * Test that macros at current schema version (2) are not migrated.
     */
    @Test
    public void migrateMacro_schemaVersion2_notMigrated() {
        // Create macro at current schema version
        MacrosManager.Macro macro = new MacrosManager.Macro();
        macro.id = 1;
        macro.name = "Current Version";
        macro.schemaVersion = 2;
        macro.keyEvents = new ArrayList<>();
        macro.keyEvents.add(new MacrosManager.KeyEvent(4, 0, 0, "down"));

        List<MacrosManager.Macro> macros = new ArrayList<>();
        macros.add(macro);

        prefs.edit().putString("macros_list", gson.toJson(macros)).apply();

        MacrosManager manager = new MacrosManager(context);

        List<MacrosManager.Macro> loaded = manager.getAllMacros();
        assertEquals("Should load macro", 1, loaded.size());
        assertEquals("Schema version should remain 2", 2, loaded.get(0).schemaVersion);
        assertEquals("Action should remain 'down'", "down", loaded.get(0).keyEvents.get(0).action);
    }

    /**
     * Test that overlap fields default to 0 for migrated macros.
     */
    @Test
    public void migrateMacro_overlapFields_defaultToZero() {
        // Create old macro without overlap fields
        String legacyJson = "[{\"id\":1,\"name\":\"Old\",\"intervalMs\":100," +
                "\"keyEvents\":[{\"keyCode\":4,\"modifiers\":0,\"timestamp\":0,\"action\":\"tap\"}]}]";

        prefs.edit().putString("macros_list", legacyJson).apply();

        MacrosManager manager = new MacrosManager(context);

        List<MacrosManager.Macro> macros = manager.getAllMacros();
        assertEquals("Should load macro", 1, macros.size());

        MacrosManager.Macro macro = macros.get(0);
        assertEquals("overlapFrames should default to 0", 0, macro.overlapFrames);
        assertEquals("holdAfterNextDownFrames should default to 0", 0, macro.holdAfterNextDownFrames);
        assertEquals("gapFrames should default to 0", 0, macro.gapFrames);
    }

    /**
     * Test that saveMacros handles serialization errors gracefully.
     * This is hard to test directly, but we can verify save/load cycle works.
     */
    @Test
    public void saveMacros_andLoad_success() {
        MacrosManager manager = new MacrosManager(context);

        // Record and save a macro
        manager.startRecording("Test Macro");
        manager.recordKeyEvent(4, 0);  // 'a'
        manager.recordKeyEvent(5, 0);  // 'b'
        manager.stopRecording();

        // Create new manager instance to load from preferences
        MacrosManager manager2 = new MacrosManager(context);

        List<MacrosManager.Macro> macros = manager2.getAllMacros();
        assertEquals("Should load saved macro", 1, macros.size());
        assertEquals("Macro name should match", "Test Macro", macros.get(0).name);
        assertEquals("Should have 2 key events", 2, macros.get(0).keyEvents.size());
    }

    /**
     * Test that clearAllMacros works correctly.
     */
    @Test
    public void clearAllMacros_emptiesList() {
        MacrosManager manager = new MacrosManager(context);

        // Add some macros
        manager.startRecording("Macro 1");
        manager.recordKeyEvent(4, 0);
        manager.stopRecording();

        manager.startRecording("Macro 2");
        manager.recordKeyEvent(5, 0);
        manager.stopRecording();

        assertEquals("Should have 2 macros", 2, manager.getAllMacros().size());

        // Clear all
        manager.clearAllMacros();

        assertEquals("Should have 0 macros after clear", 0, manager.getAllMacros().size());
    }

    /**
     * Test that multiple crash recoveries don't cause issues.
     */
    @Test
    public void recoverFromCrash_multipleTimes_noIssue() {
        // Simulate multiple crashes
        for (int i = 0; i < 3; i++) {
            prefs.edit().putBoolean("is_recording", true).apply();
            prefs.edit().putBoolean("is_playing", true).apply();

            MacrosManager manager = new MacrosManager(context);

            assertFalse("isRecording should be reset on iteration " + i, manager.isRecording());
            assertFalse("isPlaying should be reset on iteration " + i, manager.isPlaying());
        }
    }
}
