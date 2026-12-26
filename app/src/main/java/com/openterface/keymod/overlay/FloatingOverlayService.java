package com.openterface.keymod.overlay;

import android.app.ActivityManager;
import android.app.ActivityManager;
import android.app.ActivityManager;
import android.app.ActivityManager;
import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.openterface.keymod.BuildConfig;
import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.KeyCmdApplication;
import com.openterface.keymod.MainActivity;
import com.openterface.keymod.R;

import java.util.List;

/**
 * Foreground service that keeps a small floating dot visible on screen.
 *
 * <p>The dot shows BLE connection status and provides quick access to controls
 * when the app is in the background. Users can drag it anywhere and tap to
 * open a quick-action popup.
 *
 * <p>Lifecycle:
 * <ul>
 *   <li>Start via {@link #start(Context)} — shows dot overlay</li>
 *   <li>Stop via {@link #stop(Context)} — removes dot and stops service</li>
 *   <li>Connection state updates via {@link #updateConnectionState(ConnectionManager.ConnectionState)}</li>
 * </ul>
 */
public class FloatingOverlayService extends Service {

    private static final String TAG = "FloatingOverlayService";
    private static final String CHANNEL_ID = "keycmd_overlay_channel";
    private static final String PREFS_NAME = "OverlayPrefs";
    private static final String KEY_OVERLAY_ENABLED = "overlay_enabled";
    private static final String KEY_DOT_X = "dot_x";
    private static final String KEY_DOT_Y = "dot_y";
    private static final String KEY_DOT_MINIMIZED = "dot_minimized";
    private static final int NOTIFICATION_ID = 1001;

    private WindowManager windowManager;
    private FloatingDotView dotView;
    private QuickActionPopup quickActionPopup;
    private SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver debugStateReceiver;
    private boolean dotAddedToWindow = false;

