package com.openterface.keymod.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.openterface.keymod.ConnectionManager;
import com.openterface.keymod.R;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Helper for keyboard layout probe tool.
 * Sends test scan codes to help users identify the target device's keyboard layout.
 *
 * <p>The target device interprets scan codes using its own layout:
 * <ul>
 *   <li>QWERTY layout → displays "qwerty"</li>
 *   <li>AZERTY layout → displays "azerty"</li>
 *   <li>QWERTZ layout → displays "qwertz"</li>
 * </ul>
 */
public final class LayoutProbeHelper {

    private static final String TAG = "LayoutProbeHelper";

    /** Scan codes for Q, W, E, R, T, Y (US QWERTY positions) */
    private static final int[] PROBE_KEY_CODES = {
            0x14, // Q
            0x1A, // W
            0x08, // E
            0x15, // R
            0x17, // T
            0x1C  // Y
    };

    /** Detailed probe Group 2: A, S, D, F */
    private static final int[] PROBE_KEY_CODES_GROUP2 = {
            0x04, // A
            0x16, // S
            0x07, // D
            0x09  // F
    };

    /** Detailed probe Group 3: Z, X, C, V */
    private static final int[] PROBE_KEY_CODES_GROUP3 = {
            0x1D, // Z
            0x1B, // X
            0x06, // C
            0x19  // V
    };

    /** Detailed probe Group 4: 1, 2, 3, 4, 5 (number row) */
    private static final int[] PROBE_KEY_CODES_GROUP4 = {
            0x1E, // 1
            0x1F, // 2
            0x20, // 3
            0x21, // 4
            0x22  // 5
    };

    /** Detailed probe Group 5: I, O, P, L, K, J (right side letters) */
    private static final int[] PROBE_KEY_CODES_GROUP5 = {
            0x0C, // I
            0x12, // O
            0x13, // P
            0x0F, // L
            0x0E, // K
            0x0D  // J
    };

    /** Detailed probe Group 6: Shift+1, Shift+2, Shift+3, Shift+4, Shift+5 (special characters) */
    private static final int[] PROBE_KEY_CODES_GROUP6 = {
            0x1E, // Shift+1 → 1 (both FR and BE)
            0x1F, // Shift+2 → 2 (both FR and BE)
            0x20, // Shift+3 → 3 (both FR and BE)
            0x21, // Shift+4 → 4 (both FR and BE)
            0x22  // Shift+5 → 5 (both FR and BE)
    };

    /** Detailed probe Group 7: Key at position ! / § (FR) or = / + (BE) - HID 0x38 */
    private static final int[] PROBE_KEY_CODES_GROUP7 = {
            0x38  // FR: ! / §, BE: = / +
    };

    /** Detailed probe Group 8: Key at ; / : (US) or Ñ (ES) - HID 0x33, and = / ¡ (ES) - HID 0x2E */
    private static final int[] PROBE_KEY_CODES_GROUP8 = {
            0x33, // US: ; / :, ES: Ñ
            0x2E  // US: = / +, ES: ¡ / ¿
    };

    /** Shift modifier scan code */
    private static final int SHIFT_KEY_CODE = 0x02;

    /** Backspace scan code (universal across all layouts) */
    private static final int BACKSPACE_KEY_CODE = 0x2A;

    /** Number of backspaces to send for Group 1 */
    private static final int BACKSPACE_COUNT_GROUP1 = 6;

    /** Number of backspaces to send for Group 2 and 3 */
    private static final int BACKSPACE_COUNT_GROUP2_3 = 4;

    /** Number of backspaces to send for Group 4, 5, and 6 */
    private static final int BACKSPACE_COUNT_GROUP4_5_6 = 6;

    /** Number of backspaces to send for Group 7 */
    private static final int BACKSPACE_COUNT_GROUP7 = 1;

    /** Number of backspaces to send for Group 8 */
    private static final int BACKSPACE_COUNT_GROUP8 = 2;

    /** Delay between key press and release (ms) */
    private static final int KEY_HOLD_DELAY_MS = 30;

