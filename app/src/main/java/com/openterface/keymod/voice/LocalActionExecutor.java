package com.openterface.keymod.voice;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Executes LOCAL action tokens on the phone itself (as opposed to HID tokens
 * that are sent to the target computer).
 *
 * <p>Token syntax: {@code <LOCAL:action>} or {@code <LOCAL:action:param>}
 *
 * <p>Supported actions (standard Android APIs only, no AccessibilityService):
 * <ul>
 *   <li>{@code volume_up} / {@code volume_down} — media volume via AudioManager</li>
 *   <li>{@code brightness_up} / {@code brightness_down} — screen brightness via Settings.System</li>
 *   <li>{@code open_app:<name>} — launch an app by common name (camera, settings, etc.)</li>
 *   <li>{@code flashlight} — toggle torch via CameraManager</li>
 *   <li>{@code settings} — open system Settings app</li>
 *   <li>{@code wifi_settings} — open WiFi settings panel</li>
 *   <li>{@code bluetooth_settings} — open Bluetooth settings panel</li>
 * </ul>
 */
public class LocalActionExecutor {

    private static final String TAG = "LocalActionExecutor";

    /** Pattern: {@code <LOCAL:action>} or {@code <LOCAL:action:param>} */
    static final Pattern LOCAL_TOKEN_PATTERN = Pattern.compile("<LOCAL:([a-z_]+)(?::([^>]+))?>");

    private final Context context;

    public LocalActionExecutor(Context context) {
        this.context = context.getApplicationContext();
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    /**
     * Parse all LOCAL tokens from {@code text}, execute each, and return the
     * text with LOCAL tokens stripped (so the remainder can be sent as HID
     * keystrokes to the target).
     *
     * @return the text with {@code <LOCAL:...>} tokens removed
     */
    public String executeLocalActions(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }

        Matcher matcher = LOCAL_TOKEN_PATTERN.matcher(text);
        StringBuilder remaining = new StringBuilder();
        int lastEnd = 0;

        while (matcher.find()) {
            // Append text before this token
            remaining.append(text, lastEnd, matcher.start());
            lastEnd = matcher.end();

            String action = matcher.group(1);
            String param = matcher.group(2); // may be null
            Log.v(TAG, "Executing LOCAL action: " + action + (param != null ? ":" + param : ""));

            boolean ok = executeAction(action, param);
            if (!ok) {
                Log.w(TAG, "Failed to execute LOCAL action: " + action);
            }
        }

        // Append any text after the last token
        remaining.append(text, lastEnd, text.length());

        // Clean up: collapse multiple spaces, trim
        String result = remaining.toString().replaceAll("\\s+", " ").trim();
        return result;
    }

    /** True if {@code text} contains at least one LOCAL token. */
    public static boolean containsLocalToken(String text) {
        return text != null && LOCAL_TOKEN_PATTERN.matcher(text).find();
    }

    // -----------------------------------------------------------------------
    // Action dispatch
    // -----------------------------------------------------------------------

    private boolean executeAction(String action, String param) {
        switch (action) {
            case "volume_up":
                return adjustVolume(1);
            case "volume_down":
                return adjustVolume(-1);
            case "brightness_up":
                return adjustBrightness(1);
            case "brightness_down":
                return adjustBrightness(-1);
            case "open_app":
                return openApp(param);
            case "flashlight":
                return toggleFlashlight();
            case "settings":
                return openSettingsPanel(Settings.ACTION_SETTINGS);
            case "wifi_settings":
                return openSettingsPanel(Settings.ACTION_WIFI_SETTINGS);
            case "bluetooth_settings":
                return openSettingsPanel(Settings.ACTION_BLUETOOTH_SETTINGS);
            case "display_settings":
                return openSettingsPanel(Settings.ACTION_DISPLAY_SETTINGS);
            default:
                Log.w(TAG, "Unknown LOCAL action: " + action);
                return false;
        }
    }

    // -----------------------------------------------------------------------
    // Volume
    // -----------------------------------------------------------------------

