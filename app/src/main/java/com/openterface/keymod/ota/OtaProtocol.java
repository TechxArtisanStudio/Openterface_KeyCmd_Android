package com.openterface.keymod.ota;

import java.io.ByteArrayOutputStream;

/**
 * KeyMod / KVM-GO signed OTA wire protocol (CH9329 commands 0x40..0x44).
 *
 * <p>Pure Java, no Android dependencies: shared by the USB/BLE transports, the
 * in-app UI and JVM unit tests. The authoritative definition lives in the
 * firmware repository at APP/include/ota.h.
 */
public final class OtaProtocol {
    private OtaProtocol() {
    }

    // ---- CH9329 frame constants -------------------------------------------
    public static final int FRAME_HEAD_0 = 0x57;
    public static final int FRAME_HEAD_1 = 0xAB;
    public static final int REQUEST_ADDR = 0x00;

    // ---- OTA command family ------------------------------------------------
    public static final int CMD_OTA_INFO = 0x40;
    public static final int CMD_OTA_START = 0x41;
    public static final int CMD_OTA_DATA = 0x42;
    public static final int CMD_OTA_APPLY = 0x43;
    public static final int CMD_OTA_ABORT = 0x44;

    // ---- Limits / layout ---------------------------------------------------
    public static final int OTA_PROTO_VERSION = 1;
    public static final int OTA_DATA_MAX = 128;
    public static final int OTA_HDR_SIZE = 64;
    public static final int OTA_SIG_SIZE = 64;
    public static final int OTA_HEADER_VERSION = 1;
    public static final long OTA_HDR_MAGIC = 0x544F4D4BL; // "KMOT" little-endian
    public static final int OTA_HDR_FLAG_SIGNED = 0x0001;
    public static final int OTA_MAX_COMP_SIZE = 159616; // 156K - 64 - 64
    public static final int OTA_APP_SIZE = 245760;      // 240K
    public static final int OTA_INFO_REPLY_LEN = 32;
    public static final int OTA_DATA_HDR_LEN = 4;
    public static final int OTA_DATA_REPLY_LEN = 5;

    // ---- Status codes ------------------------------------------------------
    public static final int STATUS_OK = 0x00;
    public static final int STATUS_ERR_STATE = 0x01;
    public static final int STATUS_ERR_PARAM = 0x02;
    public static final int STATUS_ERR_HDR = 0x03;
    public static final int STATUS_ERR_HW = 0x04;
    public static final int STATUS_ERR_ROLLBACK = 0x05;
    public static final int STATUS_ERR_SIZE = 0x06;
    public static final int STATUS_ERR_OFFSET = 0x07;
    public static final int STATUS_ERR_FLASH = 0x08;
    public static final int STATUS_ERR_CRC = 0x09;
    public static final int STATUS_ERR_SIG = 0x0A;
    public static final int STATUS_ERR_STATE_META = 0x0B;
    public static final int STATUS_ERR_HASH = 0x0C;
    public static final int STATUS_ERR_DENIED = 0xE7;
    public static final int STATUS_ERR_CMD = 0xE3;
    public static final int STATUS_ERR_PARAM_GENERIC = 0xE5;
    public static final int STATUS_UNKNOWN = 0xFF;

    // ---- META states -------------------------------------------------------
    public static final int META_IDLE = 0;
    public static final int META_PENDING = 1;
    public static final int META_OK = 2;
    public static final int META_FAIL = 3;
    public static final int META_NONE = 0xFF;
    public static final int META_FLAG_APP_ERASED = 0x01;

    // ---- Error classification ----------------------------------------------
    /** A rejected DATA frame can be recovered by resuming from the device's received count. */
    public static boolean isResumeStatus(int status) {
        return status == STATUS_ERR_OFFSET;
    }

    /** Session-level failures where the only recovery is to ABORT and upload again. */
    public static boolean isRestartableStatus(int status) {
        return status == STATUS_ERR_CRC
                || status == STATUS_ERR_SIZE
                || status == STATUS_ERR_STATE;
    }

    /** Package/header-level failures: retransmitting the same bytes cannot help. */
    public static boolean isPackageFatalStatus(int status) {
        return status == STATUS_ERR_HDR
                || status == STATUS_ERR_HW
                || status == STATUS_ERR_ROLLBACK
                || status == STATUS_ERR_SIG
                || status == STATUS_ERR_PARAM;
    }

    // ---- Frame building / checksum ----------------------------------------
    public static int checksum(byte[] data, int offset, int len) {
        int sum = 0;
        for (int i = 0; i < len; i++) {
            sum += data[offset + i] & 0xFF;
        }
        return sum & 0xFF;
    }

    public static byte[] buildFrame(int cmd, byte[] payload) {
        return buildFrame(REQUEST_ADDR, cmd, payload);
    }

