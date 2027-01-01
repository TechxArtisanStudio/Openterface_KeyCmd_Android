package com.openterface.keymod.ota;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/** OtaSession state machine tests against the in-memory firmware model. */
public class OtaSessionTest {

    static final int NEW_VERSION = 10216;

    // ------------------------------------------------------------- helpers

    static byte[] makePackage(int hwId, int version, int compSize, long seed, byte sigByte,
                              boolean corruptCompCrc) {
        byte[] comp = new byte[compSize];
        long x = seed;
        for (int i = 0; i < compSize; i++) {
            x = x * 6364136223846793005L + 1442695040888963407L;
            comp[i] = (byte) (x >>> 33);
        }
        CRC32 c = new CRC32();
        c.update(comp, 0, comp.length);
        long crc = c.getValue() & 0xFFFFFFFFL;
        long compCrc = corruptCompCrc ? (crc ^ 0xFFFFFFFFL) : crc;
        byte[] hdr = OtaProtocolTest.makeHeader(hwId, version, compSize, compSize,
                crc, compCrc, (int) OtaProtocol.OTA_HDR_MAGIC, 1,
                OtaProtocol.OTA_HDR_FLAG_SIGNED, true);
        byte[] sig = new byte[64];
        java.util.Arrays.fill(sig, sigByte);
        return OtaProtocol.concat(OtaProtocol.concat(hdr, comp), sig);
    }

    static byte[] validPackage() {
        return makePackage(3, NEW_VERSION, 1000, 42, (byte) 0xA5, false);
    }

    static final class Progress {
        final List<Long> sent = new ArrayList<>();
        final List<String> phases = new ArrayList<>();
        final List<String> messages = new ArrayList<>();
        OtaInfo lastInfo;
    }

    static final class SessionListener implements OtaSession.Listener {
        final Progress p = new Progress();

        @Override
        public void onPhase(String phase, String message) {
            p.phases.add(phase);
            p.messages.add(message);
        }

        @Override
        public void onInfo(OtaInfo info) {
            p.lastInfo = info;
        }

        @Override
        public void onProgress(long sent, long total, long elapsedMs) {
            p.sent.add(sent);
        }
    }

    static OtaSession newSession(OtaTransport t, OtaSession.Listener l, OtaSession.CancelToken c) {
        OtaSession s = new OtaSession(t, l, c, ms -> {
        });
        s.rebootDelayMs = 0;
        s.pollIntervalMs = 0;
        s.infoTimeoutMs = 1000;
        s.startTimeoutMs = 1000;
        s.dataTimeoutMs = 1000;
        s.applyTimeoutMs = 1000;
        s.fenceTimeoutMs = 1000;
        return s;
    }

    // ------------------------------------------------------ full USB upload

