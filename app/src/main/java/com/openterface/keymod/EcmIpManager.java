package com.openterface.keymod;

import android.util.Log;

import com.hoho.android.usbserial.driver.UsbSerialPort;

/**
 * Manages ECM (Ethernet Control Model) IP configuration via CH9329 commands.
 *
 * <p>ECM configuration lives in the CH9329 extension command space and uses the same
 * command bytes on both transports (USB serial and BLE), so no transport sniffing is
 * needed. The older BLE-Eth aliases (0x22/0x23) are deprecated on the firmware side and
 * must not be used here: 0x22/0x23 belong to BLE security / BLE name on the CH9329 channel.
 *
 * <p>Protocol:
 * <ul>
 *   <li>SET All (0x26, sub 0x00): 57 AB 00 26 15 00 [host_ip(4)][dev_ip(4)][subnet(4)][target_host_ip(4)][target_dev_ip(4)] CS
 *       → Response: 57 AB 00 A6 01 00 CS</li>
 *   <li>GET All (0x27, sub 0x00): 57 AB 00 27 01 00 CS
 *       → Response: 57 AB 00 A7 15 00 [host_ip(4)][dev_ip(4)][subnet(4)][target_host_ip(4)][target_dev_ip(4)] CS</li>
 *   <li>Reset (0x26, sub 0x03): 57 AB 00 26 01 03 CS → Response: 57 AB 00 A6 01 00 CS</li>
 * </ul>
 *
 * <p>A successful SET is acknowledged before the firmware writes Flash, and any change to
 * the host/target subnet re-enumerates the corresponding USB ECM interface (~1.5s), so the
 * caller should re-read the configuration after the response instead of trusting local state.
 */
public class EcmIpManager {

    private static final String TAG = "EcmIpManager";

    /** CH9329 ECM command IDs (same code on USB serial and BLE). */
    private static final int CMD_SET_ECM_IP = 0x26;
    private static final int CMD_GET_ECM_IP = 0x27;

    /** CH9329 response command IDs (CMD | 0x80 for success, CMD | 0xC0 for error). */
    static final int CMD_SET_ECM_IP_RESPONSE = 0xA6;  // 0x26 | 0x80
    static final int CMD_GET_ECM_IP_RESPONSE = 0xA7;  // 0x27 | 0x80
    static final int CMD_ECM_SET_ERROR = 0xE6;        // 0x26 | 0xC0 (SET error)
    static final int CMD_ECM_GET_ERROR = 0xE7;        // 0x27 | 0xC0 (GET error)

    /** Sub-commands for SET (0x26). */
    private static final byte SUB_SET_ALL = 0x00;       // 1 + 20 bytes payload
    private static final byte SUB_RESET_DEFAULT = 0x03; // 1 byte payload

    /** Sub-commands for GET (0x27). */
    private static final byte SUB_GET_ALL = 0x00; // 21 bytes response

    /** Firmware error codes. */
    public static final int STATUS_SUCCESS = 0x00;
    public static final int ERROR_PARAM = 0xE5;
    public static final int ERROR_FLASH_ERASE = 0xE9;
    public static final int ERROR_FLASH_PROGRAM = 0xEA;
    public static final int ERROR_FLASH_VERIFY = 0xEB;
    public static final int ERROR_UNSUPPORTED = 0xE3;

    /** Default IP configuration (factory reset values). */
    public static final String DEFAULT_HOST_IP = "192.168.20.1";
    public static final String DEFAULT_DEV_IP = "192.168.20.3";
    public static final String DEFAULT_SUBNET_MASK = "255.255.255.0";
    public static final String DEFAULT_TARGET_HOST_IP = "192.168.20.2";
    public static final String DEFAULT_TARGET_DEV_IP = "192.168.20.5";

    private EcmIpManager() {
    }

    // ---------- Data Classes ----------

    /**
     * Immutable snapshot of the ECM IP configuration.
     * Parsed from CMD 0xA7 GET response frame.
     */
    public static class EcmIpConfig {
        public final String hostIp;          // Host IP (e.g., 192.168.20.1)
        public final String devIp;           // Device IP on host side (e.g., 192.168.20.3)
        public final String subnetMask;      // Subnet mask (e.g., 255.255.255.0)
        public final String targetHostIp;    // Target host IP (e.g., 192.168.20.2)
        public final String targetDevIp;     // Target device IP (e.g., 192.168.20.5)

        EcmIpConfig(String hostIp, String devIp, String subnetMask,
                    String targetHostIp, String targetDevIp) {
            this.hostIp = hostIp;
            this.devIp = devIp;
            this.subnetMask = subnetMask;
            this.targetHostIp = targetHostIp;
            this.targetDevIp = targetDevIp;
        }

        @Override
        public String toString() {
            return "EcmIpConfig{hostIp='" + hostIp + "', devIp='" + devIp
                    + "', subnetMask='" + subnetMask + "', targetHostIp='" + targetHostIp
                    + "', targetDevIp='" + targetDevIp + "'}";
        }
    }

