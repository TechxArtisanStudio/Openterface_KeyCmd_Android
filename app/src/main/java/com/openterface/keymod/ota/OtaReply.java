package com.openterface.keymod.ota;

/** One OTA reply: payload of the CH9329 reply frame (payload[0] is the status). */
public final class OtaReply {
    public final int cmd;
    public final byte[] payload;

    public OtaReply(int cmd, byte[] payload) {
        this.cmd = cmd;
        this.payload = payload == null ? new byte[0] : payload;
    }

    public int status() {
        return payload.length > 0 ? (payload[0] & 0xFF) : OtaProtocol.STATUS_UNKNOWN;
    }

    public boolean ok() {
        return status() == OtaProtocol.STATUS_OK;
    }

    public int u8(int index) {
        return index < payload.length ? (payload[index] & 0xFF) : 0;
    }

    public int le32(int index) {
        return index + 4 <= payload.length ? OtaProtocol.le32(payload, index) : 0;
    }
}