    /**
     * Start the overlay service.
     */
    public static void start(Context context) {
        Intent intent = new Intent(context, FloatingOverlayService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    /**
     * Stop the overlay service.
     */
    public static void stop(Context context) {
        context.stopService(new Intent(context, FloatingOverlayService.class));
    }

    /**
     * Check if overlay is enabled in settings.
     */
    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getBoolean(KEY_OVERLAY_ENABLED, false);
    }

    /**
     * Enable or disable overlay in settings.
     */
    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_OVERLAY_ENABLED, enabled)
                .apply();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i(TAG, "Service creating");

        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());

        createDotView();
        if (BuildConfig.DEBUG) {
            registerDebugReceiver();
        }
    }

    /**
     * Debug-only broadcast receiver for forcing dot states via ADB.
     * Only registered in debug builds (guarded by BuildConfig.DEBUG).
     * Usage: adb shell am broadcast -a com.openterface.keymod.DEBUG_DOT_STATE --es state CONNECTING
     */
    private void registerDebugReceiver() {
        debugStateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String state = intent.getStringExtra("state");
                if (state == null) return;
                Log.i(TAG, "Debug state broadcast: " + state);
                ConnectionManager.ConnectionState connState;
                switch (state.toUpperCase()) {
                    case "CONNECTED":
                        connState = ConnectionManager.ConnectionState.CONNECTED;
                        break;
                    case "CONNECTING":
                        connState = ConnectionManager.ConnectionState.CONNECTING;
                        break;
                    case "ERROR":
                        connState = ConnectionManager.ConnectionState.ERROR;
                        break;
                    default:
                        connState = ConnectionManager.ConnectionState.DISCONNECTED;
                        break;
                }
                updateConnectionState(connState);
            }
        };
        IntentFilter filter = new IntentFilter("com.openterface.keymod.DEBUG_DOT_STATE");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(debugStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(debugStateReceiver, filter);
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "KeyCmd Overlay",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Keeps KeyCmd running in background");
            channel.setShowBadge(false);

            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("KeyCmd Running")
                .setContentText("Tap the floating dot to control")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private void createDotView() {
        dotView = new FloatingDotView(this);

        // Restore saved position
        int savedX = prefs.getInt(KEY_DOT_X, -1);
        int savedY = prefs.getInt(KEY_DOT_Y, -1);
        boolean minimized = prefs.getBoolean(KEY_DOT_MINIMIZED, false);
        dotView.setMinimized(minimized);

        // Layout params for overlay
        WindowManager.LayoutParams params = createOverlayLayoutParams();

        // Position after layout (before adding to window)
        dotView.post(() -> {
            if (savedX >= 0 && savedY >= 0) {
                params.x = savedX;
                params.y = savedY;
            } else {
                // Default position: right edge, vertical center
                int screenWidth = getResources().getDisplayMetrics().widthPixels;
                int screenHeight = getResources().getDisplayMetrics().heightPixels;
                params.x = screenWidth - dotView.getWidth() - 20;
                params.y = screenHeight / 2;
            }
        });

        // Set up event listener
        dotView.setDotEventListener(new FloatingDotView.OnDotEventListener() {
            @Override
            public void onDotTap() {
                showQuickActionPopup();
            }

            @Override
            public void onDotLongPress() {
                toggleMinimized();
            }

            @Override
            public void onDotMoved(int x, int y) {
                savePosition(x, y);
            }
        });

        // Don't add to window yet — app is in foreground.
        // Dot will be shown when app goes to background (onPause).
        Log.i(TAG, "Service created, dot view prepared (hidden while app is foreground)");
    }

    private WindowManager.LayoutParams createOverlayLayoutParams() {
        int overlayType;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            overlayType = WindowManager.LayoutParams.TYPE_PHONE;
        }

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );

        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 0;
        params.y = 0;

        return params;
    }

    private void showQuickActionPopup() {
        if (quickActionPopup != null && quickActionPopup.isShowing()) {
            quickActionPopup.dismiss();
            return;
        }

        // Get current dot position for popup anchor
        WindowManager.LayoutParams dotParams = (WindowManager.LayoutParams) dotView.getLayoutParams();
        int dotX = dotParams.x;
        int dotY = dotParams.y;

        quickActionPopup = new QuickActionPopup(this, new QuickActionPopup.OnActionListener() {
            @Override
            public void onOpenApp() {
                openMainActivity();
            }

            @Override
            public void onToggleConnection() {
                // Toggle BLE connection — broadcast intent for MainActivity to handle
                Intent intent = new Intent("com.openterface.keymod.TOGGLE_CONNECTION");
                intent.setPackage(getPackageName());
                sendBroadcast(intent);
            }

            @Override
            public void onStopOverlay() {
                setEnabled(FloatingOverlayService.this, false);
                stopSelf();
            }
        });

        quickActionPopup.show(dotX, dotY);
    }

    private void toggleMinimized() {
        boolean newMinimized = !dotView.isMinimized();
        dotView.setMinimized(newMinimized);
        prefs.edit().putBoolean(KEY_DOT_MINIMIZED, newMinimized).apply();

        // Re-layout with new size
        WindowManager.LayoutParams params = (WindowManager.LayoutParams) dotView.getLayoutParams();
        windowManager.updateViewLayout(dotView, params);
    }

    private void openMainActivity() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(intent);
    }

    private void savePosition(int x, int y) {
        prefs.edit()
                .putInt(KEY_DOT_X, x)
                .putInt(KEY_DOT_Y, y)
                .apply();
    }

    /**
     * Update the dot color based on connection state.
     * Call from MainActivity when connection state changes.
     */
    public void updateConnectionState(ConnectionManager.ConnectionState state) {
        mainHandler.post(() -> {
            if (dotView != null) {
                dotView.updateConnectionState(state);
            }
        });
    }

    /**
     * Check if our app is currently in the foreground.
     */
    private boolean isAppInForeground() {
        ActivityManager activityManager = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        if (activityManager == null) return false;

        List<ActivityManager.RunningAppProcessInfo> processes = activityManager.getRunningAppProcesses();
        if (processes == null) return false;

        String packageName = getPackageName();
        for (ActivityManager.RunningAppProcessInfo process : processes) {
            if (process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                    && process.pkgList != null) {
                for (String pkg : process.pkgList) {
                    if (packageName.equals(pkg)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Show the floating dot on screen.
     * Called when the app goes to the background.
     * Checks if app is in foreground to handle race conditions during app startup.
     */
    public void showDot() {
        mainHandler.post(() -> {
            if (dotView == null || dotAddedToWindow) {
                return;
            }
            // Don't show dot if app is in foreground (handles race condition
            // where service starts after onResume has already fired)
            if (isAppInForeground()) {
                Log.i(TAG, "App is in foreground, skipping dot display");
                return;
            }
            try {
                WindowManager.LayoutParams params = createOverlayLayoutParams();
                // Restore saved position
                int savedX = prefs.getInt(KEY_DOT_X, -1);
                int savedY = prefs.getInt(KEY_DOT_Y, -1);
                if (savedX >= 0 && savedY >= 0) {
                    params.x = savedX;
                    params.y = savedY;
                }
                windowManager.addView(dotView, params);
                dotAddedToWindow = true;
                Log.i(TAG, "Dot shown on screen");
            } catch (Exception e) {
                Log.e(TAG, "Failed to show dot", e);
            }
        });
    }

    /**
     * Hide the floating dot from screen.
     * Called when the app comes to the foreground.
     */
    public void hideDot() {
        mainHandler.post(() -> {
            if (dotView == null || !dotAddedToWindow) {
                return;
            }
            try {
                windowManager.removeView(dotView);
                dotAddedToWindow = false;
                Log.i(TAG, "Dot hidden from screen");
            } catch (Exception e) {
                Log.e(TAG, "Failed to hide dot", e);
            }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.i(TAG, "Service started");
        if (intent != null && intent.getAction() != null) {
            switch (intent.getAction()) {
                case "SHOW_DOT":
                    showDot();
                    break;
                case "HIDE_DOT":
                    hideDot();
                    break;
            }
        }
        return START_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null; // Not a bound service
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        Log.i(TAG, "Service destroying");

        if (BuildConfig.DEBUG && debugStateReceiver != null) {
            unregisterReceiver(debugStateReceiver);
        }

        if (quickActionPopup != null && quickActionPopup.isShowing()) {
            quickActionPopup.dismiss();
        }

        if (dotView != null && dotAddedToWindow) {
            try {
                windowManager.removeView(dotView);
            } catch (Exception e) {
                Log.e(TAG, "Failed to remove dot view", e);
            }
        }
    }
}