    // ---------- Command Builders ----------

    /**
     * Build a CH9329 frame to read all ECM IP configuration.
     * Frame: 57 AB 00 27 01 00 CS  (LEN=1, subcmd=0x00)
     */
    public static byte[] buildGetAllCommand() {
        return buildCommand(CMD_GET_ECM_IP, new byte[]{SUB_GET_ALL});
    }

    /**
     * Build a CH9329 frame to set all ECM IP addresses at once.
     * Frame: 57 AB 00 26 15 00 [host_ip(4)][dev_ip(4)][subnet(4)][target_host_ip(4)][target_dev_ip(4)] CS
     *
     * @param config EcmIpConfig with all 5 IP addresses
     * @return complete CH9329 frame including header and checksum
     * @throws IllegalArgumentException if any IP is invalid
     */
    public static byte[] buildSetAllCommand(EcmIpConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("EcmIpConfig cannot be null");
        }
        validateIp(config.hostIp, "Host IP");
        validateIp(config.devIp, "Device IP");
        validateIp(config.subnetMask, "Subnet Mask");
        validateIp(config.targetHostIp, "Target Host IP");
        validateIp(config.targetDevIp, "Target Device IP");

        byte[] payload = new byte[21]; // 1 subcmd + 5*4 IP bytes
        payload[0] = SUB_SET_ALL;
        System.arraycopy(ipToBytes(config.hostIp), 0, payload, 1, 4);
        System.arraycopy(ipToBytes(config.devIp), 0, payload, 5, 4);
        System.arraycopy(ipToBytes(config.subnetMask), 0, payload, 9, 4);
        System.arraycopy(ipToBytes(config.targetHostIp), 0, payload, 13, 4);
        System.arraycopy(ipToBytes(config.targetDevIp), 0, payload, 17, 4);