    private boolean adjustVolume(int direction) {
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return false;
            int flag = AudioManager.FLAG_SHOW_UI | AudioManager.FLAG_PLAY_SOUND;
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, flag);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Volume adjust failed", e);
            return false;
        }
    }

    // -----------------------------------------------------------------------
    // Brightness
    // -----------------------------------------------------------------------

    private boolean adjustBrightness(int direction) {
        try {
            if (!Settings.System.canWrite(context)) {
                // Open the Write Settings screen so the user can grant permission
                Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                intent.setData(Uri.parse("package:" + context.getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                Toast.makeText(context, "Please allow \"Modify system settings\"", Toast.LENGTH_LONG).show();
                return false;
            }

            int current = Settings.System.getInt(
                    context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
            int max = 255;
            int step = max / 8; // ~32 per step
            int next = current + direction * step;
            next = Math.max(0, Math.min(max, next));
            Settings.System.putInt(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, next);
            return true;
        } catch (Settings.SettingNotFoundException e) {
            Log.e(TAG, "Brightness setting not found", e);
            return false;
        } catch (Exception e) {
            Log.e(TAG, "Brightness adjust failed", e);
            return false;
        }
    }

    // -----------------------------------------------------------------------
    // Open app
    // -----------------------------------------------------------------------

    private boolean openApp(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }

        String packageName = resolvePackageName(name.toLowerCase().trim());
        if (packageName == null) {
            Toast.makeText(context, "Unknown app: " + name, Toast.LENGTH_SHORT).show();
            return false;
        }

        try {
            PackageManager pm = context.getPackageManager();
            Intent launchIntent = pm.getLaunchIntentForPackage(packageName);
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(launchIntent);
                return true;
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to open app: " + packageName, e);
        }

        Toast.makeText(context, "Cannot open: " + name, Toast.LENGTH_SHORT).show();
        return false;
    }

    /** Map a common name to a package name. Returns null if not found. */
    private String resolvePackageName(String name) {
        // Well-known system / Google apps
        switch (name) {
            case "camera":       return "com.android.camera";
            case "settings":     return "com.android.settings";
            case "clock":        return "com.android.deskclock";
            case "calendar":     return "com.android.calendar";
            case "calculator":   return "com.android.calculator2";
            case "contacts":     return "com.android.contacts";
            case "phone":        return "com.android.dialer";
            case "messages":     return "com.android.messaging";
            case "browser":      return "com.android.browser";
            case "chrome":       return "com.android.chrome";
            case "maps":         return "com.google.android.apps.maps";
            case "youtube":      return "com.google.android.youtube";
            case "gmail":        return "com.google.android.gm";
            case "photos":       return "com.google.android.apps.photos";
            case "drive":        return "com.google.android.apps.docs";
            case "play store":
            case "playstore":
            case "store":        return "com.android.vending";
            case "files":        return "com.android.documentsui";
            case "music":        return "com.android.music";
            case "gallery":      return "com.android.gallery3d";
            case "notes":        return "com.google.android.keep";
            case "translate":    return "com.google.android.apps.translate";
            case "weather":      return "com.google.android.apps.weather";
            case "news":         return "com.google.android.apps.magazines";
        }

        // Fallback: search installed packages by name
        PackageManager pm = context.getPackageManager();
        List<ResolveInfo> apps = pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        for (ResolveInfo info : apps) {
            String label = info.loadLabel(pm).toString().toLowerCase();
            if (label.contains(name)) {
                return info.activityInfo.packageName;
            }
        }
        return null;
    }

    // -----------------------------------------------------------------------
    // Flashlight
    // -----------------------------------------------------------------------

    private boolean toggleFlashlight() {
        try {
            CameraManager cameraManager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (cameraManager == null) return false;

            String cameraId = cameraManager.getCameraIdList()[0];

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // setTorchMode toggles — we don't need to know current state
                // Just try to turn it on; if already on, user can call again to turn off
                // Use a simple state tracker instead
                Boolean flashAvailable = cameraManager.getCameraCharacteristics(cameraId)
                        .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flashAvailable == null || !flashAvailable) {
                    Toast.makeText(context, "No flashlight on this device", Toast.LENGTH_SHORT).show();
                    return false;
                }
                // Toggle: we track state in a simple static field
                cameraManager.setTorchMode(cameraId, !sTorchOn);
                sTorchOn = !sTorchOn;
            }
            return true;
        } catch (CameraAccessException e) {
            Log.e(TAG, "Flashlight toggle failed", e);
            Toast.makeText(context, "Camera access denied", Toast.LENGTH_SHORT).show();
            return false;
        } catch (Exception e) {
            Log.e(TAG, "Flashlight toggle failed", e);
            return false;
        }
    }

    private static boolean sTorchOn = false;

    // -----------------------------------------------------------------------
    // Settings panels
    // -----------------------------------------------------------------------

    private boolean openSettingsPanel(String action) {
        try {
            Intent intent = new Intent(action);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to open settings: " + action, e);
            return false;
        }
    }
}
