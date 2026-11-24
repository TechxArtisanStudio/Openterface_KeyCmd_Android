package com.openterface.keymod;

import android.util.Log;

import com.hoho.android.usbserial.driver.UsbSerialPort;

import java.nio.charset.StandardCharsets;

/**
 * Manages BLE device name via CH9329 command 0x23.
 *
 * Protocol (firmware-defined):
 *   Request : 57 AB 00 23 &lt;LEN&gt; &lt;name_bytes&gt; &lt;checksum&gt;
 *   Response: 57 AB 00 A3 01 00 &lt;checksum&gt;  (success, 0x23 | 0x80)
 *   Error   : 57 AB 00 E3 01 &lt;error&gt; &lt;checksum&gt;  (0x23 | 0xC0)
 *
 * Factory reset (restores the default name and restarts):
 *   Request : 57 AB 00 31 01 00 &lt;checksum&gt;  (CMD_SYSTEM_RESET with payload 0x00)
 *   Response: 57 AB 00 B1 01 00 &lt;checksum&gt;  (success, 0x31 | 0x80)
 *   Error   : 57 AB 00 F1 01 &lt;error&gt; &lt;checksum&gt;  (0x31 | 0xC0)
 *
 * After a successful write or reset, the firmware automatically reboots.
 * The response is sent before reboot, so the host receives confirmation
 * before the device disconnects.
 */
public class BleNameManager {

    private static final String TAG = "BleNameManager";

    /** CH9329 command ID for BLE device name management. */
    private static final int CMD_BLE_NAME = 0x23;
    /** CH9329 system reset; a 0x00 payload resets the name to the factory value. */
    private static final int CMD_SYSTEM_RESET = 0x31;
    /** CH9329 response command ID (CMD | 0x80). */
    static final int CMD_BLE_NAME_RESPONSE = 0xA3;
    /** CH9329 error command ID (CMD | 0xC0). */
    static final int CMD_BLE_NAME_ERROR = 0xE3;
    /** System reset responses (0x31 | 0x80 and 0x31 | 0xC0). */
    static final int CMD_SYSTEM_RESET_RESPONSE = 0xB1;
    static final int CMD_SYSTEM_RESET_ERROR = 0xF1;

    /** Maximum BLE device name length (firmware limit). */
    public static final int MAX_NAME_LENGTH = 20;

    /** Firmware error codes returned in response. */
    public static final int STATUS_SUCCESS = 0x00;
    public static final int ERROR_PARAM = 0xE5;
    public static final int ERROR_FLASH_ERASE = 0xE9;
    public static final int ERROR_FLASH_PROGRAM = 0xEA;
    public static final int ERROR_FLASH_VERIFY = 0xEB;
    public static final int ERROR_UNSUPPORTED = 0xE3;

    private BleNameManager() {
    }

    // ---------- Name validation ----------

    /** Why a candidate name cannot be sent to the firmware. */
    public enum NameError {
        /** The name satisfies every firmware and UI rule. */
        OK,
        /** Null or whitespace-only. */
        EMPTY,
        /** More than {@link #MAX_NAME_LENGTH} UTF-8 bytes. */
        TOO_LONG,
        /** Contains a C0/C1 control character (U+0000-U+001F, U+007F-U+009F) or an invisible
         *  format character such as U+200B / U+FEFF. */
        CONTROL_CHARACTER,
        /** Contains an unpaired surrogate that UTF-8 cannot encode. */
        INVALID_ENCODING
    }