    /** Delay between keys (ms) */
    private static final int KEY_GAP_DELAY_MS = 50;

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();

    private LayoutProbeHelper() {}

    /**
     * Send probe characters (Q, W, E, R, T, Y) to help identify target keyboard layout.
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendProbeCharacters(Context context, ConnectionManager connectionManager) {
        if (connectionManager == null || !connectionManager.isConnected()) {
            showToast(context, R.string.layout_probe_not_connected);
            return;
        }

        executor.execute(() -> {
            try {
                for (int keyCode : PROBE_KEY_CODES) {
                    if (!sendHidKeyCode(connectionManager, keyCode)) {
                        return;
                    }
                    Thread.sleep(KEY_GAP_DELAY_MS);
                }
                showToast(context, R.string.layout_probe_sent);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    /**
     * Send backspace keys to clear probe characters (Group 1: 6 backspaces).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendBackspaces(Context context, ConnectionManager connectionManager) {
        sendBackspaces(context, connectionManager, BACKSPACE_COUNT_GROUP1);
    }

    /**
     * Send backspace keys to clear probe characters (Group 2/3: 4 backspaces).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendBackspacesGroup23(Context context, ConnectionManager connectionManager) {
        sendBackspaces(context, connectionManager, BACKSPACE_COUNT_GROUP2_3);
    }

    /**
     * Send backspace keys to clear probe characters (Group 4/5/6: 6 backspaces).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendBackspacesGroup456(Context context, ConnectionManager connectionManager) {
        sendBackspaces(context, connectionManager, BACKSPACE_COUNT_GROUP4_5_6);
    }

    /**
     * Send backspace keys to clear probe characters (Group 7: 1 backspace).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendBackspacesGroup7(Context context, ConnectionManager connectionManager) {
        sendBackspaces(context, connectionManager, BACKSPACE_COUNT_GROUP7);
    }

    /**
     * Send backspace keys to clear probe characters (Group 8: 2 backspaces).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendBackspacesGroup8(Context context, ConnectionManager connectionManager) {
        sendBackspaces(context, connectionManager, BACKSPACE_COUNT_GROUP8);
    }

    /**
     * Send backspace keys to clear probe characters.
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     * @param count Number of backspaces to send
     */
    private static void sendBackspaces(Context context, ConnectionManager connectionManager, int count) {
        if (connectionManager == null || !connectionManager.isConnected()) {
            showToast(context, R.string.layout_probe_not_connected);
            return;
        }

        executor.execute(() -> {
            try {
                for (int i = 0; i < count; i++) {
                    if (!sendHidKeyCode(connectionManager, BACKSPACE_KEY_CODE)) {
                        return;
                    }
                    Thread.sleep(KEY_GAP_DELAY_MS);
                }
                showToast(context, R.string.layout_probe_backspaces_sent);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    /**
     * Send detailed probe Group 2 characters (A, S, D, F).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendProbeCharactersGroup2(Context context, ConnectionManager connectionManager) {
        sendProbeGroup(context, connectionManager, PROBE_KEY_CODES_GROUP2);
    }

    /**
     * Send detailed probe Group 3 characters (Z, X, C, V).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendProbeCharactersGroup3(Context context, ConnectionManager connectionManager) {
        sendProbeGroup(context, connectionManager, PROBE_KEY_CODES_GROUP3);
    }

    /**
     * Send detailed probe Group 4 characters (1, 2, 3, 4, 5 - number row).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendProbeCharactersGroup4(Context context, ConnectionManager connectionManager) {
        sendProbeGroup(context, connectionManager, PROBE_KEY_CODES_GROUP4);
    }

    /**
     * Send detailed probe Group 5 characters (I, O, P, L, K, J - right side letters).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendProbeCharactersGroup5(Context context, ConnectionManager connectionManager) {
        sendProbeGroup(context, connectionManager, PROBE_KEY_CODES_GROUP5);
    }

    /**
     * Send detailed probe Group 6 characters (Shift+1, Shift+2, Shift+3, Shift+4, Shift+5 - special characters).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendProbeCharactersGroup6(Context context, ConnectionManager connectionManager) {
        if (connectionManager == null || !connectionManager.isConnected()) {
            showToast(context, R.string.layout_probe_not_connected);
            return;
        }

        executor.execute(() -> {
            try {
                for (int keyCode : PROBE_KEY_CODES_GROUP6) {
                    if (!sendHidKeyCodeWithShift(connectionManager, keyCode)) {
                        return;
                    }
                    Thread.sleep(KEY_GAP_DELAY_MS);
                }
                showToast(context, R.string.layout_probe_sent);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    /**
     * Send detailed probe Group 7 characters (HID 0x38 - key at ! / § position for FR, = / + for BE).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendProbeCharactersGroup7(Context context, ConnectionManager connectionManager) {
        sendProbeGroup(context, connectionManager, PROBE_KEY_CODES_GROUP7);
    }

    /**
     * Send detailed probe Group 8 characters (HID 0x33 ; / Ñ, HID 0x2E = / ¡).
     *
     * @param context Android context for Toast
     * @param connectionManager Connection manager to send HID reports
     */
    public static void sendProbeCharactersGroup8(Context context, ConnectionManager connectionManager) {
        sendProbeGroup(context, connectionManager, PROBE_KEY_CODES_GROUP8);
    }

    /**
     * Send a group of probe characters.
     */
    private static void sendProbeGroup(Context context, ConnectionManager connectionManager, int[] keyCodes) {
        if (connectionManager == null || !connectionManager.isConnected()) {
            showToast(context, R.string.layout_probe_not_connected);
            return;
        }

        executor.execute(() -> {
            try {
                for (int keyCode : keyCodes) {
                    if (!sendHidKeyCode(connectionManager, keyCode)) {
                        return;
                    }
                    Thread.sleep(KEY_GAP_DELAY_MS);
                }
                showToast(context, R.string.layout_probe_sent);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    /**
     * Send a single HID key code (press + hold + release).
     * Must be called from background thread.
     *
     * <p>Uses the same back-pressure as text injection so a probe burst cannot overrun the BLE
     * key queue, and aborts the probe instead of queueing more reports when the link stalls.
     *
     * @return false when the probe should stop (disconnected, stalled or interrupted)
     */
    private static boolean sendHidKeyCode(ConnectionManager cm, int keyCode) throws InterruptedException {
        if (!cm.isConnected() || !cm.awaitHidKeyDrain()) {
            return false;
        }
        cm.sendKeyEvent(0, keyCode);
        Thread.sleep(KEY_HOLD_DELAY_MS);
        if (!cm.awaitHidKeyDrain()) {
            // Link stalled or disconnected mid-hold: clear the queue and release the key.
            cm.releaseHidKeysNow();
            return false;
        }
        cm.sendKeyRelease();
        Thread.sleep(KEY_GAP_DELAY_MS);
        return true;
    }

    /**
     * Send a single HID key code with Shift modifier (press + hold + release).
     * Must be called from background thread; paced/aborted like {@link #sendHidKeyCode}.
     */
    private static boolean sendHidKeyCodeWithShift(ConnectionManager cm, int keyCode)
            throws InterruptedException {
        if (!cm.isConnected() || !cm.awaitHidKeyDrain()) {
            return false;
        }
        // Press Shift + key
        cm.sendKeyEvent(SHIFT_KEY_CODE, keyCode);
        Thread.sleep(KEY_HOLD_DELAY_MS);
        if (!cm.awaitHidKeyDrain()) {
            cm.releaseHidKeysNow();
            return false;
        }
        // Release all
        cm.sendKeyRelease();
        Thread.sleep(KEY_GAP_DELAY_MS);
        return true;
    }

    private static void showToast(Context context, int messageResId) {
        new Handler(Looper.getMainLooper()).post(() ->
                Toast.makeText(context, messageResId, Toast.LENGTH_SHORT).show()
        );
    }
}
