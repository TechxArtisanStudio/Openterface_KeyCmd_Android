package com.openterface.keymod;

import android.util.Log;

import com.hoho.android.usbserial.driver.UsbSerialPort;

/**
 * Manages the BLE pairing PIN (security code) via CH9329 command 0x22.
 *
 * <p>The firmware stores a six-digit PIN in Flash and uses it as the passcode for the next
 * BLE pairing. The factory value is {@link #DEFAULT_PIN} (666666). The same command bytes are
 * handled on both transports: USB serial always, BLE only on an encrypted (bonded) link.
 *
 * <p>Protocol (firmware-defined CH9329 extension command 0x22):
 * <ul>
 *   <li>Read PIN (sub 0x07): 57 AB 00 22 01 07 CS
 *       → 57 AB 00 A2 07 00 [6 ASCII digits] CS</li>
 *   <li>Set PIN (sub 0x04): 57 AB 00 22 07 04 [6 ASCII digits] CS
 *       → 57 AB 00 A2 01 00 CS</li>
 *   <li>Bond status (sub 0x03): 57 AB 00 22 01 03 CS
 *       → 57 AB 00 A2 03 00 [bond count] [slot limit] CS</li>
 *   <li>Erase all bonds (sub 0x02): 57 AB 00 22 01 02 CS
 *       → 57 AB 00 A2 01 00 CS, then the device reboots (~500 ms)</li>
 * </ul>
 *
 * <p>Errors answer {@code 0xE2} with a single status byte. Setting or erasing does not echo
 * the PIN; a read is a separate, explicit request.
 */
public class PairingCodeManager {

    private static final String TAG = "PairingCodeManager";

    /** CH9329 command ID for BLE security / pairing management (same code on USB and BLE). */
    private static final int CMD_BLE_SECURITY = 0x22;
    /** CH9329 response command ID (CMD | 0x80). */
    static final int CMD_SECURITY_RESPONSE = 0xA2;
    /** CH9329 error command ID (CMD | 0xC0). */
    static final int CMD_SECURITY_ERROR = 0xE2;

    /** Sub-commands carried in the first payload byte. */
    private static final byte SUB_ERASE_ALL = 0x02;
    private static final byte SUB_BOND_STATUS = 0x03;
    private static final byte SUB_SET_PIN = 0x04;
    private static final byte SUB_GET_PIN = 0x07;

    /** Factory pairing PIN and the fixed length (six ASCII digits, 000000-999999). */
    public static final String DEFAULT_PIN = "666666";
    public static final int PIN_LENGTH = 6;

    /** Firmware status values. */
    public static final int STATUS_SUCCESS = 0x00;
    public static final int ERROR_UNSUPPORTED = 0xE3;
    public static final int ERROR_PARAM = 0xE5;
    public static final int ERROR_FLASH_ERASE = 0xE9;
    public static final int ERROR_FLASH_PROGRAM = 0xEA;
    public static final int ERROR_FLASH_VERIFY = 0xEB;

    private PairingCodeManager() {
    }

    // ---------- Data Classes ----------

    /**
     * Immutable snapshot of the pairing slot state.
     * Parsed from the CMD 0xA2 (sub 0x03) response.
     */
    public static class PairingStatus {
        /** Number of phones currently bonded to the device. */
        public final int bondCount;
        /** Configured pairing slot limit (1-4, 1 by default). */
        public final int slotLimit;

        PairingStatus(int bondCount, int slotLimit) {
            this.bondCount = bondCount;
            this.slotLimit = slotLimit;
        }

        public boolean isSlotFull() {
            return bondCount >= slotLimit;
        }

        @Override
        public String toString() {
            return "PairingStatus{bondCount=" + bondCount + ", slotLimit=" + slotLimit + '}';
        }
    }

    // ---------- Command Builders ----------

    /**
     * Build a CH9329 frame to read the effective pairing PIN.
     * Frame: 57 AB 00 22 01 07 CS
     */
    public static byte[] buildReadPinCommand() {
        return buildCommand(new byte[]{SUB_GET_PIN});
    }

