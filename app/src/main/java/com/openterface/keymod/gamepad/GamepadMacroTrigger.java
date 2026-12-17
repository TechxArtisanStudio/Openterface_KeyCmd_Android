package com.openterface.keymod.gamepad;

import android.util.Log;

import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.MacrosManager;
import com.openterface.keymod.gamepad.GamepadLayoutPresetDocument.GamepadModule;

/**
 * Phase 3: Handles macro triggering from gamepad modules.
 *
 * When a MACRO module is pressed in gamepad mode, this class:
 * 1. Looks up the macro by ID from MacrosManager
 * 2. Triggers playback via the connection manager
 * 3. Supports different trigger modes: tap, long press, combination
 *
 * The macro output uses the same HID keyboard report path as regular gamepad buttons,
 * ensuring compatibility with games that expect keyboard input.
 */
public class GamepadMacroTrigger {

    private static final String TAG = "GamepadMacroTrigger";

    /** Default long press threshold in milliseconds. */
    private static final long LONG_PRESS_THRESHOLD_MS = 500;

    private final MacrosManager macrosManager;
    private final ConnectionManager connectionManager;

    /** Track pressed state for combo detection. */
    private int comboKeyHeld = -1;
    private long comboKeyHeldSince = 0;

    /** Track long press state. */
    private long modulePressStartTime = 0;
    private String currentModuleId = null;

    public GamepadMacroTrigger(MacrosManager macrosManager, ConnectionManager connectionManager) {
        this.macrosManager = macrosManager;
        this.connectionManager = connectionManager;
    }

    /**
     * Called when a MACRO module is pressed down.
     *
     * @param module The macro module that was pressed
     * @param currentTimeMs Current system time in milliseconds
     */
    public void onModuleDown(GamepadModule module, long currentTimeMs) {
        if (module == null || module.macroId == null) {
            Log.w(TAG, "Macro module pressed with null macroId");
            return;
        }

        currentModuleId = module.id;
        modulePressStartTime = currentTimeMs;

        String triggerMode = module.macroTriggerMode != null ? module.macroTriggerMode : "tap";

        switch (triggerMode) {
            case "tap":
                // Trigger immediately on press
                triggerMacro(module.macroId);
                break;

            case "long":
                // Wait for long press threshold before triggering
                // Actual check happens in onModuleUp
                break;

            case "combo":
                // Check if combo key is held
                if (module.macroComboKey != null && comboKeyHeld == module.macroComboKey) {
                    triggerMacro(module.macroId);
                }
                // Otherwise, do nothing (combo not satisfied)
                break;

            default:
                Log.w(TAG, "Unknown trigger mode: " + triggerMode);
                break;
        }
    }

    /**
     * Called when a MACRO module is released.
     *
     * @param module The macro module that was released
     * @param currentTimeMs Current system time in milliseconds
     */
    public void onModuleUp(GamepadModule module, long currentTimeMs) {
        if (module == null || module.macroId == null) {
            return;
        }

        String triggerMode = module.macroTriggerMode != null ? module.macroTriggerMode : "tap";

        if ("long".equals(triggerMode)) {
            long pressDuration = currentTimeMs - modulePressStartTime;
            if (pressDuration >= LONG_PRESS_THRESHOLD_MS && currentModuleId != null && currentModuleId.equals(module.id)) {
                triggerMacro(module.macroId);
            }
        }

        currentModuleId = null;
        modulePressStartTime = 0;
    }

    /**
     * Called when a regular (non-macro) key is pressed.
     * Used for combo trigger detection.
     *
     * @param hidKey The HID key code that was pressed
     * @param currentTimeMs Current system time in milliseconds
     */
    public void onRegularKeyDown(int hidKey, long currentTimeMs) {
        comboKeyHeld = hidKey;
        comboKeyHeldSince = currentTimeMs;
    }

    /**
     * Called when a regular (non-macro) key is released.
     *
     * @param hidKey The HID key code that was released
     * @param currentTimeMs Current system time in milliseconds
     */
    public void onRegularKeyUp(int hidKey, long currentTimeMs) {
        if (comboKeyHeld == hidKey) {
            comboKeyHeld = -1;
            comboKeyHeldSince = 0;
        }
    }

    /**
     * Trigger the macro with the given ID.
     *
     * @param macroId The ID of the macro to trigger
     */
    private void triggerMacro(long macroId) {
        MacrosManager.Macro macro = macrosManager.getMacroById(macroId);
        if (macro == null) {
            Log.w(TAG, "Macro not found: " + macroId);
            return;
        }

        if (macrosManager.isPlaying()) {
            Log.w(TAG, "Macro already playing, ignoring trigger for: " + macro.name);
            return;
        }

        Log.v(TAG, "Triggering macro from gamepad: " + macro.name + " (id=" + macroId + ")");
        macrosManager.playMacro(macro, connectionManager);
    }

    /**
     * Check if a module is a macro module.
     *
     * @param module The module to check
     * @return true if the module is a MACRO type
     */
    public static boolean isMacroModule(GamepadModule module) {
        return module != null && GamepadLayoutPresetConstants.MODULE_TYPE_MACRO.equals(module.type);
    }

    /**
     * Generate a unique ID for a new macro module.
     *
     * @param existingIds Set of existing module IDs
     * @return A unique macro module ID (e.g., "macro_1", "macro_2")
     */
    public static String generateMacroModuleId(java.util.Set<String> existingIds) {
        int counter = 1;
        while (existingIds.contains(GamepadLayoutPresetConstants.MACRO_MODULE_ID_PREFIX + counter)) {
            counter++;
        }
        return GamepadLayoutPresetConstants.MACRO_MODULE_ID_PREFIX + counter;
    }
}
