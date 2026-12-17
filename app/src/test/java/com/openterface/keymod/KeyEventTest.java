package com.openterface.keymod;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Unit tests for MacrosManager.KeyEvent
 * Phase 1: action field, backward compatibility, helper methods
 */
public class KeyEventTest {

    @Test
    public void keyEvent_defaultConstructor_allFieldsDefault() {
        MacrosManager.KeyEvent event = new MacrosManager.KeyEvent();

        assertEquals("keyCode defaults to 0", 0, event.keyCode);
        assertEquals("modifiers defaults to 0", 0, event.modifiers);
        assertEquals("timestamp defaults to 0", 0, event.timestamp);
        assertNull("action defaults to null", event.action);
    }

    @Test
    public void keyEvent_legacyConstructor_actionIsTap() {
        // Legacy constructor for backward compatibility
        MacrosManager.KeyEvent event = new MacrosManager.KeyEvent(4, 1, 100);

        assertEquals("keyCode set correctly", 4, event.keyCode);
        assertEquals("modifiers set correctly", 1, event.modifiers);
        assertEquals("timestamp set correctly", 100, event.timestamp);
        assertEquals("action defaults to tap for backward compatibility", "tap", event.action);
    }

    @Test
    public void keyEvent_newConstructor_actionSetExplicitly() {
        MacrosManager.KeyEvent event = new MacrosManager.KeyEvent(4, 1, 100, "down");

        assertEquals("keyCode set correctly", 4, event.keyCode);
        assertEquals("modifiers set correctly", 1, event.modifiers);
        assertEquals("timestamp set correctly", 100, event.timestamp);
        assertEquals("action set correctly", "down", event.action);
    }

    @Test
    public void keyEvent_isDown_trueForDownAction() {
        MacrosManager.KeyEvent event = new MacrosManager.KeyEvent(4, 0, 0, "down");
        assertTrue("isDown should return true for 'down' action", event.isDown());
    }

    @Test
    public void keyEvent_isDown_falseForOtherActions() {
        MacrosManager.KeyEvent tapEvent = new MacrosManager.KeyEvent(4, 0, 0, "tap");
        assertFalse("isDown should return false for 'tap' action", tapEvent.isDown());

        MacrosManager.KeyEvent upEvent = new MacrosManager.KeyEvent(4, 0, 0, "up");
        assertFalse("isDown should return false for 'up' action", upEvent.isDown());

        MacrosManager.KeyEvent nullEvent = new MacrosManager.KeyEvent();
        nullEvent.action = null;
        assertFalse("isDown should return false for null action", nullEvent.isDown());
    }

    @Test
    public void keyEvent_isUp_trueForUpAction() {
        MacrosManager.KeyEvent event = new MacrosManager.KeyEvent(4, 0, 0, "up");
        assertTrue("isUp should return true for 'up' action", event.isUp());
    }

    @Test
    public void keyEvent_isUp_falseForOtherActions() {
        MacrosManager.KeyEvent tapEvent = new MacrosManager.KeyEvent(4, 0, 0, "tap");
        assertFalse("isUp should return false for 'tap' action", tapEvent.isUp());

        MacrosManager.KeyEvent downEvent = new MacrosManager.KeyEvent(4, 0, 0, "down");
        assertFalse("isUp should return false for 'down' action", downEvent.isUp());
    }

    @Test
    public void keyEvent_isTap_trueForTapOrNull() {
        MacrosManager.KeyEvent tapEvent = new MacrosManager.KeyEvent(4, 0, 0, "tap");
        assertTrue("isTap should return true for 'tap' action", tapEvent.isTap());

        MacrosManager.KeyEvent nullEvent = new MacrosManager.KeyEvent();
        nullEvent.action = null;
        assertTrue("isTap should return true for null action", nullEvent.isTap());

        // Legacy constructor sets action to "tap"
        MacrosManager.KeyEvent legacyEvent = new MacrosManager.KeyEvent(4, 0, 0);
        assertTrue("isTap should return true for legacy constructor", legacyEvent.isTap());
    }

