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
 * After a successful write, the firmware automatically reboots.
 * The response is sent before reboot, so the host receives confirmation
 * before the device disconnects.
 */
public class BleNameManager {

    private static final String TAG = "BleNameManager";

    /** CH9329 command ID for BLE device name management. */
    private static final int CMD_BLE_NAME = 0x23;
    /** CH9329 response command ID (CMD | 0x80). */
    static final int CMD_BLE_NAME_RESPONSE = 0xA3;
    /** CH9329 error command ID (CMD | 0xC0). */
    static final int CMD_BLE_NAME_ERROR = 0xE3;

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

    // ---------- Command Builders ----------

    /**
     * Build a CH9329 frame to set the BLE device name.
     * Frame: 57 AB 00 23 &lt;LEN&gt; &lt;name_bytes&gt; &lt;checksum&gt;
     *
     * @param name UTF-8 name, 1-20 bytes after encoding
     * @return complete CH9329 frame including header and checksum
     * @throws IllegalArgumentException if name is null, empty, or too long
     */
    public static byte[] buildSetNameCommand(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("BLE name cannot be null or empty");
        }
        byte[] nameBytes = name.trim().getBytes(StandardCharsets.UTF_8);
        if (nameBytes.length > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "BLE name too long: " + nameBytes.length + " bytes (max " + MAX_NAME_LENGTH + ")");
        }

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
     * Parse a CMD 0xA3 (success) or 0xE3 (error) response frame.
     *
     * Success frame: 57 AB 00 A3 01 00 CS  (7 bytes, status=0x00 at index 5)
     * Error frame:   57 AB 00 E3 01 <err> CS  (7 bytes, error code at index 5)
     *
     * @return 0x00 for success, or the error code byte
     * @return -1 if the frame is invalid
     */
    public static int parseSetNameResponse(byte[] frame) {
        if (frame == null || frame.length < 7) {
            Log.w(TAG, "parseSetNameResponse: frame too short, length=" + (frame != null ? frame.length : 0));
            return -1;
        }

        // Validate header
        if ((frame[0] & 0xFF) != 0x57 || (frame[1] & 0xFF) != 0xAB || (frame[2] & 0xFF) != 0x00) {
            Log.w(TAG, "parseSetNameResponse: invalid header");
            return -1;
        }

        int cmd = frame[3] & 0xFF;
        if (cmd != CMD_BLE_NAME_RESPONSE && cmd != CMD_BLE_NAME_ERROR) {
            Log.w(TAG, "parseSetNameResponse: wrong CMD=0x" + String.format("%02X", cmd));
            return -1;
        }

        // Validate checksum
        if (!validChecksum(frame)) {
            Log.w(TAG, "parseSetNameResponse: checksum mismatch, frame: " + frameToHex(frame));
            return -1;
        }

        int status = frame[5] & 0xFF;
        Log.d(TAG, "parseSetNameResponse: status=0x" + String.format("%02X", status) + " frame: " + frameToHex(frame));

        // Status/error byte is at frame[5] (index 5), NOT frame[6] (which is the checksum)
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
        UsbModeManager.sendCommand(usbPort, bluetoothService, cmd, "Set BLE Name: " + name);
        Log.v(TAG, "Sent set BLE name command for: " + name + " (hex: " + frameToHex(cmd) + ")");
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
