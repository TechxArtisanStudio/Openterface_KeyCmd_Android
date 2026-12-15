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
 *   <li>Scroll speed multiplier</li>
 * </ul>
 */
public class ExternalInputSettings {

    private static final String PREFS_NAME = "ExternalInputPrefs";
    private static final String KEY_KEYBOARD_ENABLED = "external_keyboard_enabled";
    private static final String KEY_MOUSE_ENABLED = "external_mouse_enabled";
    private static final String KEY_MOUSE_SENSITIVITY = "mouse_sensitivity";
    private static final String KEY_SCROLL_SPEED = "scroll_speed";

    private static final boolean DEFAULT_KEYBOARD_ENABLED = true;
    private static final boolean DEFAULT_MOUSE_ENABLED = true;
    private static final float DEFAULT_MOUSE_SENSITIVITY = 1.0f;  // 1:1 with the mouse's own counts
    private static final float DEFAULT_SCROLL_SPEED = 1.0f;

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
     * Scroll speed multiplier (0.1 - 5.0).
     */
    public float getScrollSpeed() {
        return prefs.getFloat(KEY_SCROLL_SPEED, DEFAULT_SCROLL_SPEED);
    }

    public void setScrollSpeed(float speed) {
        float clamped = Math.max(0.1f, Math.min(5.0f, speed));
        prefs.edit().putFloat(KEY_SCROLL_SPEED, clamped).apply();
    }
}
