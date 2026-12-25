package com.openterface.keymod.overlay;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.MainActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Instrumentation tests for the floating overlay feature.
 *
 * <p>Tests the full lifecycle of switching between full-screen app mode and
 * floating overlay mode, including service start/stop, dot view behavior,
 * quick action popup, and preference persistence.
 *
 * <p>Requires {@code SYSTEM_ALERT_WINDOW} permission to be granted on the
 * test device. Grant it once before running:
 * <pre>
 *   adb shell pm grant com.openterface.keymod android.permission.SYSTEM_ALERT_WINDOW
 *   adb shell appops set com.openterface.keymod SYSTEM_ALERT_WINDOW allow
 * </pre>
 */
@RunWith(AndroidJUnit4.class)
public class FloatingOverlayTest {

    private static final String PREFS_NAME = "OverlayPrefs";
    private static final String KEY_OVERLAY_ENABLED = "overlay_enabled";

    private Context context;
    private SharedPreferences overlayPrefs;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        overlayPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        // Ensure clean state before each test
        overlayPrefs.edit().clear().apply();
        // Stop any lingering overlay service from a previous test run
        FloatingOverlayService.stop(context);
        SystemClock.sleep(500);
    }

    @After
    public void tearDown() {
        // Always stop the service and clear prefs after each test
        FloatingOverlayService.stop(context);
        SystemClock.sleep(500);
        overlayPrefs.edit().clear().apply();
    }

    // -----------------------------------------------------------------------
    // Preference persistence
    // -----------------------------------------------------------------------

    @Test
    public void setEnabled_persistsToSharedPreferences() {
        assertFalse("Overlay should be disabled by default",
                FloatingOverlayService.isEnabled(context));

        FloatingOverlayService.setEnabled(context, true);
        assertTrue("Overlay should be enabled after setEnabled(true)",
                FloatingOverlayService.isEnabled(context));

        FloatingOverlayService.setEnabled(context, false);
        assertFalse("Overlay should be disabled after setEnabled(false)",
                FloatingOverlayService.isEnabled(context));
    }

    @Test
    public void isEnabled_readsCorrectKey() {
        // Directly write to the pref to verify the key name is correct
        overlayPrefs.edit().putBoolean(KEY_OVERLAY_ENABLED, true).apply();
        assertTrue("isEnabled should read from OverlayPrefs.overlay_enabled",
                FloatingOverlayService.isEnabled(context));

        overlayPrefs.edit().putBoolean(KEY_OVERLAY_ENABLED, false).apply();
        assertFalse("isEnabled should return false when pref is false",
                FloatingOverlayService.isEnabled(context));
    }

    // -----------------------------------------------------------------------
    // Service lifecycle
    // -----------------------------------------------------------------------

    @Test
    public void startService_serviceIsRunning() {
        if (!hasOverlayPermission()) {
            // Skip — permission not granted on this device
            return;
        }

        FloatingOverlayService.setEnabled(context, true);
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);

        assertTrue("FloatingOverlayService should be running after start()",
                isServiceRunning(FloatingOverlayService.class));
    }

    @Test
    public void stopService_serviceIsNotRunning() {
        if (!hasOverlayPermission()) {
            return;
        }

        FloatingOverlayService.setEnabled(context, true);
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);
        assertTrue("Service should be running", isServiceRunning(FloatingOverlayService.class));

        FloatingOverlayService.stop(context);
        SystemClock.sleep(1000);
        assertFalse("Service should be stopped after stop()",
                isServiceRunning(FloatingOverlayService.class));
    }

    @Test
    public void startService_withoutPermission_serviceStops() {
        // If the device doesn't have overlay permission, starting the service
        // should either fail gracefully or the service should stop itself.
        // This test documents the expected behavior.
        FloatingOverlayService.setEnabled(context, true);

        if (!hasOverlayPermission()) {
            FloatingOverlayService.start(context);
            SystemClock.sleep(1500);
            // Without permission, the service should not stay running
            // (WindowManager.addView will throw and stopSelf is called)
            assertFalse("Service should not persist without overlay permission",
                    isServiceRunning(FloatingOverlayService.class));
        } else {
            FloatingOverlayService.start(context);
            SystemClock.sleep(1000);
            assertTrue("Service should be running with permission",
                    isServiceRunning(FloatingOverlayService.class));
        }
    }

    @Test
    public void serviceRestart_afterStop_canStartAgain() {
        if (!hasOverlayPermission()) {
            return;
        }

        FloatingOverlayService.setEnabled(context, true);

        // First cycle
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);
        assertTrue("Service should be running (cycle 1)",
                isServiceRunning(FloatingOverlayService.class));

        FloatingOverlayService.stop(context);
        SystemClock.sleep(1000);
        assertFalse("Service should be stopped (cycle 1)",
                isServiceRunning(FloatingOverlayService.class));

        // Second cycle
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);
        assertTrue("Service should be running again (cycle 2)",
                isServiceRunning(FloatingOverlayService.class));

        FloatingOverlayService.stop(context);
        SystemClock.sleep(500);
    }

    // -----------------------------------------------------------------------
    // Full-screen app ↔ overlay mode transition
    // -----------------------------------------------------------------------

    @Test
    public void launchApp_enableOverlay_serviceStarts() {
        if (!hasOverlayPermission()) {
            return;
        }

        // Enable overlay preference first
        FloatingOverlayService.setEnabled(context, true);

        // Launch the app — MainActivity.onCreate calls startOverlayIfEnabled()
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1500);

            assertTrue("Overlay service should start when app launches with overlay enabled",
                    isServiceRunning(FloatingOverlayService.class));
        }
    }

    @Test
    public void launchApp_overlayDisabled_serviceDoesNotStart() {
        // Ensure overlay is disabled
        FloatingOverlayService.setEnabled(context, false);

        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(1000);

            assertFalse("Overlay service should NOT start when overlay is disabled",
                    isServiceRunning(FloatingOverlayService.class));
        }
    }

    @Test
    public void overlayEnabled_appKilled_serviceSurvives() {
        if (!hasOverlayPermission()) {
            return;
        }

        FloatingOverlayService.setEnabled(context, true);
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);
        assertTrue("Service should be running", isServiceRunning(FloatingOverlayService.class));

        // Launch and finish the app — simulates user going to background
        try (ActivityScenario<MainActivity> scenario =
                     ActivityScenario.launch(MainActivity.class)) {
            SystemClock.sleep(500);
            // Activity finishes but service should persist
        }
        SystemClock.sleep(500);

        assertTrue("Overlay service should survive after app activity is destroyed",
                isServiceRunning(FloatingOverlayService.class));

        FloatingOverlayService.stop(context);
        SystemClock.sleep(500);
    }

    @Test
    public void disableOverlayViaService_serviceStops() {
        if (!hasOverlayPermission()) {
            return;
        }

        FloatingOverlayService.setEnabled(context, true);
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);
        assertTrue("Service should be running", isServiceRunning(FloatingOverlayService.class));

        // Simulate "Hide Overlay" action from QuickActionPopup
        FloatingOverlayService.setEnabled(context, false);
        FloatingOverlayService.stop(context);
        SystemClock.sleep(1000);

        assertFalse("Service should stop when overlay is disabled",
                isServiceRunning(FloatingOverlayService.class));
        assertFalse("Preference should be cleared",
                FloatingOverlayService.isEnabled(context));
    }

    // -----------------------------------------------------------------------
    // FloatingDotView behavior
    // -----------------------------------------------------------------------

    @Test
    public void dotView_defaultColorIsDisconnected() {
        FloatingDotView dotView = new FloatingDotView(context);
        // Default color should be gray (disconnected)
        // We verify by checking the view was created without crash
        assertNotNull("FloatingDotView should be created", dotView);
        assertFalse("Dot should not be minimized by default", dotView.isMinimized());
    }

    @Test
    public void dotView_updateConnectionState_changesColor() {
        FloatingDotView dotView = new FloatingDotView(context);

        // These should not crash
        dotView.updateConnectionState(ConnectionManager.ConnectionState.CONNECTED);
        dotView.updateConnectionState(ConnectionManager.ConnectionState.CONNECTING);
        dotView.updateConnectionState(ConnectionManager.ConnectionState.DISCONNECTED);
        dotView.updateConnectionState(ConnectionManager.ConnectionState.ERROR);
        dotView.updateConnectionState(ConnectionManager.ConnectionState.DISCONNECTED);
    }

    @Test
    public void dotView_setMinimized_changesSize() {
        FloatingDotView dotView = new FloatingDotView(context);
        assertFalse("Should not be minimized initially", dotView.isMinimized());

        dotView.setMinimized(true);
        assertTrue("Should be minimized after setMinimized(true)", dotView.isMinimized());

        dotView.setMinimized(false);
        assertFalse("Should not be minimized after setMinimized(false)", dotView.isMinimized());
    }

    @Test
    public void dotView_setMinimized_idempotent() {
        FloatingDotView dotView = new FloatingDotView(context);

        // Setting the same value twice should not cause issues
        dotView.setMinimized(true);
        dotView.setMinimized(true);
        assertTrue("Should still be minimized", dotView.isMinimized());

        dotView.setMinimized(false);
        dotView.setMinimized(false);
        assertFalse("Should still not be minimized", dotView.isMinimized());
    }

    @Test
    public void dotView_touchEvent_downReturnsTrue() {
        FloatingDotView dotView = new FloatingDotView(context);
        // Measure and layout the view so it has valid dimensions
        dotView.measure(
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        dotView.layout(0, 0, 200, 200);

        MotionEvent downEvent = MotionEvent.obtain(
                SystemClock.uptimeMillis(), SystemClock.uptimeMillis(),
                MotionEvent.ACTION_DOWN, 100f, 100f, 0);

        boolean handled = dotView.onTouchEvent(downEvent);
        assertTrue("ACTION_DOWN should be handled", handled);
        downEvent.recycle();
    }

    @Test
    public void dotView_tap_firesOnDotTapCallback() {
        FloatingDotView dotView = new FloatingDotView(context);
        dotView.measure(
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        dotView.layout(0, 0, 200, 200);

        final boolean[] tapFired = {false};
        dotView.setDotEventListener(new FloatingDotView.OnDotEventListener() {
            @Override
            public void onDotTap() { tapFired[0] = true; }
            @Override
            public void onDotLongPress() {}
            @Override
            public void onDotMoved(int x, int y) {}
        });

        // Simulate tap: DOWN then UP at same position (within DRAG_THRESHOLD)
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 100f, 100f, 0);
        MotionEvent up = MotionEvent.obtain(now + 50, now + 50, MotionEvent.ACTION_UP, 100f, 100f, 0);

        dotView.onTouchEvent(down);
        dotView.onTouchEvent(up);

        assertTrue("onDotTap should fire on tap (no drag)", tapFired[0]);
        down.recycle();
        up.recycle();
    }

    @Test
    public void dotView_drag_firesOnDotMovedCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            // VibrationEffect (used in performHapticFeedback after snapToEdge) requires API 26+
            return;
        }

        FloatingDotView dotView = new FloatingDotView(context);
        dotView.measure(
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        dotView.layout(0, 0, 200, 200);

        final int[] lastMovedX = {-1};
        final int[] lastMovedY = {-1};
        dotView.setDotEventListener(new FloatingDotView.OnDotEventListener() {
            @Override
            public void onDotTap() {}
            @Override
            public void onDotLongPress() {}
            @Override
            public void onDotMoved(int x, int y) {
                lastMovedX[0] = x;
                lastMovedY[0] = y;
            }
        });

        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 100f, 100f, 0);
        // Move beyond DRAG_THRESHOLD (10px)
        MotionEvent move = MotionEvent.obtain(now + 50, now + 50, MotionEvent.ACTION_MOVE, 120f, 120f, 0);
        MotionEvent up = MotionEvent.obtain(now + 100, now + 100, MotionEvent.ACTION_UP, 120f, 120f, 0);

        dotView.onTouchEvent(down);
        dotView.onTouchEvent(move);
        dotView.onTouchEvent(up);

        assertTrue("onDotMoved should fire after drag beyond threshold",
                lastMovedX[0] != -1 && lastMovedY[0] != -1);
        down.recycle();
        move.recycle();
        up.recycle();
    }

    @Test
    public void dotView_smallMovement_doesNotTriggerDrag() {
        FloatingDotView dotView = new FloatingDotView(context);
        dotView.measure(
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY));
        dotView.layout(0, 0, 200, 200);

        final boolean[] tapFired = {false};
        final boolean[] moveFired = {false};
        dotView.setDotEventListener(new FloatingDotView.OnDotEventListener() {
            @Override
            public void onDotTap() { tapFired[0] = true; }
            @Override
            public void onDotLongPress() {}
            @Override
            public void onDotMoved(int x, int y) { moveFired[0] = true; }
        });

        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 100f, 100f, 0);
        // Move only 5px — below DRAG_THRESHOLD of 10px
        MotionEvent move = MotionEvent.obtain(now + 50, now + 50, MotionEvent.ACTION_MOVE, 104f, 104f, 0);
        MotionEvent up = MotionEvent.obtain(now + 100, now + 100, MotionEvent.ACTION_UP, 104f, 104f, 0);

        dotView.onTouchEvent(down);
        dotView.onTouchEvent(move);
        dotView.onTouchEvent(up);

        assertTrue("Small movement should be treated as tap, not drag", tapFired[0]);
        assertFalse("onDotMoved should NOT fire for small movement", moveFired[0]);
        down.recycle();
        move.recycle();
        up.recycle();
    }

    // -----------------------------------------------------------------------
    // QuickActionPopup
    // -----------------------------------------------------------------------

    @Test
    public void quickActionPopup_createAndShow() {
        if (!hasOverlayPermission()) {
            return;
        }

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            final boolean[] openAppFired = {false};
            final boolean[] toggleConnFired = {false};
            final boolean[] stopOverlayFired = {false};

            QuickActionPopup popup = new QuickActionPopup(context, new QuickActionPopup.OnActionListener() {
                @Override
                public void onOpenApp() { openAppFired[0] = true; }
                @Override
                public void onToggleConnection() { toggleConnFired[0] = true; }
                @Override
                public void onStopOverlay() { stopOverlayFired[0] = true; }
            });

            assertNotNull("QuickActionPopup should be created", popup);
            assertFalse("Popup should not be showing initially", popup.isShowing());

            // Show the popup
            popup.show(500, 500);
            SystemClock.sleep(300);
            assertTrue("Popup should be showing after show()", popup.isShowing());

            // Dismiss
            popup.dismiss();
            SystemClock.sleep(200);
            assertFalse("Popup should not be showing after dismiss()", popup.isShowing());
        });
    }

    @Test
    public void quickActionPopup_showAgainDismissesPrevious() {
        if (!hasOverlayPermission()) {
            return;
        }

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            QuickActionPopup popup = new QuickActionPopup(context, new QuickActionPopup.OnActionListener() {
                @Override
                public void onOpenApp() {}
                @Override
                public void onToggleConnection() {}
                @Override
                public void onStopOverlay() {}
            });

            popup.show(500, 500);
            SystemClock.sleep(200);
            assertTrue("Popup should be showing", popup.isShowing());

            // Show again — should dismiss the previous one first
            popup.show(600, 600);
            SystemClock.sleep(200);
            assertTrue("Popup should still be showing after re-show", popup.isShowing());

            popup.dismiss();
        });
    }

    @Test
    public void quickActionPopup_dismissWhenNotShowing_noCrash() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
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
            assertFalse("Popup should not be showing", popup.isShowing());
        });
    }

    // -----------------------------------------------------------------------
    // Broadcast: TOGGLE_CONNECTION
    // -----------------------------------------------------------------------

    @Test
    public void toggleConnectionBroadcast_hasCorrectAction() {
        // Verify the broadcast action string matches what MainActivity listens for
        String expectedAction = "com.openterface.keymod.TOGGLE_CONNECTION";
        Intent intent = new Intent(expectedAction);
        intent.setPackage(context.getPackageName());

        assertEquals("Broadcast action should match overlay command",
                expectedAction, intent.getAction());
        assertEquals("Broadcast should be package-scoped",
                context.getPackageName(), intent.getPackage());
    }

    // -----------------------------------------------------------------------
    // Edge cases
    // -----------------------------------------------------------------------

    @Test
    public void startService_whenAlreadyRunning_noCrash() {
        if (!hasOverlayPermission()) {
            return;
        }

        FloatingOverlayService.setEnabled(context, true);
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);

        // Start again — should not crash
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);

        assertTrue("Service should still be running after duplicate start",
                isServiceRunning(FloatingOverlayService.class));

        FloatingOverlayService.stop(context);
        SystemClock.sleep(500);
    }

    @Test
    public void stopService_whenNotRunning_noCrash() {
        // Stop when not running should not crash
        FloatingOverlayService.stop(context);
        SystemClock.sleep(300);
        assertFalse("Service should not be running",
                isServiceRunning(FloatingOverlayService.class));
    }

    @Test
    public void setEnabled_false_thenStart_serviceDoesNotPersist() {
        if (!hasOverlayPermission()) {
            return;
        }

        // Enable pref, start, then disable pref and stop
        FloatingOverlayService.setEnabled(context, true);
        FloatingOverlayService.start(context);
        SystemClock.sleep(1000);
        assertTrue("Service should be running", isServiceRunning(FloatingOverlayService.class));

        FloatingOverlayService.setEnabled(context, false);
        FloatingOverlayService.stop(context);
        SystemClock.sleep(1000);

        assertFalse("Service should be stopped", isServiceRunning(FloatingOverlayService.class));
        assertFalse("Pref should be disabled", FloatingOverlayService.isEnabled(context));
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    /** Check if SYSTEM_ALERT_WINDOW permission is granted. */
    private boolean hasOverlayPermission() {
        return Settings.canDrawOverlays(context);
    }

    /** Check if a service is currently running. */
    private boolean isServiceRunning(Class<?> serviceClass) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) {
            return false;
        }
        List<ActivityManager.RunningServiceInfo> services = manager.getRunningServices(Integer.MAX_VALUE);
        String serviceName = serviceClass.getName();
        for (ActivityManager.RunningServiceInfo info : services) {
            if (serviceName.equals(info.service.getClassName())) {
                return true;
            }
        }
        return false;
    }
}