    /**
     * Build a CH9329 frame to set a new pairing PIN.
     * Frame: 57 AB 00 22 07 04 [six ASCII digits] CS
     *
     * @param pin exactly six digits, 000000-999999
     * @throws IllegalArgumentException if the PIN is not six digits
     */
    public static byte[] buildSetPinCommand(String pin) {
        if (!isValidPin(pin)) {
            throw new IllegalArgumentException("Pairing PIN must be exactly six digits: " + pin);
        }
        byte[] payload = new byte[1 + PIN_LENGTH];
        payload[0] = SUB_SET_PIN;
        for (int i = 0; i < PIN_LENGTH; i++) {
            payload[1 + i] = (byte) pin.charAt(i);
        }
        return buildCommand(payload);
    }

    /**
     * Build a CH9329 frame to read the bond count and slot limit.
     * Frame: 57 AB 00 22 01 03 CS
     */
    public static byte[] buildGetStatusCommand() {
        return buildCommand(new byte[]{SUB_BOND_STATUS});
    }

    /**
     * Build a CH9329 frame to erase every bond, clear the PIN override, restore one slot and
     * restart the device.
     * Frame: 57 AB 00 22 01 02 CS
     */
    public static byte[] buildEraseAllCommand() {
        return buildCommand(new byte[]{SUB_ERASE_ALL});
    }

