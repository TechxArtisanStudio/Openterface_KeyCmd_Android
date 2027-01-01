package com.openterface.keymod.ota;

import java.util.ArrayList;
import java.util.List;

/** Test transport that feeds an OtaSession to a FakeOtaDevice. */
class FakeTransport implements OtaTransport {
    final FakeOtaDevice device;
    final boolean unacked;
    boolean connected = true;
    int reconnectFailsRemaining;
    boolean loseNextDataReplyAfterApply;
    boolean loseApplyReplyOnce;
    int dropSendDataCallsRemaining; // drop N sendDataFrame calls (BLE)
    boolean broken;

    final List<String> events = new ArrayList<>();
    final List<Integer> transactCmds = new ArrayList<>();
    int dataTransacts;
    int sendDataCalls;
    int maxSendPayload;
    int minSendPayload = Integer.MAX_VALUE;
    int maxTransactPayload;

    FakeTransport(FakeOtaDevice device, boolean unacked) {
        this.device = device;
        this.unacked = unacked;
    }

    @Override
    public OtaReply transact(int cmd, byte[] payload, int timeoutMs) throws OtaException {
        transactCmds.add(cmd);
        events.add("transact:" + Integer.toHexString(cmd));
        if (broken || !device.deviceOnline) {
            throw new OtaException(OtaException.LOCAL_TIMEOUT, "device offline");
        }
        int plen = payload == null ? 0 : payload.length;
        maxTransactPayload = Math.max(maxTransactPayload, plen);
        if (cmd == OtaProtocol.CMD_OTA_DATA) {
            dataTransacts++;
            if (unacked) {
                throw new AssertionError("DATA must not use transact() on BLE transport");
            }
            byte[] reply;
            if (loseNextDataReplyAfterApply) {
                loseNextDataReplyAfterApply = false;
                reply = device.handle(cmd, payload); // device applies it, reply lost
                if (reply[0] != OtaProtocol.STATUS_OK) {
                    throw new AssertionError("injected lost reply frame was rejected");
                }
                throw new OtaException(OtaException.LOCAL_TIMEOUT, "injected lost DATA reply");
            }
            reply = device.handle(cmd, payload);
            return new OtaReply(cmd, reply);
        }
        if (cmd == OtaProtocol.CMD_OTA_APPLY && loseApplyReplyOnce) {
            loseApplyReplyOnce = false;
            byte[] reply = device.handle(cmd, payload);
            if (reply[0] != OtaProtocol.STATUS_OK) {
                throw new AssertionError("injected lost APPLY reply was rejected");
            }
            throw new OtaException(OtaException.LOCAL_TIMEOUT, "injected lost APPLY reply");
        }
        byte[] reply = device.handle(cmd, payload);
        return new OtaReply(cmd, reply);
    }

    @Override
    public boolean supportsUnackedData() {
        return unacked;
    }

    @Override
    public void sendDataFrame(byte[] payload, int timeoutMs) throws OtaException {
        if (!unacked) {
            throw new AssertionError("sendDataFrame used on USB transport");
        }
        sendDataCalls++;
        events.add("data");
        if (broken || !device.deviceOnline) {
            throw new OtaException(OtaException.LOCAL_TRANSPORT, "device offline");
        }
        maxSendPayload = Math.max(maxSendPayload, payload.length);
        minSendPayload = Math.min(minSendPayload, payload.length);
        if (dropSendDataCallsRemaining > 0) {
            dropSendDataCallsRemaining--;
            return; // frame lost on the air, no device processing
        }
        // Device replies are notifications that the transport discards for
        // write-without-response frames; only the fence INFO matters.
        device.handle(OtaProtocol.CMD_OTA_DATA, payload);
    }

    @Override
    public void onApplyAccepted() {
        connected = false;
        events.add("applyAccepted");
    }

    @Override
    public boolean isConnected() {
        return connected && device.deviceOnline && !broken;
    }

    @Override
    public boolean reconnect(long timeoutMs) throws OtaException {
        events.add("reconnect");
        if (reconnectFailsRemaining > 0) {
            reconnectFailsRemaining--;
            return false;
        }
        if (device.rebootPending) {
            device.bootloaderBoot();
        }
        if (!device.deviceOnline) {
            return false;
        }
        connected = true;
        return true;
    }

    @Override
    public void close() {
        connected = false;
    }

    @Override
    public String describe() {
        return unacked ? "fake-ble" : "fake-usb";
    }
}
