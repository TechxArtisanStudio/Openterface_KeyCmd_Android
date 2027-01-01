package com.openterface.keymod.hid;

import android.util.Log;

import androidx.annotation.Nullable;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Incrementally parses CH9329 UART frames (0x57 0xAB …) from inbound serial/BLE bytes.
 * When a successful {@code CMD_GET_INFO} response ({@code CMD == 0x81}, {@code LEN >= 3}) is seen,
 * forwards {@code DATA[2]} to {@link HostKeyboardLockLeds}.
 * When a USB mode response ({@code CMD == 0xB0}) is seen, forwards the raw frame to
 * {@link UsbModeResponseListener}.
 * When a BLE name response ({@code CMD == 0xA3} or {@code 0xE3}) or a factory-reset response
 * ({@code CMD == 0xB1} or {@code 0xF1}) is seen, forwards to {@link BleNameResponseListener}.
 * When an ECM IP response ({@code CMD == 0xA6}, {@code 0xA7}, {@code 0xE6} or {@code 0xE7}) is seen,
 * forwards to {@link EcmIpResponseListener}.
 * When a BLE security response ({@code CMD == 0xA2} or {@code 0xE2}, command 0x22) is seen,
 * forwards to {@link PairingResponseListener}.
 *
 * <p>ECM configuration uses the CH9329 extension command bytes 0x26/0x27 on both USB
 * serial and BLE, so its responses never collide with the BLE name command (0x23).
 *
 * <p>Checksum: sum of all bytes except the final checksum byte, modulo 256, equals the final byte.
 */
public final class Ch9329InboundParser {

    private static final String TAG = "Ch9329Parser";
    private static final int MAX_BUFFER = 512;
    private static final int CMD_GET_INFO_ACK = 0x81;
    private static final int CMD_USB_MODE_RESPONSE = 0xB0;
    private static final int CMD_BLE_NAME_RESPONSE = 0xA3;
    private static final int CMD_BLE_NAME_ERROR = 0xE3;
    private static final int CMD_SYSTEM_RESET_RESPONSE = 0xB1; // 0x31 | 0x80
    private static final int CMD_SYSTEM_RESET_ERROR = 0xF1;    // 0x31 | 0xC0
    private static final int CMD_SET_ECM_IP_RESPONSE = 0xA6;  // 0x26 | 0x80
    private static final int CMD_GET_ECM_IP_RESPONSE = 0xA7;  // 0x27 | 0x80
    private static final int CMD_ECM_SET_ERROR = 0xE6;        // 0x26 | 0xC0
    private static final int CMD_ECM_GET_ERROR = 0xE7;        // 0x27 | 0xC0
    private static final int CMD_SECURITY_RESPONSE = 0xA2;    // 0x22 | 0x80
    private static final int CMD_SECURITY_ERROR = 0xE2;       // 0x22 | 0xC0
    // OTA family responses (0x40..0x44 always answered with 0xC0..0xC4); consumed by OtaManager.
    private static final int CMD_OTA_RESPONSE_FIRST = 0xC0;
    private static final int CMD_OTA_RESPONSE_LAST = 0xC4;

    private final ArrayDeque<Byte> buf = new ArrayDeque<>();

    /** Listener for USB mode status responses (CMD 0xB0). */
    public interface UsbModeResponseListener {
        void onUsbModeResponse(byte[] frame);
    }

    /** Listener for BLE name responses (CMD 0xA3/0xE3) and factory-reset responses (0xB1/0xF1). */
    public interface BleNameResponseListener {
        void onBleNameResponse(byte[] frame);
    }

    /** Listener for ECM IP responses (CMD 0xA6 for SET, 0xA7 for GET). */
    public interface EcmIpResponseListener {
        void onEcmIpResponse(byte[] frame);
    }

    /** Listener for BLE security / pairing responses (CMD 0xA2 success, 0xE2 error). */
    public interface PairingResponseListener {
        void onPairingResponse(byte[] frame);
    }

    @Nullable
    private UsbModeResponseListener usbModeListener;

    /** Multiple BLE name listeners — avoids cross-Fragment overwrite. */
    private final List<BleNameResponseListener> bleNameListeners = new CopyOnWriteArrayList<>();

    /** Multiple ECM IP listeners — avoids cross-Fragment overwrite. */
    private final List<EcmIpResponseListener> ecmIpListeners = new CopyOnWriteArrayList<>();

    /** Multiple pairing listeners — avoids cross-Fragment overwrite. */
    private final List<PairingResponseListener> pairingListeners = new CopyOnWriteArrayList<>();

    public void setUsbModeResponseListener(@Nullable UsbModeResponseListener listener) {
        usbModeListener = listener;
    }

    public void addBleNameResponseListener(BleNameResponseListener listener) {
        if (listener != null && !bleNameListeners.contains(listener)) {
            bleNameListeners.add(listener);
        }
    }

    public void removeBleNameResponseListener(BleNameResponseListener listener) {
        bleNameListeners.remove(listener);
    }

    public void addEcmIpResponseListener(EcmIpResponseListener listener) {
        if (listener != null) {
            ecmIpListeners.add(listener);
        }
    }

    public void removeEcmIpResponseListener(EcmIpResponseListener listener) {
        ecmIpListeners.remove(listener);
    }

    public void addPairingResponseListener(PairingResponseListener listener) {
        if (listener != null && !pairingListeners.contains(listener)) {
            pairingListeners.add(listener);
        }
    }

