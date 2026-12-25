package com.openterface.keymod.overlay;

import android.content.Context;
import android.content.SharedPreferences;

import com.openterface.keymod.ConnectionManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Robolectric unit tests for floating overlay components.
 *
 * <p>These tests run on the JVM and do not require a real device.
 * They cover preference persistence, dot view state, and popup logic
 * that doesn't depend on actual window management.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FloatingOverlayUnitTest {

    private static final String PREFS_NAME = "OverlayPrefs";
    private static final String KEY_OVERLAY_ENABLED = "overlay_enabled";
    private static final String KEY_DOT_X = "dot_x";
    private static final String KEY_DOT_Y = "dot_y";
    private static final String KEY_DOT_MINIMIZED = "dot_minimized";

    private Context context;
    private SharedPreferences overlayPrefs;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication().getApplicationContext();
        overlayPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        overlayPrefs.edit().clear().apply();
    }

    @After
    public void tearDown() {
        overlayPrefs.edit().clear().apply();
    }

    // -----------------------------------------------------------------------
    // Preference API
    // -----------------------------------------------------------------------

    @Test
    public void isEnabled_defaultFalse() {
        assertFalse("Overlay should be disabled by default",
                FloatingOverlayService.isEnabled(context));
    }

    @Test
    public void setEnabled_true_persists() {
        FloatingOverlayService.setEnabled(context, true);
        assertTrue("isEnabled should return true after setEnabled(true)",
                FloatingOverlayService.isEnabled(context));
    }

    @Test
    public void setEnabled_false_clears() {
        FloatingOverlayService.setEnabled(context, true);
        assertTrue(FloatingOverlayService.isEnabled(context));

        FloatingOverlayService.setEnabled(context, false);
        assertFalse("isEnabled should return false after setEnabled(false)",
                FloatingOverlayService.isEnabled(context));
    }

    @Test
    public void setEnabled_directPrefWrite_isReadable() {
        overlayPrefs.edit().putBoolean(KEY_OVERLAY_ENABLED, true).apply();
        assertTrue("isEnabled should read from correct pref key",
                FloatingOverlayService.isEnabled(context));
    }

    @Test
    public void setEnabled_wrongKey_notReadable() {
        // Write to a different key — should not affect isEnabled
        overlayPrefs.edit().putBoolean("other_key", true).apply();
        assertFalse("isEnabled should not read from wrong key",
                FloatingOverlayService.isEnabled(context));
    }

    // -----------------------------------------------------------------------
    // FloatingDotView state
    // -----------------------------------------------------------------------

    @Test
    public void dotView_initialState() {
        FloatingDotView dotView = new FloatingDotView(context);
        assertNotNull("FloatingDotView should be created", dotView);
        assertFalse("Dot should not be minimized initially", dotView.isMinimized());
    }

    @Test
    public void dotView_setMinimized_true() {
        FloatingDotView dotView = new FloatingDotView(context);
        dotView.setMinimized(true);
        assertTrue("Dot should be minimized", dotView.isMinimized());
    }

    @Test
    public void dotView_setMinimized_toggle() {
        FloatingDotView dotView = new FloatingDotView(context);

        dotView.setMinimized(true);
        assertTrue(dotView.isMinimized());

        dotView.setMinimized(false);
        assertFalse(dotView.isMinimized());

        dotView.setMinimized(true);
        assertTrue(dotView.isMinimized());
    }

    @Test
    public void dotView_updateConnectionState_allStates() {
        FloatingDotView dotView = new FloatingDotView(context);

        // All states should not throw
        dotView.updateConnectionState(ConnectionManager.ConnectionState.CONNECTED);
        dotView.updateConnectionState(ConnectionManager.ConnectionState.CONNECTING);
        dotView.updateConnectionState(ConnectionManager.ConnectionState.DISCONNECTED);
        dotView.updateConnectionState(ConnectionManager.ConnectionState.ERROR);

        // Repeated same state should not throw
        dotView.updateConnectionState(ConnectionManager.ConnectionState.DISCONNECTED);
        dotView.updateConnectionState(ConnectionManager.ConnectionState.DISCONNECTED);
    }

    @Test
    public void dotView_setEventListener() {
        FloatingDotView dotView = new FloatingDotView(context);

        final boolean[] tapCalled = {false};
        final boolean[] longPressCalled = {false};
        final int[] movedX = {-1};

        FloatingDotView.OnDotEventListener listener = new FloatingDotView.OnDotEventListener() {
            @Override
            public void onDotTap() { tapCalled[0] = true; }
            @Override
            public void onDotLongPress() { longPressCalled[0] = true; }
            @Override
            public void onDotMoved(int x, int y) { movedX[0] = x; }
        };

        dotView.setDotEventListener(listener);
        // Listener is set — no crash means success
        assertNotNull("Listener should be set", listener);
    }

    @Test
    public void dotView_setEventListener_null() {
        FloatingDotView dotView = new FloatingDotView(context);
        // Setting null listener should not crash
        dotView.setDotEventListener(null);
    }

    // -----------------------------------------------------------------------
    // QuickActionPopup logic
    // -----------------------------------------------------------------------

    @Test
    public void quickActionPopup_initialState() {
        QuickActionPopup popup = new QuickActionPopup(context, new QuickActionPopup.OnActionListener() {
            @Override
            public void onOpenApp() {}
            @Override
            public void onToggleConnection() {}
            @Override
            public void onStopOverlay() {}
        });

        assertNotNull("QuickActionPopup should be created", popup);
        assertFalse("Popup should not be showing initially", popup.isShowing());
    }

    @Test
    public void quickActionPopup_dismissWhenNotShowing() {
        QuickActionPopup popup = new QuickActionPopup(context, new QuickActionPopup.OnActionListener() {
            @Override
            public void onOpenApp() {}
            @Override
            public void onToggleConnection() {}
            @Override
            public void onStopOverlay() {}
        });

        // Dismiss when not showing should not crash
        popup.dismiss();
        assertFalse(popup.isShowing());
    }

    // -----------------------------------------------------------------------
    // Position persistence
    // -----------------------------------------------------------------------

    @Test
    public void dotPosition_savedAndRestored() {
        // Simulate saving position
        overlayPrefs.edit()
                .putInt(KEY_DOT_X, 500)
                .putInt(KEY_DOT_Y, 800)
                .apply();

        assertEquals("Saved X position should be 500",
                500, overlayPrefs.getInt(KEY_DOT_X, -1));
        assertEquals("Saved Y position should be 800",
                800, overlayPrefs.getInt(KEY_DOT_Y, -1));
    }

    @Test
    public void dotPosition_defaultIsNegativeOne() {
        assertEquals("Default X should be -1 (no saved position)",
                -1, overlayPrefs.getInt(KEY_DOT_X, -1));
        assertEquals("Default Y should be -1 (no saved position)",
                -1, overlayPrefs.getInt(KEY_DOT_Y, -1));
    }

    @Test
    public void dotMinimized_savedAndRestored() {
        overlayPrefs.edit().putBoolean(KEY_DOT_MINIMIZED, true).apply();
        assertTrue("Minimized state should be persisted",
                overlayPrefs.getBoolean(KEY_DOT_MINIMIZED, false));

        overlayPrefs.edit().putBoolean(KEY_DOT_MINIMIZED, false).apply();
        assertFalse("Minimized state should be clearable",
                overlayPrefs.getBoolean(KEY_DOT_MINIMIZED, false));
    }

    // -----------------------------------------------------------------------
    // ConnectionState enum coverage
    // -----------------------------------------------------------------------

    @Test
    public void connectionState_allValuesExist() {
        // Verify all expected ConnectionState values exist
        ConnectionManager.ConnectionState[] states = ConnectionManager.ConnectionState.values();
        assertEquals("ConnectionState should have 4 values", 4, states.length);

        assertNotNull(ConnectionManager.ConnectionState.DISCONNECTED);
        assertNotNull(ConnectionManager.ConnectionState.CONNECTING);
        assertNotNull(ConnectionManager.ConnectionState.CONNECTED);
        assertNotNull(ConnectionManager.ConnectionState.ERROR);
    }

    @Test
    public void connectionState_valueOf() {
        assertEquals(ConnectionManager.ConnectionState.CONNECTED,
                ConnectionManager.ConnectionState.valueOf("CONNECTED"));
        assertEquals(ConnectionManager.ConnectionState.DISCONNECTED,
                ConnectionManager.ConnectionState.valueOf("DISCONNECTED"));
        assertEquals(ConnectionManager.ConnectionState.CONNECTING,
                ConnectionManager.ConnectionState.valueOf("CONNECTING"));
        assertEquals(ConnectionManager.ConnectionState.ERROR,
                ConnectionManager.ConnectionState.valueOf("ERROR"));
    }
}