    /**
     * Build a CH9329 command frame with header 57 AB 00 CMD LEN + data + checksum.
     */
    private static byte[] buildCommand(byte[] data) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("Security payload must not be empty");
        }
        int dataLen = data.length;
        int totalLen = 5 + dataLen + 1;
        byte[] frame = new byte[totalLen];

        frame[0] = (byte) 0x57;
        frame[1] = (byte) 0xAB;
        frame[2] = 0x00;
        frame[3] = (byte) CMD_BLE_SECURITY;
        frame[4] = (byte) dataLen;

        if (dataLen > 0) {
            System.arraycopy(data, 0, frame, 5, dataLen);
        }

        frame[totalLen - 1] = calculateChecksum(frame, totalLen - 1);
        // Log only the sub-command and length: sub 0x04 carries the pairing PIN in ASCII.
        Log.d(TAG, "Built CMD 0x22 sub 0x" + String.format("%02X", data[0] & 0xFF)
                + " len=" + dataLen);
        return frame;
    }

    // ---------- Response Parsers ----------

    /**
     * Parse a CMD 0xA2 (sub 0x07) PIN response.
     *
     * Expected frame: 57 AB 00 A2 07 00 [6 ASCII digits] CS (13 bytes)
     *
     * @return the six-digit PIN, or {@code null} if the frame is invalid or carries an error
     */
    public static String parsePinResponse(byte[] frame) {
        if (!validEnvelope(frame, CMD_SECURITY_RESPONSE)) {
            return null;
        }
        if ((frame[4] & 0xFF) != 7) {
            Log.w(TAG, "parsePinResponse: unexpected payload length " + (frame[4] & 0xFF));
            return null;
        }
        if ((frame[5] & 0xFF) != STATUS_SUCCESS) {
            Log.w(TAG, "parsePinResponse: error status=0x" + String.format("%02X", frame[5] & 0xFF));
            return null;
        }
        StringBuilder pin = new StringBuilder(PIN_LENGTH);
        for (int i = 0; i < PIN_LENGTH; i++) {
            char c = (char) (frame[6 + i] & 0xFF);
            if (c < '0' || c > '9') {
                Log.w(TAG, "parsePinResponse: non-digit byte 0x" + String.format("%02X", frame[6 + i] & 0xFF));
                return null;
            }
            pin.append(c);
        }
        Log.d(TAG, "parsePinResponse: read PIN from device");
        return pin.toString();
    }

    /**
     * Parse a CMD 0xA2 (sub 0x03) bond status response.
     *
     * Expected frame: 57 AB 00 A2 03 00 [bond count] [slot limit] CS (9 bytes)
     *
     * @return the parsed status, or {@code null} if the frame is invalid or carries an error
     */
    public static PairingStatus parseStatusResponse(byte[] frame) {
        if (!validEnvelope(frame, CMD_SECURITY_RESPONSE)) {
            return null;
        }
        if ((frame[4] & 0xFF) != 3) {
            Log.w(TAG, "parseStatusResponse: unexpected payload length " + (frame[4] & 0xFF));
            return null;
        }
        if ((frame[5] & 0xFF) != STATUS_SUCCESS) {
            Log.w(TAG, "parseStatusResponse: error status=0x" + String.format("%02X", frame[5] & 0xFF));
            return null;
        }
        PairingStatus status = new PairingStatus(frame[6] & 0xFF, frame[7] & 0xFF);
        Log.d(TAG, "parseStatusResponse: " + status);
        return status;
    }

    /**
     * Parse the status byte of a CMD 0xA2 (success) or 0xE2 (error) frame.
     *
     * @return the status code (0x00 for success), or -1 if the frame is invalid
     */
    public static int parseCommandStatus(byte[] frame) {
        if (frame == null || frame.length < 7) {
            Log.w(TAG, "parseCommandStatus: frame too short, length="
                    + (frame != null ? frame.length : 0));
            return -1;
        }
        int cmd = frame[3] & 0xFF;
        if (cmd != CMD_SECURITY_RESPONSE && cmd != CMD_SECURITY_ERROR) {
            Log.w(TAG, "parseCommandStatus: wrong CMD=0x" + String.format("%02X", cmd));
            return -1;
        }
        if (!validEnvelope(frame, cmd)) {
            return -1;
        }
        int status = frame[5] & 0xFF;
        Log.d(TAG, "parseCommandStatus: cmd=0x" + String.format("%02X", cmd)
                + " status=0x" + String.format("%02X", status));
        return status;
    }

    // ---------- Transport ----------

    /** Send a read-PIN command (USB serial when a port is open, otherwise BLE). */
    public static void readPin(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        UsbModeManager.sendCommand(usbPort, bluetoothService, buildReadPinCommand(),
                "Read pairing PIN");
    }

    /** Send a bond-status command. */
    public static void readStatus(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        UsbModeManager.sendCommand(usbPort, bluetoothService, buildGetStatusCommand(),
                "Read pairing status");
    }

    /** Send a set-PIN command. The payload is kept out of logcat. */
    public static void setPin(UsbSerialPort usbPort, BluetoothService bluetoothService, String pin) {
        UsbModeManager.sendCommand(usbPort, bluetoothService, buildSetPinCommand(pin),
                "Set pairing PIN", true);
    }

    /** Send an erase-all-bonds (factory reset) command. The device restarts afterwards. */
    public static void eraseAll(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        UsbModeManager.sendCommand(usbPort, bluetoothService, buildEraseAllCommand(),
                "Erase all pairings");
    }

    // ---------- PIN Utilities ----------

    /** True when the PIN is exactly six ASCII digits. */
    public static boolean isValidPin(String pin) {
        if (pin == null || pin.length() != PIN_LENGTH) {
            return false;
        }
        for (int i = 0; i < PIN_LENGTH; i++) {
            char c = pin.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** True when the PIN is the factory value, i.e. no override is stored on the device. */
    public static boolean isDefaultPin(String pin) {
        return DEFAULT_PIN.equals(pin);
    }

    /** Masked representation shown until the user reveals the PIN. */
    public static String maskPin(String pin) {
        int length = pin != null ? pin.length() : PIN_LENGTH;
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append('\u2022'); // bullet
        }
        return sb.toString();
    }

    /** Get a human-readable error message for a firmware error code. */
    public static String getErrorMessage(int errorCode) {
        if (errorCode < 0) {
            return "Invalid response frame";
        }
        switch (errorCode) {
            case ERROR_UNSUPPORTED: return "Firmware does not support pairing commands";
            case ERROR_PARAM: return "Parameter error";
            case ERROR_FLASH_ERASE: return "Flash erase failed";
            case ERROR_FLASH_PROGRAM: return "Flash program failed";
            case ERROR_FLASH_VERIFY: return "Flash verification failed";
            default: return "Unknown error (0x" + String.format("%02X", errorCode & 0xFF) + ")";
        }
    }

    // ---------- Checksum ----------

    private static boolean validEnvelope(byte[] frame, int expectedCmd) {
        if (frame == null || frame.length < 6) {
            return false;
        }
        if ((frame[0] & 0xFF) != 0x57 || (frame[1] & 0xFF) != 0xAB || (frame[2] & 0xFF) != 0x00) {
            return false;
        }
        if ((frame[3] & 0xFF) != expectedCmd) {
            return false;
        }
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
}