package com.openterface.keymod.ota;

import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/**
 * In-memory model of APP/ota.c + the bootloader's apply step, used to drive
 * OtaSession through the same contract the firmware regression tests pin.
 */
final class FakeOtaDevice {
    static final int HW_ID = 3;

    // Device state
    int hwId = HW_ID;
    int installedVersion = 10215;
    int rollbackFloor = 10215;
    int maxComp = OtaProtocol.OTA_MAX_COMP_SIZE;
    int maxRaw = OtaProtocol.OTA_APP_SIZE;
    int metaState = OtaProtocol.META_OK;
    int metaFlags = 0;
    int okState = OtaProtocol.META_OK;
    long metaSeq = 1;

    boolean active;
    int received;
    byte[] hdr;
    int compSize;
    int fwVersion;
    long compCrc;
    CRC32 runningCrc = new CRC32();
    int pageFill;
    byte[] staging; // simulated STAGING contents

    // Fault injection
    boolean failMetaOnce;
    boolean badSignature;
    int dropUnackedFrames; // drop the next N write-without-response DATA frames
    boolean dropNextDataFrameOnce;

    // Observability
    final List<Integer> commands = new ArrayList<>();
    int startCount;
    int dataFrames;
    int applyCount;
    int abortCount;
    boolean deviceOnline = true; // false while booting after APPLY
    boolean rebootPending;
    int bootRejects;

    byte[] handle(int cmd, byte[] payload) {
        commands.add(cmd);
        switch (cmd) {
            case OtaProtocol.CMD_OTA_INFO:
                return infoReply();
            case OtaProtocol.CMD_OTA_START:
                return new byte[]{(byte) cmdStart(payload)};
            case OtaProtocol.CMD_OTA_DATA:
                return cmdData(payload);
            case OtaProtocol.CMD_OTA_APPLY:
                return new byte[]{(byte) cmdApply()};
            case OtaProtocol.CMD_OTA_ABORT:
                abortCount++;
                active = false;
                received = 0;
                pageFill = 0;
                return new byte[]{OtaProtocol.STATUS_OK};
            default:
                return new byte[]{(byte) OtaProtocol.STATUS_ERR_CMD};
        }
    }

    byte[] infoReply() {
        byte[] r = new byte[32];
        r[0] = OtaProtocol.STATUS_OK;
        r[1] = OtaProtocol.OTA_PROTO_VERSION;
        r[2] = (byte) hwId;
        r[3] = (byte) (active ? 0x01 : 0x00);
        putLe32(r, 4, installedVersion);
        putLe32(r, 8, rollbackFloor);
        putLe32(r, 12, maxComp);
        putLe32(r, 16, maxRaw);
        putLe32(r, 20, active ? received : 0);
        r[24] = (byte) metaState;
        r[25] = (byte) metaFlags;
        r[26] = (byte) okState;
        r[27] = 0;
        putLe32(r, 28, metaSeq);
        return r;
    }

    private int cmdStart(byte[] payload) {
        startCount++;
        if (active) return OtaProtocol.STATUS_ERR_STATE;
        if (payload == null || payload.length != 64) return OtaProtocol.STATUS_ERR_PARAM;
        OtaHeader h;
        try {
            h = OtaHeader.parse(payload);
        } catch (OtaException e) {
            return OtaProtocol.STATUS_ERR_HDR;
        }
        int st = h.validateLocal();
        if (st != OtaProtocol.STATUS_OK) return st;
        if (h.hwId != hwId) return OtaProtocol.STATUS_ERR_HW;
        if (h.fwVersion == 0) return OtaProtocol.STATUS_ERR_PARAM;
        if (h.fwVersion < rollbackFloor) return OtaProtocol.STATUS_ERR_ROLLBACK;
        hdr = h.raw.clone();
        compSize = (int) h.compSize;
        fwVersion = (int) h.fwVersion;
        compCrc = h.compCrc32;
        received = 0;
        pageFill = 0;
        runningCrc = new CRC32();
        staging = new byte[64 + compSize + 64];
        active = true;
        return OtaProtocol.STATUS_OK;
    }

    private byte[] cmdData(byte[] payload) {
        dataFrames++;
        if (dropNextDataFrameOnce) {
            dropNextDataFrameOnce = false;
            byte[] r = new byte[5];
            r[0] = (byte) OtaProtocol.STATUS_OK;
            putLe32(r, 1, active ? received : 0);
            return r;
        }
        int st = OtaProtocol.STATUS_OK;
        if (!active) {
            st = OtaProtocol.STATUS_ERR_STATE;
        } else if (payload == null || payload.length <= 4) {
            st = OtaProtocol.STATUS_ERR_PARAM;
        } else {
            int n = payload.length - 4;
            int offset = OtaProtocol.le32(payload, 0);
            int pkgSize = 64 + compSize + 64;
            if (n > OtaProtocol.OTA_DATA_MAX) {
                st = OtaProtocol.STATUS_ERR_PARAM;
            } else if (offset != received) {
                st = OtaProtocol.STATUS_ERR_OFFSET;
            } else if (offset + n > pkgSize) {
                st = OtaProtocol.STATUS_ERR_SIZE;
            } else {
                System.arraycopy(payload, 4, staging, offset, n);
                int lo = Math.max(offset, 64);
                int hi = Math.min(offset + n, 64 + compSize);
                if (hi > lo) {
                    runningCrc.update(payload, 4 + (lo - offset), hi - lo);
                }
                received += n;
            }
        }
        byte[] r = new byte[5];
        r[0] = (byte) st;
        putLe32(r, 1, active ? received : 0);
        return r;
    }

    private int cmdApply() {
        applyCount++;
        if (!active) return OtaProtocol.STATUS_ERR_STATE;
        if (received != 64 + compSize + 64) return OtaProtocol.STATUS_ERR_SIZE;
        if ((runningCrc.getValue() & 0xFFFFFFFFL) != compCrc) {
            active = false;
            return OtaProtocol.STATUS_ERR_CRC;
        }
        if (failMetaOnce) {
            failMetaOnce = false;
            return OtaProtocol.STATUS_ERR_STATE_META;
        }
        active = false;
        metaState = OtaProtocol.META_PENDING;
        metaFlags = 0;
        metaSeq++;
        rebootPending = true;
        deviceOnline = false;
        return OtaProtocol.STATUS_OK;
    }

    /** Simulate power-on bootloader verdict after APPLY. */
    void bootloaderBoot() {
        if (!rebootPending) {
            deviceOnline = true;
            return;
        }
        rebootPending = false;
        boolean sigOk = false;
        if (staging != null && staging.length >= 128) {
            byte firstSig = staging[staging.length - 64];
            sigOk = !badSignature && firstSig == (byte) 0xA5;
        }
        if (sigOk) {
            installedVersion = fwVersion;
            rollbackFloor = fwVersion;
            metaState = OtaProtocol.META_OK;
            okState = OtaProtocol.META_OK;
            metaSeq++;
        } else {
            bootRejects++;
            metaState = OtaProtocol.META_FAIL;
            metaFlags = 0;
            metaSeq++;
        }
        deviceOnline = true;
    }

    static void putLe32(byte[] b, int off, long v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >>> 8) & 0xFF);
        b[off + 2] = (byte) ((v >>> 16) & 0xFF);
        b[off + 3] = (byte) ((v >>> 24) & 0xFF);
    }
}