    @Test
    public void keyEvent_isTap_falseForDownOrUp() {
        MacrosManager.KeyEvent downEvent = new MacrosManager.KeyEvent(4, 0, 0, "down");
        assertFalse("isTap should return false for 'down' action", downEvent.isTap());

        MacrosManager.KeyEvent upEvent = new MacrosManager.KeyEvent(4, 0, 0, "up");
        assertFalse("isTap should return false for 'up' action", upEvent.isTap());
    }

    @Test
    public void keyEvent_withModifiers_correctBitmask() {
        // Test modifier bitmask: Ctrl=1, Shift=2, Alt=4, Cmd=8
        int ctrlShift = 1 | 2;  // 3
        MacrosManager.KeyEvent event = new MacrosManager.KeyEvent(4, ctrlShift, 0, "down");

        assertEquals("Modifier bitmask correct", 3, event.modifiers);
        assertTrue("Has Ctrl", (event.modifiers & 1) != 0);
        assertTrue("Has Shift", (event.modifiers & 2) != 0);
        assertFalse("No Alt", (event.modifiers & 4) != 0);
    }

    @Test
    public void keyEvent_serialization_compatibilityWithGson() {
        // Test that KeyEvent can be serialized/deserialized with Gson
        // This is important for macro persistence
        com.google.gson.Gson gson = new com.google.gson.Gson();

        MacrosManager.KeyEvent original = new MacrosManager.KeyEvent(4, 1, 100, "down");
        String json = gson.toJson(original);
        MacrosManager.KeyEvent deserialized = gson.fromJson(json, MacrosManager.KeyEvent.class);

        assertEquals("keyCode preserved", original.keyCode, deserialized.keyCode);
        assertEquals("modifiers preserved", original.modifiers, deserialized.modifiers);
        assertEquals("timestamp preserved", original.timestamp, deserialized.timestamp);
        assertEquals("action preserved", original.action, deserialized.action);
    }

    @Test
    public void keyEvent_legacyJsonDeserialization_actionDefaultsToNull() {
        // Simulate loading old macro data that doesn't have "action" field
        String legacyJson = "{\"keyCode\":4,\"modifiers\":1,\"timestamp\":100}";
        com.google.gson.Gson gson = new com.google.gson.Gson();

        MacrosManager.KeyEvent deserialized = gson.fromJson(legacyJson, MacrosManager.KeyEvent.class);

        assertEquals("keyCode loaded", 4, deserialized.keyCode);
        assertEquals("modifiers loaded", 1, deserialized.modifiers);
        assertEquals("timestamp loaded", 100, deserialized.timestamp);
        // action is null for old data (not "tap")
        assertNull("action is null for legacy data", deserialized.action);
        // But isTap() should still return true
        assertTrue("isTap returns true for null action", deserialized.isTap());
    }

    @Test
    public void keyEvent_variousKeyCodes_allPreserved() {
        // Test various HID key codes
        int[] keyCodes = {4, 5, 6, 7, 8, 22, 24, 40, 44};  // a, b, c, d, e, s, u, Enter, Space

        for (int code : keyCodes) {
            MacrosManager.KeyEvent event = new MacrosManager.KeyEvent(code, 0, 0, "down");
            assertEquals("Key code " + code + " preserved", code, event.keyCode);
        }
    }

    @Test
    public void keyEvent_timestampPrecision_millisecondsPreserved() {
        // Test that millisecond precision is maintained
        long[] timestamps = {0, 1, 16, 100, 1000, 12345, 999999};

        for (long ts : timestamps) {
            MacrosManager.KeyEvent event = new MacrosManager.KeyEvent(4, 0, ts, "down");
            assertEquals("Timestamp " + ts + " preserved", ts, event.timestamp);
        }
    }
}