    public void removePairingResponseListener(PairingResponseListener listener) {
        pairingListeners.remove(listener);
    }

    public synchronized void append(byte[] data, int len) {
        if (data == null || len <= 0) {
            return;
        }
        int n = Math.min(len, data.length);
        for (int i = 0; i < n; i++) {
            buf.addLast(data[i]);
            while (buf.size() > MAX_BUFFER) {
                buf.removeFirst();
            }
        }
        consume();
    }

    private void consume() {
        while (true) {
            trimUntil57Ab();
            if (buf.size() < 5) {
                return;
            }
            Iterator<Byte> peek = buf.iterator();
            peek.next(); // 57
            peek.next(); // AB
            peek.next(); // ADDR
            int cmd = peek.next() & 0xFF;
            int len = peek.next() & 0xFF;
            int total = 5 + len + 1;
            if (buf.size() < total) {
                return;
            }
            byte[] frame = new byte[total];
            for (int i = 0; i < total; i++) {
                frame[i] = buf.removeFirst();
            }
            if (!validChecksum(frame)) {
                continue;
            }
            if (cmd == CMD_GET_INFO_ACK && len >= 3) {
                int leds = frame[5 + 2] & 0xFF;
                HostKeyboardLockLeds.get().applyFromHidLedByte(leds);
            }
            if (cmd == CMD_USB_MODE_RESPONSE) {
                UsbModeResponseListener listener = usbModeListener;
                if (listener != null) {
                    listener.onUsbModeResponse(frame.clone());
                }
            }
            if (cmd == CMD_BLE_NAME_RESPONSE
                    || cmd == CMD_BLE_NAME_ERROR
                    || cmd == CMD_SYSTEM_RESET_RESPONSE
                    || cmd == CMD_SYSTEM_RESET_ERROR) {
                for (BleNameResponseListener listener : bleNameListeners) {
                    listener.onBleNameResponse(frame.clone());
                }
            }
            // ECM IP responses: 0xA6 (SET ok), 0xA7 (GET ok), 0xE6/0xE7 (errors).
            // 0xA3/0xE3 are BLE name responses only — ECM no longer shares those codes.
            if (cmd == CMD_SET_ECM_IP_RESPONSE
                    || cmd == CMD_GET_ECM_IP_RESPONSE
                    || cmd == CMD_ECM_SET_ERROR
                    || cmd == CMD_ECM_GET_ERROR) {
                for (EcmIpResponseListener listener : ecmIpListeners) {
                    listener.onEcmIpResponse(frame.clone());
                }
            }
            // BLE security / pairing responses (0x22): 0xA2 success, 0xE2 error.
            // 0xA2/0xE2 are distinct from the BLE name codes (0xA3/0xE3).
            if (cmd == CMD_SECURITY_RESPONSE || cmd == CMD_SECURITY_ERROR) {
                for (PairingResponseListener listener : pairingListeners) {
                    listener.onPairingResponse(frame.clone());
                }
            }
            // Catch-all: log any unhandled response for debugging
            if (cmd != CMD_GET_INFO_ACK
                    && cmd != CMD_USB_MODE_RESPONSE
                    && cmd != CMD_BLE_NAME_RESPONSE
                    && cmd != CMD_BLE_NAME_ERROR
                    && cmd != CMD_SYSTEM_RESET_RESPONSE
                    && cmd != CMD_SYSTEM_RESET_ERROR
                    && cmd != CMD_SET_ECM_IP_RESPONSE
                    && cmd != CMD_GET_ECM_IP_RESPONSE
                    && cmd != CMD_ECM_SET_ERROR
                    && cmd != CMD_ECM_GET_ERROR
                    && cmd != CMD_SECURITY_RESPONSE
                    && cmd != CMD_SECURITY_ERROR
                    && (cmd < CMD_OTA_RESPONSE_FIRST || cmd > CMD_OTA_RESPONSE_LAST)) {
                Log.w(TAG, "Unhandled response CMD=0x" + String.format("%02X", cmd)
                        + " LEN=" + len + " frame=" + frameToHex(frame));
            }
        }
    }

    /** Drops bytes until the deque begins with 0x57 0xAB or is empty. */
    private void trimUntil57Ab() {
        while (!buf.isEmpty()) {
            int first = buf.peekFirst() & 0xFF;
            if (first != 0x57) {
                buf.removeFirst();
                continue;
            }
            if (buf.size() < 2) {
                return;
            }
            Iterator<Byte> it = buf.iterator();
            it.next();
            int second = it.next() & 0xFF;
            if (second == 0xAB) {
                return;
            }
            buf.removeFirst();
        }
    }

    private static boolean validChecksum(byte[] frame) {
        if (frame.length < 6) {
            return false;
        }
        int sum = 0;
        for (int i = 0; i < frame.length - 1; i++) {
            sum = (sum + (frame[i] & 0xFF)) & 0xFF;
        }
        int chk = frame[frame.length - 1] & 0xFF;
        return sum == chk;
    }

    private static String bytesToHex(byte[] data, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) {
            if (i > 0) sb.append(" ");
            sb.append(String.format("%02X", data[i] & 0xFF));
        }
        return sb.toString();
    }

    private static String frameToHex(byte[] frame) {
        return bytesToHex(frame, frame.length);
    }
}