package com.openterface.keymod;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * SharedPreferences wrapper for external input device settings.
 *
 * <p>Stores user preferences for:
 * <ul>
 *   <li>Enable/disable external keyboard forwarding</li>
 *   <li>Enable/disable external mouse forwarding</li>
 *   <li>Mouse sensitivity (for USB mouse delta scaling)</li>
 *   <li>Mouse acceleration curve on/off (linear 1:1 vs. boosted fast flicks)</li>
 *   <li>Scroll speed multiplier</li>
 *   <li>Edge-stuck vibration hint and its sensitivity</li>
 * </ul>
 */
public class ExternalInputSettings {

    private static final String PREFS_NAME = "ExternalInputPrefs";
    private static final String KEY_KEYBOARD_ENABLED = "external_keyboard_enabled";
    private static final String KEY_MOUSE_ENABLED = "external_mouse_enabled";
    private static final String KEY_MOUSE_SENSITIVITY = "mouse_sensitivity";
    private static final String KEY_MOUSE_ACCELERATION_ENABLED = "mouse_acceleration_enabled";
    private static final String KEY_SCROLL_SPEED = "scroll_speed";
    private static final String KEY_EDGE_HINT_ENABLED = "external_edge_hint_enabled";
    private static final String KEY_EDGE_HINT_SENSITIVITY = "external_edge_hint_sensitivity";

    /** Edge hint sensitivity levels; higher catches an edge push sooner. */
    public static final int EDGE_HINT_LOW = 0;
    public static final int EDGE_HINT_MEDIUM = 1;
    public static final int EDGE_HINT_HIGH = 2;

    private static final boolean DEFAULT_KEYBOARD_ENABLED = true;
    private static final boolean DEFAULT_MOUSE_ENABLED = true;
    private static final float DEFAULT_MOUSE_SENSITIVITY = 1.0f;  // 1:1 with the mouse's own counts
    private static final boolean DEFAULT_MOUSE_ACCELERATION_ENABLED = true;
    private static final float DEFAULT_SCROLL_SPEED = 1.0f;
    private static final boolean DEFAULT_EDGE_HINT_ENABLED = true;
    private static final int DEFAULT_EDGE_HINT_SENSITIVITY = EDGE_HINT_MEDIUM;

    /** Edge-push thresholds in post-gain HID counts. */
    private static final float EDGE_PUSH_COUNTS_LOW = 2200f;
    private static final float EDGE_PUSH_COUNTS_MEDIUM = 1500f;
    private static final float EDGE_PUSH_COUNTS_HIGH = 1000f;

    private final SharedPreferences prefs;

    public ExternalInputSettings(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /**
     * Whether external keyboard input should be forwarded to the target.
     */
    public boolean isKeyboardEnabled() {
        return prefs.getBoolean(KEY_KEYBOARD_ENABLED, DEFAULT_KEYBOARD_ENABLED);
    }

    public void setKeyboardEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_KEYBOARD_ENABLED, enabled).apply();
    }

    /**
     * Whether external mouse input should be forwarded to the target.
     */
    public boolean isMouseEnabled() {
        return prefs.getBoolean(KEY_MOUSE_ENABLED, DEFAULT_MOUSE_ENABLED);
    }

    public void setMouseEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_MOUSE_ENABLED, enabled).apply();
    }

    /**
     * Mouse sensitivity multiplier (0.1 - 5.0).
     */
    public float getMouseSensitivity() {
        return prefs.getFloat(KEY_MOUSE_SENSITIVITY, DEFAULT_MOUSE_SENSITIVITY);
    }

    public void setMouseSensitivity(float sensitivity) {
        float clamped = Math.max(0.1f, Math.min(5.0f, sensitivity));
        prefs.edit().putFloat(KEY_MOUSE_SENSITIVITY, clamped).apply();
    }

    /**
     * Whether the fast-flick acceleration curve is applied on top of the sensitivity.
     * Off means strictly linear: every count delivered equals the raw delta times sensitivity.
     */
    public boolean isMouseAccelerationEnabled() {
        return prefs.getBoolean(KEY_MOUSE_ACCELERATION_ENABLED, DEFAULT_MOUSE_ACCELERATION_ENABLED);
    }

    public void setMouseAccelerationEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_MOUSE_ACCELERATION_ENABLED, enabled).apply();
    }

    /**
     * Scroll speed multiplier (0.1 - 5.0).
     */
    public float getScrollSpeed() {
        return prefs.getFloat(KEY_SCROLL_SPEED, DEFAULT_SCROLL_SPEED);
    }

    public void setScrollSpeed(float speed) {
        float clamped = Math.max(0.1f, Math.min(5.0f, speed));
        prefs.edit().putFloat(KEY_SCROLL_SPEED, clamped).apply();
    }

    /**
     * Whether the vibration hint fires when the forwarded cursor is pushed against a screen edge.
     */
    public boolean isEdgeHintEnabled() {
        return prefs.getBoolean(KEY_EDGE_HINT_ENABLED, DEFAULT_EDGE_HINT_ENABLED);
    }

    public void setEdgeHintEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_EDGE_HINT_ENABLED, enabled).apply();
    }

    /**
     * Edge hint sensitivity: {@link #EDGE_HINT_LOW}, {@link #EDGE_HINT_MEDIUM} or
     * {@link #EDGE_HINT_HIGH}.
     */
    public int getEdgeHintSensitivity() {
        int value = prefs.getInt(KEY_EDGE_HINT_SENSITIVITY, DEFAULT_EDGE_HINT_SENSITIVITY);
        return Math.max(EDGE_HINT_LOW, Math.min(EDGE_HINT_HIGH, value));
    }

    public void setEdgeHintSensitivity(int sensitivity) {
        int clamped = Math.max(EDGE_HINT_LOW, Math.min(EDGE_HINT_HIGH, sensitivity));
        prefs.edit().putInt(KEY_EDGE_HINT_SENSITIVITY, clamped).apply();
    }

    /**
     * Same-direction travel (post-gain HID counts) needed to trip the edge hint at the current
     * sensitivity. Lower is easier to trigger.
     */
    public float getEdgePushCounts() {
        switch (getEdgeHintSensitivity()) {
            case EDGE_HINT_LOW:
                return EDGE_PUSH_COUNTS_LOW;
            case EDGE_HINT_HIGH:
                return EDGE_PUSH_COUNTS_HIGH;
            default:
                return EDGE_PUSH_COUNTS_MEDIUM;
        }
    }
}