    /**
     * Validate a candidate name against the firmware limit and the app-side rules.
     *
     * <p>The firmware only enforces 1-20 bytes; control characters would be stored and then
     * advertised verbatim, so they are rejected here. C0, DEL and C1 are rejected because they
     * are invisible (or move the cursor) in the advertisement, and {@link Character#FORMAT}
     * characters such as U+200B / U+FEFF are rejected so a name cannot render as blank.
     *
     * <p>Leading and trailing spaces are not removed here; callers trim the input first and
     * count the byte length of exactly what will be sent.
     */
    public static NameError validateName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return NameError.EMPTY;
        }
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(name)) {
            return NameError.INVALID_ENCODING;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 0x20 || (c >= 0x7F && c <= 0x9F)
                    || Character.getType(c) == Character.FORMAT) {
                return NameError.CONTROL_CHARACTER;
            }
        }
        if (utf8Length(name) > MAX_NAME_LENGTH) {
            return NameError.TOO_LONG;
        }
        return NameError.OK;
    }

    /** UTF-8 byte length of a name, which is what the firmware limit counts. */
    public static int utf8Length(String name) {
        return name == null ? 0 : name.getBytes(StandardCharsets.UTF_8).length;
    }

    // ---------- Command Builders ----------

    /**
     * Build a CH9329 frame to set the BLE device name.
     * Frame: 57 AB 00 23 &lt;LEN&gt; &lt;name_bytes&gt; &lt;checksum&gt;
     *
     * @param name UTF-8 name, 1-20 bytes after encoding; callers pass an already trimmed value
     * @return complete CH9329 frame including header and checksum
     * @throws IllegalArgumentException if {@link #validateName} rejects the name
     */
    public static byte[] buildSetNameCommand(String name) {
        NameError error = validateName(name);
        if (error != NameError.OK) {
            throw new IllegalArgumentException("Invalid BLE name (" + error + "): " + name);
        }
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);

        int totalLen = 5 + nameBytes.length + 1; // header(5) + name + checksum(1)
        byte[] frame = new byte[totalLen];

        // Header: 57 AB 00 23 LEN
        frame[0] = (byte) 0x57;
        frame[1] = (byte) 0xAB;
        frame[2] = 0x00;
        frame[3] = CMD_BLE_NAME;
        frame[4] = (byte) nameBytes.length;

        // Data: name bytes
        System.arraycopy(nameBytes, 0, frame, 5, nameBytes.length);

        // Checksum
        frame[totalLen - 1] = calculateChecksum(frame, totalLen - 1);

        // Debug: log the complete frame
        Log.d(TAG, "Built set name command for '" + name + "': " + frameToHex(frame));

        return frame;
    }

    /**
     * Build a CH9329 frame that restores the factory name and restarts the device.
     * Frame: 57 AB 00 31 01 00 34
     *
     * <p>A system-reset command with a single 0x00 payload byte tells the firmware to erase the
     * stored name before rebooting; without the payload it is a plain reboot.
     *
     * <p>Firmware reference: {@code usbd_compostie_km.c}, {@code case CMD_SYSTEM_RESET} — when
     * {@code data_len > 0 && pdata[0] == 0x00} it calls {@code BLE_NameConfig_Reset()} and
     * refreshes the advertising data before scheduling the reboot. {@code CH9329_SendResponse}
     * builds the reply as {@code cmd | 0x80} (0xB1) on success or {@code cmd | 0xC0} (0xF1)
     * carrying a status byte on failure (0xE9 = {@code STATUS_ERR_FLASH_ERASE}).
     */
    public static byte[] buildResetNameCommand() {
        byte[] frame = new byte[]{
                (byte) 0x57, (byte) 0xAB, 0x00, (byte) CMD_SYSTEM_RESET, 0x01, 0x00, 0x00
        };
        frame[frame.length - 1] = calculateChecksum(frame, frame.length - 1);
        Log.d(TAG, "Built reset name command: " + frameToHex(frame));
        return frame;
    }

    /**
     * Parse a CMD 0xA3 (success) or 0xE3 (error) set-name response frame.
     *
     * <pre>
     *   Success: 57 AB 00 A3 01 00 CS   (status 0x00 at index 5)
     *   Error  : 57 AB 00 E3 01 EE CS   (error code at index 5)
     * </pre>
     *
     * @return 0x00 for success, the error code byte, or -1 if the frame is invalid
     */
    public static int parseSetNameResponse(byte[] frame) {
        return parseConfigResponse(frame, CMD_BLE_NAME_RESPONSE, CMD_BLE_NAME_ERROR);
    }

    /**
     * Parse a CMD 0xB1 (success) or 0xF1 (error) factory-reset response frame.
     *
     * @return 0x00 for success, the error code byte, or -1 if the frame is invalid
     */
    public static int parseResetNameResponse(byte[] frame) {
        return parseConfigResponse(frame, CMD_SYSTEM_RESET_RESPONSE, CMD_SYSTEM_RESET_ERROR);
    }

    private static int parseConfigResponse(byte[] frame, int okCmd, int errorCmd) {
        if (frame == null || frame.length < 7) {
            Log.w(TAG, "parseConfigResponse: frame too short, length=" + (frame != null ? frame.length : 0));
            return -1;
        }

        // Validate header
        if ((frame[0] & 0xFF) != 0x57 || (frame[1] & 0xFF) != 0xAB || (frame[2] & 0xFF) != 0x00) {
            Log.w(TAG, "parseConfigResponse: invalid header");
            return -1;
        }

        int cmd = frame[3] & 0xFF;
        if (cmd != okCmd && cmd != errorCmd) {
            Log.w(TAG, "parseConfigResponse: unexpected CMD=0x" + String.format("%02X", cmd));
            return -1;
        }

        // Validate checksum
        if (!validChecksum(frame)) {
            Log.w(TAG, "parseConfigResponse: checksum mismatch, frame: " + frameToHex(frame));
            return -1;
        }

        int status = frame[5] & 0xFF;
        Log.d(TAG, "parseConfigResponse: cmd=0x" + String.format("%02X", cmd)
                + " status=0x" + String.format("%02X", status) + " frame: " + frameToHex(frame));

        // Frame layout: [0]=0x57 [1]=0xAB [2]=0x00 [3]=CMD [4]=LEN [5]=status/error [6]=checksum
        return status;
    }

    // ---------- Transport ----------

    /**
     * Send a set-BLE-name command.
     *
     * <p>The response is handled asynchronously via {@link Ch9329InboundParser.BleNameResponseListener}.
     * Callers should register a listener on {@link BluetoothService} before calling this method.
     */
    public static void setName(UsbSerialPort usbPort, BluetoothService bluetoothService, String name) {
        byte[] cmd = buildSetNameCommand(name);
        // The name is user-visible, not a secret, so logging it is fine.
        UsbModeManager.sendCommand(usbPort, bluetoothService, cmd, "Set BLE Name: " + name);
        Log.v(TAG, "Sent set BLE name command for: " + name + " (hex: " + frameToHex(cmd) + ")");
    }

    /**
     * Send a factory-name reset command. The device restarts about 500 ms later.
     */
    public static void resetName(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        UsbModeManager.sendCommand(usbPort, bluetoothService, buildResetNameCommand(),
                "Reset BLE name");
    }

    // ---------- Checksum ----------

    private static boolean validChecksum(byte[] frame) {
        if (frame.length < 6) return false;
        byte expected = calculateChecksum(frame, frame.length - 1);
        return expected == frame[frame.length - 1];
    }

    private static byte calculateChecksum(byte[] data, int length) {
        int sum = 0;
        for (int i = 0; i < length; i++) {
            sum += (data[i] & 0xFF);
        }
        return (byte) (sum & 0xFF);
    }

    /**
     * Get a human-readable error message for a firmware error code.
     *
     * @param errorCode one of the {@code ERROR_*} constants, or -1 for an invalid frame
     */
    public static String getErrorMessage(int errorCode) {
        if (errorCode < 0) {
            return "Invalid response frame";
        }
        switch (errorCode) {
            case ERROR_PARAM: return "Parameter error";
            case ERROR_FLASH_ERASE: return "Flash erase failed";
            case ERROR_FLASH_PROGRAM: return "Flash program failed";
            case ERROR_FLASH_VERIFY: return "Flash verification failed";
            case ERROR_UNSUPPORTED: return "Command not supported (BLE disabled)";
            default: return "Unknown error (0x" + String.format("%02X", errorCode & 0xFF) + ")";
        }
    }

    /**
     * Convert a byte array to hex string for logging.
     */
    private static String frameToHex(byte[] frame) {
        if (frame == null) return "null";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < frame.length; i++) {
            if (i > 0) sb.append(" ");
            sb.append(String.format("%02X", frame[i] & 0xFF));
        }
        return sb.toString();
    }
}
