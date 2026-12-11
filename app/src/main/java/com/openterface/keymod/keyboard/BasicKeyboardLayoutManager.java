package com.openterface.keymod.keyboard;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages the current keyboard layout for KM Basic, including persistence to SharedPreferences
 * and notification of layout changes to listeners.
 * <p>
 * This is a singleton that ensures consistent layout state across the application.
 */
public class BasicKeyboardLayoutManager {

    // Singleton instance
    private static BasicKeyboardLayoutManager INSTANCE;

    // Current layout
    private BasicKeyboardLayout currentLayout;

    // SharedPreferences for persistence
    private final SharedPreferences prefs;

    // Listeners for layout changes (thread-safe)
    private final List<OnLayoutChangedListener> listeners = new CopyOnWriteArrayList<>();

    // Preference key for storing the layout
    private static final String PREF_KEY_LAYOUT = "km_basic_keyboard_layout";

    /**
     * Private constructor to prevent instantiation from outside.
     * @param context The application context
     */
    private BasicKeyboardLayoutManager(@NonNull Context context) {
        this.prefs = PreferenceManager.getDefaultSharedPreferences(context);
        // Load the saved layout or default to US_QWERTY
        String layoutName = prefs.getString(PREF_KEY_LAYOUT, BasicKeyboardLayout.US_QWERTY.name());
        try {
            this.currentLayout = BasicKeyboardLayout.valueOf(layoutName);
        } catch (IllegalArgumentException e) {
            // If the saved layout is invalid, default to US_QWERTY
            this.currentLayout = BasicKeyboardLayout.US_QWERTY;
        }
    }

    /**
     * Get the singleton instance of BasicKeyboardLayoutManager.
     * @param context The application context
     * @return The singleton instance
     */
    @NonNull
    public static BasicKeyboardLayoutManager get(@NonNull Context context) {
        if (INSTANCE == null) {
            synchronized (BasicKeyboardLayoutManager.class) {
                if (INSTANCE == null) {
                    INSTANCE = new BasicKeyboardLayoutManager(context.getApplicationContext());
                }
            }
        }
        return INSTANCE;
    }

    /**
     * Get the current keyboard layout.
     * @return The current keyboard layout
     */
    @NonNull
    public BasicKeyboardLayout getCurrentLayout() {
        return currentLayout;
    }

    /**
     * Set a new keyboard layout.
     * <p>
     * This method persists the layout to SharedPreferences and notifies all registered listeners.
     * @param layout The new keyboard layout to set
     */
    public void setLayout(@NonNull BasicKeyboardLayout layout) {
        if (this.currentLayout != layout) {
            this.currentLayout = layout;
            // Persist the layout
            prefs.edit().putString(PREF_KEY_LAYOUT, layout.name()).apply();
            // Notify listeners
            notifyLayoutChanged(layout);
        }
    }

    /**
     * Add a listener for layout changes.
     * @param listener The listener to add
     */
    public void addLayoutChangedListener(@NonNull OnLayoutChangedListener listener) {
        listeners.add(listener);
    }

    /**
     * Remove a listener for layout changes.
     * @param listener The listener to remove
     */
    public void removeLayoutChangedListener(@NonNull OnLayoutChangedListener listener) {
        listeners.remove(listener);
    }

    /**
     * Remove all listeners for layout changes.
     */
    public void clearAllLayoutChangedListeners() {
        listeners.clear();
    }

    /**
     * Notify all registered listeners that the layout has changed.
     * @param newLayout The new layout that was set
     */
    private void notifyLayoutChanged(@NonNull BasicKeyboardLayout newLayout) {
        for (OnLayoutChangedListener listener : listeners) {
            try {
                listener.onLayoutChanged(newLayout);
            } catch (Exception e) {
                // Prevent single listener failure from affecting other listeners
                android.util.Log.e("BasicKeyboardLayoutManager", "Error notifying layout change listener", e);
            }
        }
    }

    /**
     * Interface for layout change listeners.
     */
    public interface OnLayoutChangedListener {
        /**
         * Called when the keyboard layout has changed.
         * @param newLayout The new layout that was set
         */
        void onLayoutChanged(@NonNull BasicKeyboardLayout newLayout);
    }
}