    public static byte[] buildFrame(int addr, int cmd, byte[] payload) {
        int plen = payload == null ? 0 : payload.length;
        if (plen > 255) {
            throw new IllegalArgumentException("payload too long for one CH9329 frame: " + plen);
        }
        byte[] frame = new byte[6 + plen];
        frame[0] = (byte) FRAME_HEAD_0;
        frame[1] = (byte) FRAME_HEAD_1;
        frame[2] = (byte) (addr & 0xFF);
        frame[3] = (byte) (cmd & 0xFF);
        frame[4] = (byte) plen;
        if (plen > 0) {
            System.arraycopy(payload, 0, frame, 5, plen);
        }
        frame[5 + plen] = (byte) checksum(frame, 0, 5 + plen);
        return frame;
    }

    /** Build a DATA frame payload: [offset:4 LE][data]. */
    public static byte[] buildDataPayload(int offset, byte[] pkg, int pkgOffset, int len) {
        byte[] payload = new byte[OTA_DATA_HDR_LEN + len];
        payload[0] = (byte) (offset & 0xFF);
        payload[1] = (byte) ((offset >>> 8) & 0xFF);
        payload[2] = (byte) ((offset >>> 16) & 0xFF);
        payload[3] = (byte) ((offset >>> 24) & 0xFF);
        System.arraycopy(pkg, pkgOffset, payload, OTA_DATA_HDR_LEN, len);
        return payload;
    }

    public static int le32(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }

    public static int getU8(byte[] data, int offset) {
        return data[offset] & 0xFF;
    }

    // ---- Diagnostics -------------------------------------------------------
    public static String statusName(int status) {
        switch (status) {
            case STATUS_OK: return "OK";
            case STATUS_ERR_STATE: return "ERR_STATE";
            case STATUS_ERR_PARAM: return "ERR_PARAM";
            case STATUS_ERR_HDR: return "ERR_HDR";
            case STATUS_ERR_HW: return "ERR_HW";
            case STATUS_ERR_ROLLBACK: return "ERR_ROLLBACK";
            case STATUS_ERR_SIZE: return "ERR_SIZE";
            case STATUS_ERR_OFFSET: return "ERR_OFFSET";
            case STATUS_ERR_FLASH: return "ERR_FLASH";
            case STATUS_ERR_CRC: return "ERR_CRC";
            case STATUS_ERR_SIG: return "ERR_SIG";
            case STATUS_ERR_STATE_META: return "ERR_STATE_META";
            case STATUS_ERR_HASH: return "ERR_HASH";
            case STATUS_ERR_DENIED: return "DENIED";
            case STATUS_ERR_CMD: return "ERR_CMD";
            case STATUS_ERR_PARAM_GENERIC: return "ERR_PARAM(0xE5)";
            default: return String.format("0x%02X", status & 0xFF);
        }
    }

    /**
     * Technical (English) explanation for a device status code. The UI maps
     * the status code to localized strings; this text is used for logs and as
     * a detail line.
     */
    public static String statusMessage(int status) {
        switch (status) {
            case STATUS_OK:
                return "OK";
            case STATUS_ERR_STATE:
                return "Device state error: no active upgrade session or wrong command order";
            case STATUS_ERR_PARAM:
                return "Bad request: the device rejected the package parameter";
            case STATUS_ERR_HDR:
                return "Invalid package header: magic/header version/header CRC32 mismatch";
            case STATUS_ERR_HW:
                return "Hardware mismatch: this package is not for this device";
            case STATUS_ERR_ROLLBACK:
                return "Version too low: package version is below the device rollback floor";
            case STATUS_ERR_SIZE:
                return "Package size out of range or incomplete";
            case STATUS_ERR_OFFSET:
                return "Non-contiguous data offset (will resume from the device's received count)";
            case STATUS_ERR_FLASH:
                return "Device flash erase/write failed";
            case STATUS_ERR_CRC:
                return "Whole-package CRC check failed (will retransmit)";
            case STATUS_ERR_SIG:
                return "Package is not signed or the signature is invalid";
            case STATUS_ERR_STATE_META:
                return "Device failed to write upgrade metadata; APPLY can be retried";
            case STATUS_ERR_HASH:
                return "Firmware verification failed (BOOT stage hash mismatch)";
            case STATUS_ERR_DENIED:
                return "Device denied the upgrade: source not allowed (unencrypted/guest BLE link, or device in network bridge mode)";
            case STATUS_ERR_CMD:
                return "Device does not support this OTA command";
            default:
                return "Unknown error (status 0x" + String.format("%02X", status & 0xFF) + ")";
        }
    }

    public static String metaStateName(int state) {
        switch (state) {
            case META_IDLE: return "IDLE";
            case META_PENDING: return "PENDING";
            case META_OK: return "OK";
            case META_FAIL: return "FAIL";
            case META_NONE: return "none";
            default: return String.valueOf(state);
        }
    }

    /** Trim helper used by parsers. */
    static byte[] copyOf(byte[] src, int off, int len) {
        byte[] out = new byte[len];
        System.arraycopy(src, off, out, 0, len);
        return out;
    }

    static byte[] concat(byte[] a, byte[] b) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(a.length + b.length);
        bos.write(a, 0, a.length);
        bos.write(b, 0, b.length);
        return bos.toByteArray();
    }
}
