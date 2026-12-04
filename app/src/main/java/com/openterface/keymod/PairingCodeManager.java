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
 *   <li>Issue invite (sub 0x0A): 57 AB 00 22 03 0A [TTL lo] [TTL hi] CS
 *       → 57 AB 00 A2 09 00 [6 ASCII digits] [TTL lo] [TTL hi] CS</li>
 *   <li>Cancel invite (sub 0x0B): 57 AB 00 22 01 0B CS → 57 AB 00 A2 01 00 CS</li>
 *   <li>Invite status (sub 0x0C): 57 AB 00 22 01 0C CS
 *       → 57 AB 00 A2 04 00 [active] [remaining lo] [remaining hi] CS</li>
 * </ul>
 *
 * <p>Errors answer {@code 0xE2} with a single status byte. Setting or erasing does not echo
 * the PIN; a read is a separate, explicit request.
 *
 * <p>An invite code is handed to one phone for one pairing: it lives in the device's RAM, is
 * consumed by the first successful pairing, and never replaces the stored PIN. While it is
 * valid the device keeps advertising and accepts an incoming phone, which disconnects the
 * current owner — this is a handover, not shared control.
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
    private static final byte SUB_SET_SLOT_LIMIT = 0x05;
    private static final byte SUB_GET_PIN = 0x07;
    private static final byte SUB_INVITE_ISSUE = 0x0A;
    private static final byte SUB_INVITE_CANCEL = 0x0B;
    private static final byte SUB_INVITE_STATUS = 0x0C;

    /** Factory pairing PIN and the fixed length (six ASCII digits, 000000-999999). */
    public static final String DEFAULT_PIN = "666666";
    public static final int PIN_LENGTH = 6;

    /** Invite lifetime: the firmware clamps requests to 30-600 s, 300 s by default. */
    public static final int DEFAULT_INVITE_TTL_SECONDS = 300;
    public static final int MIN_INVITE_TTL_SECONDS = 30;
    public static final int MAX_INVITE_TTL_SECONDS = 600;

    /** Value of the "active" byte in a CMD 0xA2 (sub 0x0C) invite status response. */
    public static final int INVITE_ACTIVE = 0x01;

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

    /**
     * One-time invite code returned by the CMD 0x22 sub 0x0A response.
     *
     * <p>The firmware reveals the code exactly once, at issue time; it is kept in RAM, so the
     * app has to hold it for the lifetime of the share window.
     */
    public static final class InviteCode {
        /** Six ASCII digits, 000000-999999. */
        public final String code;
        /** Effective lifetime in seconds, after the firmware clamp (30-600). */
        public final int ttlSeconds;

        InviteCode(String code, int ttlSeconds) {
            this.code = code;
            this.ttlSeconds = ttlSeconds;
        }

        @Override
        public String toString() {
            // Never print the code itself: it is a short-lived credential.
            return "InviteCode{ttlSeconds=" + ttlSeconds + '}';
        }
    }

    /**
     * Snapshot of the outstanding invite, parsed from the CMD 0xA2 (sub 0x0C) response.
     */
    public static final class InviteStatus {
        /** True while the code is still valid and the share window is open. */
        public final boolean active;
        /** Seconds left before the code expires; 0 when inactive. */
        public final int remainingSeconds;

        InviteStatus(boolean active, int remainingSeconds) {
            this.active = active;
            this.remainingSeconds = remainingSeconds;
        }

        @Override
        public String toString() {
            return "InviteStatus{active=" + active + ", remainingSeconds=" + remainingSeconds + '}';
        }
    }

    /**
     * The invite this process issued, kept so the panel can show it again after being reopened.
     *
     * <p>The firmware reveals the digits exactly once, at issue time; without this memory a
     * dismissed-and-reopened panel could only show "------" (or nothing at all when the status
     * query is unsupported), which makes a live code look cancelled. It stays in RAM only — a
     * single-use code is worthless once the process is gone.
     */
    public static final class IssuedInvite {
        /** Six ASCII digits, 000000-999999. */
        public final String code;
        /** Wall-clock deadline in {@link System#currentTimeMillis()} terms. */
        public final long deadlineMs;
        /** Device the code was issued for (BLE MAC), or null for a USB-only session. */
        public final String deviceKey;

        IssuedInvite(String code, long deadlineMs, String deviceKey) {
            this.code = code;
            this.deadlineMs = deadlineMs;
            this.deviceKey = deviceKey;
        }

        @Override
        public String toString() {
            // Never print the code itself: it is a short-lived credential.
            return "IssuedInvite{deadlineMs=" + deadlineMs + '}';
        }
    }

    private static IssuedInvite issuedInvite;

    /** Wall-clock end of the window in which this process may reclaim the link on purpose. */
    private static long reclaimUntilMs = 0L;

    /**
     * Remember the code this process just issued.
     *
     * <p>A {@code null} code only pushes the deadline forward: the digits are issued once, so a
     * later status probe can refresh the lifetime without erasing them.
     */
    public static synchronized void rememberInvite(String deviceKey, String code,
                                                   long deadlineMs) {
        boolean sameDevice = issuedInvite != null && (issuedInvite.deviceKey == null
                ? deviceKey == null
                : issuedInvite.deviceKey.equals(deviceKey));
        String kept = code != null ? code : (sameDevice ? issuedInvite.code : null);
        issuedInvite = new IssuedInvite(kept, deadlineMs, deviceKey);
    }

    /**
     * The remembered invite for {@code deviceKey} while it still has time left, otherwise
     * {@code null}. An entry whose lifetime ran out is dropped here so a stale code is never
     * shown, and a code issued for another device is ignored rather than carried over.
     */
    public static synchronized IssuedInvite getIssuedInvite(String deviceKey) {
        if (issuedInvite == null) {
            return null;
        }
        boolean sameDevice = issuedInvite.deviceKey == null
                ? deviceKey == null
                : issuedInvite.deviceKey.equals(deviceKey);
        if (!sameDevice) {
            return null;
        }
        if (issuedInvite.code == null
                || issuedInvite.deadlineMs <= System.currentTimeMillis()) {
            issuedInvite = null;
            return null;
        }
        return issuedInvite;
    }

    /** Drop the remembered invite: the code was cancelled, consumed or has expired. */
    public static synchronized void forgetIssuedInvite() {
        issuedInvite = null;
        reclaimUntilMs = 0L;
    }

    /**
     * Let this process take the link back on purpose for a short window.
     *
     * <p>The handover guard keeps every <em>implicit</em> reconnect out. An explicit tap in the
     * pairing panel (cancel the code, issue a fresh one) still needs a live link, so that one path
     * has to win the race back. The window keeps the guard honest: it closes on its own, so a
     * forgotten tap cannot leave reconnects enabled for the rest of the code's lifetime.
     */
    public static synchronized void allowLinkReclaim(long windowMs) {
        reclaimUntilMs = Math.max(reclaimUntilMs, System.currentTimeMillis() + windowMs);
    }

    private static synchronized boolean reclaimAllowed() {
        return reclaimUntilMs > System.currentTimeMillis();
    }

    /**
     * Wall-clock end of the window in which reconnecting must wait.
     *
     * <p>Erasing the pairing table only helps while nothing reconnects: the device reboots with an
     * empty table, and the very next link re-pairs with the phone's still stored bond and writes a
     * fresh record straight back. Waiting out this window is what makes the empty table visible.
     */
    private static long reconnectPausedUntilMs = 0L;

    /**
     * Hold every automatic reconnect for {@code windowMs}, e.g. right after a pairing reset.
     * {@code 0} clears the window, so the pause always describes the latest reset only.
     */
    public static synchronized void pauseReconnectFor(long windowMs) {
        reconnectPausedUntilMs = System.currentTimeMillis() + Math.max(0L, windowMs);
    }

    /** Milliseconds left of the pause, {@code 0} when reconnecting is allowed again. */
    public static synchronized long reconnectPauseRemainingMs() {
        long remaining = reconnectPausedUntilMs - System.currentTimeMillis();
        if (remaining <= 0L) {
            reconnectPausedUntilMs = 0L;
            return 0L;
        }
        return remaining;
    }

    /**
     * True while this process holds an unexpired invite. The device is then being handed over to
     * another phone, so the previous owner must not race the incoming phone for the link: an
     * automatic reconnect would tear the newcomer's pairing down and look like a device refusal.
     */
    public static synchronized boolean isHandoverPending() {
        if (reclaimAllowed()) {
            return false;
        }
        return issuedInvite != null
                && issuedInvite.deadlineMs > System.currentTimeMillis();
    }

    /**
     * True when the outstanding invite belongs to {@code deviceKey}. Used by the paths that would
     * otherwise reconnect on their own (send retry, auto-connect): those must stay quiet for the
     * handed-over device but may still reach a different one.
     */
    public static synchronized boolean isHandoverPendingFor(String deviceKey) {
        if (reclaimAllowed() || issuedInvite == null
                || issuedInvite.deadlineMs <= System.currentTimeMillis()) {
            return false;
        }
        return issuedInvite.deviceKey == null
                || issuedInvite.deviceKey.equalsIgnoreCase(deviceKey);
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
     * Build a CH9329 frame to set the pairing slot limit (1-4).
     * Frame: 57 AB 00 22 02 05 [slotLimit] CS
     */
    public static byte[] buildSetSlotLimitCommand(int slotLimit) {
        if (slotLimit < 1 || slotLimit > 4) {
            throw new IllegalArgumentException("Slot limit must be 1-4: " + slotLimit);
        }
        return buildCommand(new byte[]{
                SUB_SET_SLOT_LIMIT, (byte) (slotLimit & 0xFF)
        });
    }

    /**
     * Build a CH9329 frame to issue a one-time invite code.
     * Frame: 57 AB 00 22 03 0A [TTL lo] [TTL hi] CS
     *
     * <p>The frame carries only the lifetime; the six-digit code comes back in the response.
     * {@code ttlSeconds} is clamped here as well so the frame states what the device will use.
     */
    public static byte[] buildIssueInviteCommand(int ttlSeconds) {
        int ttl = clampInviteTtl(ttlSeconds);
        return buildCommand(new byte[]{
                SUB_INVITE_ISSUE, (byte) (ttl & 0xFF), (byte) ((ttl >> 8) & 0xFF)
        });
    }

    /**
     * Build a CH9329 frame to cancel the outstanding invite and close the share window.
     * Frame: 57 AB 00 22 01 0B CS
     */
    public static byte[] buildCancelInviteCommand() {
        return buildCommand(new byte[]{SUB_INVITE_CANCEL});
    }

    /**
     * Build a CH9329 frame to read the outstanding invite state.
     * Frame: 57 AB 00 22 01 0C CS
     */
    public static byte[] buildReadInviteStatusCommand() {
        return buildCommand(new byte[]{SUB_INVITE_STATUS});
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
        String pin = readAsciiDigits(frame, 6);
        if (pin == null) {
            return null;
        }
        Log.d(TAG, "parsePinResponse: read PIN from device");
        return pin;
    }

    /**
     * Parse a CMD 0xA2 (sub 0x0A) invite-issue response.
     *
     * Expected frame: 57 AB 00 A2 09 00 [6 ASCII digits] [TTL lo] [TTL hi] CS (15 bytes)
     *
     * @return the issued code and its lifetime, or {@code null} if the frame is invalid
     */
    public static InviteCode parseInviteIssueResponse(byte[] frame) {
        if (!validEnvelope(frame, CMD_SECURITY_RESPONSE)) {
            return null;
        }
        if ((frame[4] & 0xFF) != 9) {
            Log.w(TAG, "parseInviteIssueResponse: unexpected payload length " + (frame[4] & 0xFF));
            return null;
        }
        if ((frame[5] & 0xFF) != STATUS_SUCCESS) {
            Log.w(TAG, "parseInviteIssueResponse: error status=0x"
                    + String.format("%02X", frame[5] & 0xFF));
            return null;
        }
        String code = readAsciiDigits(frame, 6);
        if (code == null) {
            return null;
        }
        int ttl = (frame[12] & 0xFF) | ((frame[13] & 0xFF) << 8);
        // The code is a credential; only the lifetime goes to logcat.
        Log.d(TAG, "parseInviteIssueResponse: invite issued, ttl=" + ttl);
        return new InviteCode(code, ttl);
    }

    /**
     * Parse a CMD 0xA2 (sub 0x0C) invite-status response.
     *
     * Expected frame (4-byte payload): 57 AB 00 A2 04 00 [active] [remaining lo] [remaining hi] CS (10 bytes)
     * Some firmware returns 5-byte payload: 57 AB 00 A2 05 00 [active] [remaining lo] [remaining hi] [extra] CS (11 bytes)
     *
     * @return the invite state, or {@code null} if the frame is invalid or carries an error
     */
    public static InviteStatus parseInviteStatusResponse(byte[] frame) {
        if (!validEnvelope(frame, CMD_SECURITY_RESPONSE)) {
            return null;
        }
        int payloadLen = frame[4] & 0xFF;
        if (payloadLen != 4 && payloadLen != 5) {
            Log.w(TAG, "parseInviteStatusResponse: unexpected payload length " + payloadLen);
            return null;
        }
        if ((frame[5] & 0xFF) != STATUS_SUCCESS) {
            Log.w(TAG, "parseInviteStatusResponse: error status=0x"
                    + String.format("%02X", frame[5] & 0xFF));
            return null;
        }
        boolean active = (frame[6] & 0xFF) == INVITE_ACTIVE;
        int remaining = (frame[7] & 0xFF) | ((frame[8] & 0xFF) << 8);
        if (payloadLen == 5) {
            Log.d(TAG, "parseInviteStatusResponse: extra byte=0x" + String.format("%02X", frame[9] & 0xFF));
        }
        InviteStatus status = new InviteStatus(active, remaining);
        Log.d(TAG, "parseInviteStatusResponse: " + status);
        return status;
    }

    /** Reads {@link #PIN_LENGTH} ASCII digits at {@code offset}, or null when any byte is not. */
    private static String readAsciiDigits(byte[] frame, int offset) {
        StringBuilder digits = new StringBuilder(PIN_LENGTH);
        for (int i = 0; i < PIN_LENGTH; i++) {
            char c = (char) (frame[offset + i] & 0xFF);
            if (c < '0' || c > '9') {
                Log.w(TAG, "readAsciiDigits: non-digit byte 0x"
                        + String.format("%02X", frame[offset + i] & 0xFF));
                return null;
            }
            digits.append(c);
        }
        return digits.toString();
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

    //
    // Every transport method reports whether the frame reached a transport: a stale USB port
    // or a link the firmware no longer accepts would otherwise surface as a bogus timeout.

    /** Send a read-PIN command (USB serial when a port is open, otherwise BLE). */
    public static boolean readPin(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        return UsbModeManager.sendCommand(usbPort, bluetoothService, buildReadPinCommand(),
                "Read pairing PIN");
    }

    /** Send a bond-status command. */
    public static boolean readStatus(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        return UsbModeManager.sendCommand(usbPort, bluetoothService, buildGetStatusCommand(),
                "Read pairing status");
    }

    /** Send a set-PIN command. The payload is kept out of logcat. */
    public static boolean setPin(UsbSerialPort usbPort, BluetoothService bluetoothService,
                                 String pin) {
        return UsbModeManager.sendCommand(usbPort, bluetoothService, buildSetPinCommand(pin),
                "Set pairing PIN", true);
    }

    /** Send an erase-all-bonds (factory reset) command. The device restarts afterwards. */
    public static boolean eraseAll(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        return UsbModeManager.sendCommand(usbPort, bluetoothService, buildEraseAllCommand(),
                "Erase all pairings");
    }

    /**
     * Send an issue-invite command with the default lifetime.
     *
     * <p>Only the TTL travels in the frame; the six-digit code comes back in the response and
     * is never written to logcat.
     */
    public static boolean issueInvite(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        return UsbModeManager.sendCommand(usbPort, bluetoothService,
                buildIssueInviteCommand(DEFAULT_INVITE_TTL_SECONDS), "Issue invite code");
    }

    /** Send a cancel-invite command, which also closes the share window. */
    public static boolean cancelInvite(UsbSerialPort usbPort, BluetoothService bluetoothService) {
        return UsbModeManager.sendCommand(usbPort, bluetoothService, buildCancelInviteCommand(),
                "Cancel invite code");
    }

    /** Send an invite-status command. */
    public static boolean readInviteStatus(UsbSerialPort usbPort,
                                           BluetoothService bluetoothService) {
        return UsbModeManager.sendCommand(usbPort, bluetoothService,
                buildReadInviteStatusCommand(), "Read invite status");
    }

    /** Send a set-slot-limit command (1-4). */
    public static boolean setSlotLimit(UsbSerialPort usbPort,
                                         BluetoothService bluetoothService, int slotLimit) {
        return UsbModeManager.sendCommand(usbPort, bluetoothService,
                buildSetSlotLimitCommand(slotLimit), "Set slot limit to " + slotLimit);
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

    /** Clamp an invite lifetime into the window the firmware accepts (30-600 s). */
    public static int clampInviteTtl(int ttlSeconds) {
        return Math.max(MIN_INVITE_TTL_SECONDS, Math.min(MAX_INVITE_TTL_SECONDS, ttlSeconds));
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