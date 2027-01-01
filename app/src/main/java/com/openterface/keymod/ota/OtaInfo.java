package com.openterface.keymod.ota;

/** Parsed OTA_INFO reply (32 bytes). */
public final class OtaInfo {
    public final int status;
    public final int proto;
    public final int hwId;
    public final boolean uploadActive;
    public final long installedVersion;
    public final long rollbackFloor;
    public final long maxCompSize;
    public final long maxRawSize;
    public final long received;
    public final int metaState;
    public final int metaFlags;
    public final int okState;
    public final long metaSeq;

    public OtaInfo(int status, int proto, int hwId, boolean uploadActive,
                   long installedVersion, long rollbackFloor, long maxCompSize,
                   long maxRawSize, long received, int metaState, int metaFlags,
                   int okState, long metaSeq) {
        this.status = status;
        this.proto = proto;
        this.hwId = hwId;
        this.uploadActive = uploadActive;
        this.installedVersion = installedVersion;
        this.rollbackFloor = rollbackFloor;
        this.maxCompSize = maxCompSize;
        this.maxRawSize = maxRawSize;
        this.received = received;
        this.metaState = metaState;
        this.metaFlags = metaFlags;
        this.okState = okState;
        this.metaSeq = metaSeq;
    }

    public static OtaInfo parse(byte[] payload) throws OtaException {
        if (payload == null || payload.length < OtaProtocol.OTA_INFO_REPLY_LEN) {
            throw new OtaException(OtaProtocol.STATUS_ERR_PARAM,
                    "INFO reply too short (" + (payload == null ? 0 : payload.length) + " bytes)");
        }
        int status = payload[0] & 0xFF;
        int proto = payload[1] & 0xFF;
        int hwId = payload[2] & 0xFF;
        boolean active = (payload[3] & 0x01) != 0;
        long installed = OtaProtocol.le32(payload, 4) & 0xFFFFFFFFL;
        long floor = OtaProtocol.le32(payload, 8) & 0xFFFFFFFFL;
        long maxComp = OtaProtocol.le32(payload, 12) & 0xFFFFFFFFL;
        long maxRaw = OtaProtocol.le32(payload, 16) & 0xFFFFFFFFL;
        long received = OtaProtocol.le32(payload, 20) & 0xFFFFFFFFL;
        int metaState = payload[24] & 0xFF;
        int metaFlags = payload[25] & 0xFF;
        int okState = payload[26] & 0xFF;
        long metaSeq = OtaProtocol.le32(payload, 28) & 0xFFFFFFFFL;
        return new OtaInfo(status, proto, hwId, active, installed, floor, maxComp,
                maxRaw, received, metaState, metaFlags, okState, metaSeq);
    }

    public boolean isValidDevice() {
        return status == OtaProtocol.STATUS_OK && proto == OtaProtocol.OTA_PROTO_VERSION
                && hwId >= 1 && hwId <= 3;
    }

    public String metaSummary() {
        return OtaProtocol.metaStateName(metaState) + " (flags=0x"
                + String.format("%02X", metaFlags) + ", seq=" + metaSeq + ")";
    }
}