        return buildCommand(CMD_SET_ECM_IP, payload);
    }

    /**
     * Build a CH9329 frame to reset all ECM IP addresses to factory defaults.
     * Frame: 57 AB 00 26 01 03 CS  (LEN=1, subcmd=0x03)
     */
    public static byte[] buildResetCommand() {
        return buildCommand(CMD_SET_ECM_IP, new byte[]{SUB_RESET_DEFAULT});
    }

    /**
     * Build a CH9329 command frame with header 57 AB 00 CMD LEN + data + checksum.
     */
    private static byte[] buildCommand(int cmd, byte[] data) {
        int dataLen = data != null ? data.length : 0;
        int totalLen = 5 + dataLen + 1; // header + data + checksum
        byte[] frame = new byte[totalLen];

        // Header: 57 AB 00 CMD LEN
        frame[0] = (byte) 0x57;
        frame[1] = (byte) 0xAB;
        frame[2] = 0x00;
        frame[3] = (byte) cmd;
        frame[4] = (byte) dataLen;

        // Data
        if (dataLen > 0) {
            System.arraycopy(data, 0, frame, 5, dataLen);
        }

        // Checksum
        frame[totalLen - 1] = calculateChecksum(frame, totalLen - 1);

        Log.d(TAG, "Built CMD 0x" + String.format("%02X", cmd) + " frame: " + frameToHex(frame));

        return frame;
    }

    // ---------- Response Parsers ----------

    /**
     * Parse a CMD 0xA7 GET All response frame.
     *
     * Expected frame: 57 AB 00 A7 15 00 [host_ip(4)][dev_ip(4)][subnet(4)][target_host_ip(4)][target_dev_ip(4)] CS
     * Total: 27 bytes
     *
     * @return EcmIpConfig or null if frame is invalid
     */
    public static EcmIpConfig parseGetAllResponse(byte[] frame) {
        if (frame == null || frame.length < 27) {
            Log.w(TAG, "parseGetAllResponse: frame too short, length=" + (frame != null ? frame.length : 0));
            return null;
        }

        // Validate header
        if ((frame[0] & 0xFF) != 0x57 || (frame[1] & 0xFF) != 0xAB || (frame[2] & 0xFF) != 0x00) {
            Log.w(TAG, "parseGetAllResponse: invalid header");
            return null;
        }

        int cmd = frame[3] & 0xFF;
        if (cmd != CMD_GET_ECM_IP_RESPONSE) {
            Log.w(TAG, "parseGetAllResponse: wrong CMD=0x" + String.format("%02X", cmd));
            return null;
        }

        // Validate checksum
        if (!validChecksum(frame)) {
            Log.w(TAG, "parseGetAllResponse: checksum mismatch, frame: " + frameToHex(frame));
            return null;
        }

        int status = frame[5] & 0xFF;
        if (status != STATUS_SUCCESS) {
            Log.w(TAG, "parseGetAllResponse: error status=0x" + String.format("%02X", status));
            return null;
        }

        // Parse 5 IP addresses (4 bytes each) starting at offset 6
        String hostIp = bytesToIp(frame, 6);
        String devIp = bytesToIp(frame, 10);
        String subnetMask = bytesToIp(frame, 14);
        String targetHostIp = bytesToIp(frame, 18);
        String targetDevIp = bytesToIp(frame, 22);

        Log.d(TAG, "parseGetAllResponse: " + hostIp + ", " + devIp + ", " + subnetMask
                + ", " + targetHostIp + ", " + targetDevIp);

        return new EcmIpConfig(hostIp, devIp, subnetMask, targetHostIp, targetDevIp);
    }

    /**
     * Parse a CMD 0xA6 SET response frame.
     *
     * Expected frame: 57 AB 00 A6 01 00 CS  (7 bytes, status=0x00 at index 5)
     *
     * @return status code (0x00 for success, or error code), -1 if frame is invalid
     */
    public static int parseSetResponse(byte[] frame) {
        if (frame == null || frame.length < 7) {
            Log.w(TAG, "parseSetResponse: frame too short, length=" + (frame != null ? frame.length : 0));
            return -1;
        }

        // Validate header
        if ((frame[0] & 0xFF) != 0x57 || (frame[1] & 0xFF) != 0xAB || (frame[2] & 0xFF) != 0x00) {
            Log.w(TAG, "parseSetResponse: invalid header");
            return -1;
        }

        int cmd = frame[3] & 0xFF;
        if (cmd != CMD_SET_ECM_IP_RESPONSE) {
            Log.w(TAG, "parseSetResponse: wrong CMD=0x" + String.format("%02X", cmd));
            return -1;
        }

        // Validate checksum
        if (!validChecksum(frame)) {
            Log.w(TAG, "parseSetResponse: checksum mismatch, frame: " + frameToHex(frame));
            return -1;
        }

        int status = frame[5] & 0xFF;
        Log.d(TAG, "parseSetResponse: status=0x" + String.format("%02X", status));

        return status;
    }

    // ---------- Transport ----------

    /**
     * Send a get-all ECM IP command (USB serial when a port is open, otherwise BLE).
     */
    public static void getAll(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        byte[] cmd = buildGetAllCommand();
        Log.d(TAG, "getAll: bleConnected=" + (bluetoothService != null && bluetoothService.isConnected()));
        UsbModeManager.sendCommand(usbPort, bluetoothService, cmd, "Get ECM IP Config");
    }

    /**
     * Send a set-all ECM IP command (USB serial when a port is open, otherwise BLE).
     */
    public static void setAll(UsbSerialPort usbPort, BluetoothService bluetoothService, EcmIpConfig config) {
        byte[] cmd = buildSetAllCommand(config);
        UsbModeManager.sendCommand(usbPort, bluetoothService, cmd, "Set ECM IP Config: " + config);
    }

    /**
     * Send a reset-to-defaults ECM IP command (USB serial when a port is open, otherwise BLE).
     */
    public static void resetToDefaults(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        byte[] cmd = buildResetCommand();
        UsbModeManager.sendCommand(usbPort, bluetoothService, cmd, "Reset ECM IP to Defaults");
    }

    // ---------- IP Utilities ----------

    /**
     * Convert IP string to 4-byte array (big-endian / network byte order).
     * "192.168.20.1" -> [0xC0, 0xA8, 0x14, 0x01]
     */
    public static byte[] ipToBytes(String ip) {
        if (ip == null || ip.isEmpty()) {
            throw new IllegalArgumentException("IP cannot be null or empty");
        }
        String[] parts = ip.split("\\.");
        if (parts.length != 4) {
            throw new IllegalArgumentException("Invalid IP format: " + ip);
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            int val = Integer.parseInt(parts[i]);
            if (val < 0 || val > 255) {
                throw new IllegalArgumentException("Invalid IP octet: " + parts[i]);
            }
            bytes[i] = (byte) val;
        }
        return bytes;
    }

    /**
     * Convert 4-byte array to IP string (big-endian).
     * [0xC0, 0xA8, 0x14, 0x01] -> "192.168.20.1"
     */
    public static String bytesToIp(byte[] bytes) {
        return bytesToIp(bytes, 0);
    }

    private static String bytesToIp(byte[] bytes, int offset) {
        return String.format("%d.%d.%d.%d",
                bytes[offset] & 0xFF,
                bytes[offset + 1] & 0xFF,
                bytes[offset + 2] & 0xFF,
                bytes[offset + 3] & 0xFF);
    }

    /**
     * Simple IP format validation (IPv4 dotted decimal).
     */
    public static boolean isValidIp(String ip) {
        if (ip == null || ip.isEmpty()) return false;
        String pattern = "^((25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$";
        return ip.matches(pattern);
    }

    private static void validateIp(String ip, String fieldName) {
        if (!isValidIp(ip)) {
            throw new IllegalArgumentException("Invalid " + fieldName + ": " + ip);
        }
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
            case ERROR_UNSUPPORTED: return "ECM not supported (firmware built without ECM)";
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