    @Test
    public void usbUploadEndToEndAckPerFrame() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, false);
        SessionListener l = new SessionListener();
        byte[] pkg = validPackage();

        OtaSession.Result res = newSession(t, l, null).upload(pkg, null);

        assertEquals(NEW_VERSION, dev.installedVersion);
        assertEquals(OtaProtocol.META_OK, dev.metaState);
        assertEquals(OtaProtocol.META_OK, dev.okState);
        assertEquals(NEW_VERSION, res.info.installedVersion);
        assertEquals(1, dev.startCount);
        assertEquals(0, dev.abortCount);
        int expectedFrames = (pkg.length + OtaProtocol.OTA_DATA_MAX - 1) / OtaProtocol.OTA_DATA_MAX;
        assertEquals(expectedFrames, dev.dataFrames);
        assertEquals(expectedFrames, t.dataTransacts);
        // Every DATA request payload is [offset:4][<=128 bytes].
        assertEquals(OtaProtocol.OTA_DATA_MAX + 4, t.maxTransactPayload);
        assertTrue(t.minSendPayload == Integer.MAX_VALUE); // no unacked writes on USB
        // Progress is monotonic and ends at the package total.
        long prev = -1;
        for (long s : l.p.sent) {
            assertTrue("progress went backwards", s >= prev);
            prev = s;
        }
        assertEquals((long) pkg.length, prev);
        assertTrue(l.p.phases.contains(OtaSession.PHASE_START));
        assertTrue(l.p.phases.contains(OtaSession.PHASE_REBOOT));
        assertEquals(OtaSession.PHASE_DONE, l.p.phases.get(l.p.phases.size() - 1));
        // Device received the exact package bytes.
        assertTrue(java.util.Arrays.equals(pkg, dev.staging));
    }

    @Test
    public void usbLostDataReplyIsRecoveredByResendingSameOffset() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, false);
        t.loseNextDataReplyAfterApply = true;
        SessionListener l = new SessionListener();
        byte[] pkg = validPackage();

        newSession(t, l, null).upload(pkg, null);

        assertEquals(NEW_VERSION, dev.installedVersion);
        int expectedFrames = (pkg.length + OtaProtocol.OTA_DATA_MAX - 1) / OtaProtocol.OTA_DATA_MAX;
        assertEquals(expectedFrames + 1, t.dataTransacts); // one duplicate offset resend
        assertEquals(1, dev.startCount); // no restart
        assertTrue(java.util.Arrays.equals(pkg, dev.staging));
    }

    // ------------------------------------------------------ full BLE upload

    @Test
    public void bleUploadEndToEndPipelinedWithInfoFence() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, true);
        SessionListener l = new SessionListener();
        byte[] pkg = validPackage();

        OtaSession.Result res = newSession(t, l, null).upload(pkg, null);

        assertEquals(NEW_VERSION, dev.installedVersion);
        assertEquals(OtaProtocol.META_OK, dev.metaState);
        assertEquals(NEW_VERSION, res.info.installedVersion);
        // DATA never used the reliable transact() path.
        assertEquals(0, t.dataTransacts);
        int expectedFrames = (pkg.length + OtaProtocol.OTA_DATA_MAX - 1) / OtaProtocol.OTA_DATA_MAX;
        assertEquals(expectedFrames, t.sendDataCalls);
        assertEquals(4 + OtaProtocol.OTA_DATA_MAX, t.maxSendPayload);
        assertTrue("frame must fit MTU 247-3", 6 + t.maxSendPayload <= 247 - 3);
        assertEquals(1, dev.startCount);
        // Ordering: START, all DATA frames, fence INFO, APPLY.
        int lastData = t.events.lastIndexOf("data");
        int apply = t.events.indexOf("transact:43");
        assertTrue("APPLY must follow the data stream and its fence", lastData >= 0 && apply > lastData);
        boolean fenceBetween = false;
        for (int i = lastData + 1; i < apply; i++) {
            if (t.events.get(i).equals("transact:40")) fenceBetween = true;
        }
        assertTrue("a reliable INFO fence must sit between DATA and APPLY", fenceBetween);
        assertTrue(java.util.Arrays.equals(pkg, dev.staging));
    }

    @Test
    public void bleDroppedWriteIsRecoveredFromFenceReceivedCount() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, true);
        t.dropSendDataCallsRemaining = 1;
        SessionListener l = new SessionListener();
        byte[] pkg = validPackage();

        newSession(t, l, null).upload(pkg, null);

        assertEquals(NEW_VERSION, dev.installedVersion);
        assertEquals(1, dev.startCount); // resumed within the same session
        int expectedFrames = (pkg.length + OtaProtocol.OTA_DATA_MAX - 1) / OtaProtocol.OTA_DATA_MAX;
        assertTrue("should resend at least one frame", t.sendDataCalls > expectedFrames);
        assertTrue(java.util.Arrays.equals(pkg, dev.staging));
        // Fence INFO per round: at least 2 (shortfall then complete) + final acceptance checks.
        int infoCount = 0;
        for (int c : t.transactCmds) if (c == OtaProtocol.CMD_OTA_INFO) infoCount++;
        assertTrue(infoCount >= 4);
    }

    @Test
    public void bleDroppedFrameInMiddleStillRecovers() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, true);
        // Custom transport wrapper drops the third DATA write-without-response
        // frame: subsequent offsets are rejected by the device (ERR_OFFSET,
        // replies discarded), the fence reports the shortfall and the session
        // resumes from the device's received count.
        final int dropAt = 3;
        final int[] calls = {0};
        FakeTransport ft = new FakeTransport(dev, true) {
            @Override
            public void sendDataFrame(byte[] payload, int timeoutMs) throws OtaException {
                calls[0]++;
                if (calls[0] == dropAt) {
                    sendDataCalls++;
                    events.add("data");
                    return;
                }
                super.sendDataFrame(payload, timeoutMs);
            }
        };
        byte[] pkg = makePackage(3, NEW_VERSION, 2000, 7, (byte) 0xA5, false);

        newSession(ft, new SessionListener(), null).upload(pkg, null);

        assertEquals(NEW_VERSION, dev.installedVersion);
        assertEquals(1, dev.startCount);
        assertTrue(java.util.Arrays.equals(pkg, dev.staging));
    }

    // ----------------------------------------------------- pre-flight checks

    @Test
    public void preflightFailuresDoNotTransmit() throws Exception {
        // Each case: package bytes + expected local status.
        List<byte[]> pkgs = new ArrayList<>();
        List<Integer> expected = new ArrayList<>();

        pkgs.add(makePkgBadMagic());
        expected.add(OtaProtocol.STATUS_ERR_HDR);
        pkgs.add(makePkgUnsigned());
        expected.add(OtaProtocol.STATUS_ERR_SIG);
        pkgs.add(makePackage(2, NEW_VERSION, 1000, 42, (byte) 0xA5, false));
        expected.add(OtaProtocol.STATUS_ERR_HW);
        pkgs.add(makePackage(3, 10200, 1000, 42, (byte) 0xA5, false));
        expected.add(OtaProtocol.STATUS_ERR_ROLLBACK);
        byte[] valid = validPackage();
        pkgs.add(java.util.Arrays.copyOf(valid, valid.length - 1));
        expected.add(OtaProtocol.STATUS_ERR_SIZE);

        for (int i = 0; i < pkgs.size(); i++) {
            FakeOtaDevice dev = new FakeOtaDevice();
            FakeTransport t = new FakeTransport(dev, false);
            try {
                newSession(t, null, null).upload(pkgs.get(i), null);
                fail("case " + i + " should have been rejected locally");
            } catch (OtaException e) {
                assertEquals("case " + i, (int) expected.get(i), e.status);
                assertTrue("case " + i + " must be marked package-fatal", e.packageFatal);
            }
            // Only the initial INFO reached the device; no START/DATA/APPLY.
            assertEquals("case " + i, 1, t.transactCmds.size());
            assertEquals(Integer.valueOf(OtaProtocol.CMD_OTA_INFO), t.transactCmds.get(0));
            assertEquals(0, dev.startCount);
            assertEquals(0, dev.dataFrames);
        }
    }

    private static byte[] makePkgBadMagic() {
        byte[] base = validPackage();
        base[0] ^= 0xFF; // break magic (also breaks hdr crc; magic checked first)
        return base;
    }

    private static byte[] makePkgUnsigned() {
        byte[] comp = new byte[1000];
        CRC32 c = new CRC32();
        c.update(comp, 0, comp.length);
        long crc = c.getValue();
        byte[] hdr = OtaProtocolTest.makeHeader(3, NEW_VERSION, comp.length, comp.length,
                crc, crc, (int) OtaProtocol.OTA_HDR_MAGIC, 1, 0, true);
        return OtaProtocol.concat(OtaProtocol.concat(hdr, comp), new byte[64]);
    }

    // ------------------------------------------- stale session & restarts

    @Test
    public void staleSessionIsAbortedBeforeStart() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        byte[] pkg = validPackage();
        byte[] hdr = java.util.Arrays.copyOf(pkg, 64);
        // Leave a stale session with 128 bytes already received.
        assertEquals(OtaProtocol.STATUS_OK, dev.handle(OtaProtocol.CMD_OTA_START, hdr)[0]);
        byte[] prefix = new byte[4 + 128];
        OtaProtocol.buildDataPayload(0, pkg, 0, 128);
        System.arraycopy(OtaProtocol.buildDataPayload(0, pkg, 0, 128), 0, prefix, 0, prefix.length);
        assertEquals(OtaProtocol.STATUS_OK,
                dev.handle(OtaProtocol.CMD_OTA_DATA, prefix)[0]);
        assertTrue(dev.active);

        FakeTransport t = new FakeTransport(dev, false);
        OtaSession.Result res = newSession(t, new SessionListener(), null).upload(pkg, null);

        assertEquals(NEW_VERSION, dev.installedVersion);
        assertTrue(dev.abortCount >= 1);
        assertTrue(t.transactCmds.contains(OtaProtocol.CMD_OTA_ABORT));
        int abortIdx = t.transactCmds.indexOf(OtaProtocol.CMD_OTA_ABORT);
        int startIdx = t.transactCmds.lastIndexOf(OtaProtocol.CMD_OTA_START);
        assertTrue("ABORT must precede the new START", abortIdx < startIdx);
        assertEquals(NEW_VERSION, res.info.installedVersion);
        assertTrue(java.util.Arrays.equals(pkg, dev.staging));
    }

    @Test
    public void applyCrcMismatchRestartsThenFailsWithoutTouchingMeta() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, false);
        long seqBefore = dev.metaSeq;
        int installedBefore = dev.installedVersion;
        byte[] pkg = makePackage(3, NEW_VERSION, 1000, 42, (byte) 0xA5, true);

        OtaSession s = newSession(t, null, null);
        s.maxRestarts = 2;
        try {
            s.upload(pkg, null);
            fail("CRC mismatch must fail");
        } catch (OtaException e) {
            assertEquals(OtaProtocol.STATUS_ERR_CRC, e.status);
        }
        assertEquals(3, dev.startCount); // initial + 2 restarts
        assertEquals(3, dev.applyCount);
        assertEquals(installedBefore, dev.installedVersion);
        assertEquals(seqBefore, dev.metaSeq);
        assertEquals(OtaProtocol.META_OK, dev.metaState);
        assertFalse(dev.active);
    }

    @Test
    public void applyMetaFailureIsRetried() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        dev.failMetaOnce = true;
        FakeTransport t = new FakeTransport(dev, false);

        newSession(t, null, null).upload(validPackage(), null);

        assertEquals(2, dev.applyCount);
        assertEquals(NEW_VERSION, dev.installedVersion);
    }

    @Test
    public void lostApplyReplyIsTreatedAsAcceptedAndVerifiedAfterReboot() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, false);
        t.loseApplyReplyOnce = true;

        OtaSession.Result res = newSession(t, null, null).upload(validPackage(), null);
        assertEquals(NEW_VERSION, res.info.installedVersion);
        assertEquals(OtaProtocol.META_OK, dev.metaState);
    }

    @Test
    public void erasedSessionMidTransferLeadsToRestart() throws Exception {
        // Simulate the device dropping the session after the first few DATA
        // frames (e.g. ERR_STATE): the session must ABORT/START and finish.
        FakeOtaDevice dev = new FakeOtaDevice();
        final boolean[] dropped = {false};
        FakeTransport t = new FakeTransport(dev, false) {
            @Override
            public OtaReply transact(int cmd, byte[] payload, int timeoutMs) throws OtaException {
                if (cmd == OtaProtocol.CMD_OTA_DATA && dev.dataFrames == 4 && !dropped[0]) {
                    dropped[0] = true;
                    dev.active = false; // session gone on the device
                }
                return super.transact(cmd, payload, timeoutMs);
            }
        };
        OtaSession s = newSession(t, null, null);
        s.maxRestarts = 1;
        s.upload(validPackage(), null);
        assertEquals(NEW_VERSION, dev.installedVersion);
        assertTrue(dev.startCount >= 2);
        assertTrue(dev.abortCount >= 1);
    }

    // ------------------------------------------------------ boot rejection

    @Test
    public void bootRejectAfterBadSignatureReportsClearError() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, false);
        byte[] pkg = makePackage(3, NEW_VERSION, 1000, 42, (byte) 0x00, false); // unsigned sig bytes

        try {
            newSession(t, null, null).upload(pkg, null);
            fail("bootloader must reject");
        } catch (OtaException e) {
            assertEquals(OtaProtocol.STATUS_ERR_SIG, e.status);
            assertTrue(e.getMessage().toLowerCase().contains("rolled back"));
            assertTrue(e.getMessage().toLowerCase().contains("signature"));
        }
        assertEquals(1, dev.bootRejects);
        assertEquals(10215, dev.installedVersion); // old firmware still running
        assertEquals(OtaProtocol.META_FAIL, dev.metaState);
        assertEquals(OtaProtocol.META_OK, dev.okState);
    }

    @Test
    public void rebootPollingRetriesUntilDeviceReturns() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, false);
        t.reconnectFailsRemaining = 3;

        OtaSession.Result res = newSession(t, null, null).upload(validPackage(), null);
        assertEquals(NEW_VERSION, res.info.installedVersion);
        int reconnects = 0;
        for (String e : t.events) if (e.equals("reconnect")) reconnects++;
        assertEquals(4, reconnects);
    }

    // -------------------------------------------------------------- cancel

    @Test
    public void cancelStopsUploadAndAbortsDeviceSession() throws Exception {
        FakeOtaDevice dev = new FakeOtaDevice();
        FakeTransport t = new FakeTransport(dev, false);
        final int[] progress = {0};
        final boolean[] cancelled = {false};
        OtaSession.Listener l = new OtaSession.Listener() {
            @Override public void onPhase(String phase, String message) { }
            @Override public void onInfo(OtaInfo info) { }
            @Override public void onProgress(long sent, long total, long elapsedMs) {
                if (++progress[0] >= 2) cancelled[0] = true;
            }
        };
        try {
            newSession(t, l, () -> cancelled[0]).upload(validPackage(), null);
            fail("cancel must throw");
        } catch (OtaException e) {
            assertTrue(e.isCancelled());
        }
        assertFalse("device session must be aborted on cancel", dev.active);
        assertEquals(10215, dev.installedVersion);
        assertNotNull(t.transactCmds);
    }

    // -------------------------------------------- firmware-model contract

    @Test
    public void fakeDeviceMirrorsFirmwareDataRules() {
        FakeOtaDevice dev = new FakeOtaDevice();
        byte[] hdr = makePackage(3, NEW_VERSION, 32, 1, (byte) 0xA5, false);
        hdr = java.util.Arrays.copyOf(hdr, 64);

        // DATA before START -> ERR_STATE, received 0
        byte[] r = dev.handle(OtaProtocol.CMD_OTA_DATA, OtaProtocol.buildDataPayload(0, new byte[4], 0, 4));
        assertEquals(OtaProtocol.STATUS_ERR_STATE, r[0] & 0xFF);
        assertEquals(0, OtaProtocol.le32(r, 1));

        assertEquals(OtaProtocol.STATUS_OK, dev.handle(OtaProtocol.CMD_OTA_START, hdr)[0]);
        // The package total is 64 + 32 + 64 = 160 bytes.
        // gap
        r = dev.handle(OtaProtocol.CMD_OTA_DATA, OtaProtocol.buildDataPayload(1, new byte[4], 0, 4));
        assertEquals(OtaProtocol.STATUS_ERR_OFFSET, r[0] & 0xFF);
        assertEquals(0, OtaProtocol.le32(r, 1));
        // empty payload after offset
        r = dev.handle(OtaProtocol.CMD_OTA_DATA, new byte[4]);
        assertEquals(OtaProtocol.STATUS_ERR_PARAM, r[0] & 0xFF);
        // oversized DATA
        byte[] over = new byte[4 + OtaProtocol.OTA_DATA_MAX + 1];
        r = dev.handle(OtaProtocol.CMD_OTA_DATA, over);
        assertEquals(OtaProtocol.STATUS_ERR_PARAM, r[0] & 0xFF);
        // in-order 128 bytes accepted
        byte[] ok = OtaProtocol.buildDataPayload(0, new byte[OtaProtocol.OTA_DATA_MAX], 0, OtaProtocol.OTA_DATA_MAX);
        r = dev.handle(OtaProtocol.CMD_OTA_DATA, ok);
        assertEquals(OtaProtocol.STATUS_OK, r[0] & 0xFF);
        assertEquals(OtaProtocol.OTA_DATA_MAX, OtaProtocol.le32(r, 1));
        // past-the-end 128 + 64 > 160
        r = dev.handle(OtaProtocol.CMD_OTA_DATA, OtaProtocol.buildDataPayload(128, new byte[64], 0, 64));
        assertEquals(OtaProtocol.STATUS_ERR_SIZE, r[0] & 0xFF);
        assertEquals(128, OtaProtocol.le32(r, 1));
        // rewind
        r = dev.handle(OtaProtocol.CMD_OTA_DATA, OtaProtocol.buildDataPayload(0, new byte[4], 0, 4));
        assertEquals(OtaProtocol.STATUS_ERR_OFFSET, r[0] & 0xFF);
        assertEquals(128, OtaProtocol.le32(r, 1));
        // APPLY on incomplete upload -> ERR_SIZE, session kept
        r = dev.handle(OtaProtocol.CMD_OTA_APPLY, new byte[0]);
        assertEquals(OtaProtocol.STATUS_ERR_SIZE, r[0] & 0xFF);
        assertTrue(dev.active);
        // ABORT clears the session
        r = dev.handle(OtaProtocol.CMD_OTA_ABORT, new byte[0]);
        assertEquals(OtaProtocol.STATUS_OK, r[0] & 0xFF);
        assertFalse(dev.active);
        byte[] info = dev.handle(OtaProtocol.CMD_OTA_INFO, new byte[0]);
        assertEquals(0, info[3] & 0x01);
        assertEquals(0, OtaProtocol.le32(info, 20));
    }

    @Test
    public void fakeDeviceRejectsMalformedStartHeaders() {
        FakeOtaDevice dev = new FakeOtaDevice();
        int hw = dev.hwId;
        int floor = dev.rollbackFloor;
        assertEquals(OtaProtocol.STATUS_ERR_HDR, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, floor, 32, 32, 0, 0, 0x12345678, 1, 1, true))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_HDR, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, floor, 32, 32, 0, 0, (int) OtaProtocol.OTA_HDR_MAGIC, 2, 1, true))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_HDR, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, floor, 32, 32, 0, 0, (int) OtaProtocol.OTA_HDR_MAGIC, 1, 1, false))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_SIG, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, floor, 32, 32, 0, 0, (int) OtaProtocol.OTA_HDR_MAGIC, 1, 0, true))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_SIZE, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, floor, 0, 32))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_SIZE, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, floor, OtaProtocol.OTA_MAX_COMP_SIZE + 1,
                        OtaProtocol.OTA_APP_SIZE))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_SIZE, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, floor, 128, 64))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_HW, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw == 3 ? 4 : 3, floor, 32, 32))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_PARAM, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, 0, 32, 32))[0] & 0xFF);
        assertEquals(OtaProtocol.STATUS_ERR_ROLLBACK, dev.handle(OtaProtocol.CMD_OTA_START,
                OtaProtocolTest.makeHeader(hw, floor - 1, 32, 32))[0] & 0xFF);
        // START with wrong payload length
        assertEquals(OtaProtocol.STATUS_ERR_PARAM, dev.handle(OtaProtocol.CMD_OTA_START,
                new byte[63])[0] & 0xFF);
        assertFalse("rejected STARTs must not leave a session active", dev.active);
    }
}
