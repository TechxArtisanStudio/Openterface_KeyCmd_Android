package com.openterface.keymod.ota;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

/** Protocol-layer unit tests: framing, header validation, INFO parsing. */
public class OtaProtocolTest {

    // ---------------------------------------------------------------- frames

    @Test
    public void buildFrameMatchesCh9329Layout() {
        byte[] f = OtaProtocol.buildFrame(OtaProtocol.CMD_OTA_ABORT, new byte[0]);
        assertArrayEquals(new byte[]{0x57, (byte) 0xAB, 0x00, 0x44, 0x00, 0x46}, f);

        byte[] payload = new byte[]{0x01, 0x02, (byte) 0xFF};
        byte[] g = OtaProtocol.buildFrame(OtaProtocol.CMD_OTA_INFO, payload);
        assertEquals(6 + 3, g.length);
        assertEquals(0x57, g[0] & 0xFF);
        assertEquals(0xAB, g[1] & 0xFF);
        assertEquals(0x00, g[2] & 0xFF);
        assertEquals(0x40, g[3] & 0xFF);
        assertEquals(3, g[4] & 0xFF);
        int sum = 0x57 + 0xAB + 0x00 + 0x40 + 0x03 + 0x01 + 0x02 + 0xFF;
        assertEquals(sum & 0xFF, g[8] & 0xFF);
    }

    @Test
    public void buildFrameRejectsOversizePayload() {
        try {
            OtaProtocol.buildFrame(0x42, new byte[256]);
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }

    @Test
    public void dataFrameFitsMtu247() {
        byte[] pkg = new byte[512];
        byte[] payload = OtaProtocol.buildDataPayload(256, pkg, 256, OtaProtocol.OTA_DATA_MAX);
        byte[] frame = OtaProtocol.buildFrame(OtaProtocol.CMD_OTA_DATA, payload);
        assertEquals(4 + 128, payload.length);
        assertEquals(6 + 4 + 128, frame.length);
        assertTrue("frame must fit MTU 247 - 3", frame.length <= 247 - 3);
        assertEquals(256, OtaProtocol.le32(payload, 0));
    }

    private static byte[] replyFrame(int rawCmd, byte[] payload) {
        byte[] frame = new byte[6 + payload.length];
        frame[0] = 0x57;
        frame[1] = (byte) 0xAB;
        frame[2] = 0x00;
        frame[3] = (byte) rawCmd;
        frame[4] = (byte) payload.length;
        System.arraycopy(payload, 0, frame, 5, payload.length);
        frame[5 + payload.length] = (byte) OtaProtocol.checksum(frame, 0, 5 + payload.length);
        return frame;
    }

    @Test
    public void parserHandlesSplitFramesAndNoise() {
        List<Integer> cmds = new ArrayList<>();
        List<byte[]> payloads = new ArrayList<>();
        Ch9329FrameParser p = new Ch9329FrameParser((cmd, raw, payload) -> {
            cmds.add(cmd);
            payloads.add(payload);
        });

        byte[] info = replyFrame(0xC0, new byte[]{0x00, 0x01, 0x03});
        // HID ACK frame (0x82) precedes the OTA reply and must be delivered to the sink too.
        byte[] hidAck = replyFrame(0x82, new byte[]{0x00});
        byte[] stream = OtaProtocol.concat(OtaProtocol.concat(hidAck, info), info);
        // Feed byte-by-byte to exercise split header/length boundaries.
        for (byte b : stream) {
            p.feed(new byte[]{b});
        }
        assertEquals(3, cmds.size());
        assertEquals((0x82 & 0x3F), (int) cmds.get(0));
        assertEquals((0x40 & 0x3F), (int) cmds.get(1));
        assertEquals((0x40 & 0x3F), (int) cmds.get(2));
        assertArrayEquals(new byte[]{0x00, 0x01, 0x03}, payloads.get(1));
    }

    @Test
    public void parserResyncsAfterBadChecksum() {
        List<byte[]> got = new ArrayList<>();
        Ch9329FrameParser p = new Ch9329FrameParser((cmd, raw, payload) -> got.add(payload));
        byte[] bad = replyFrame(0xC0, new byte[]{0x11, 0x22});
        bad[bad.length - 1] ^= 0x01; // corrupt checksum
        byte[] good = replyFrame(0xC0, new byte[]{0x33, 0x44});
        p.feed(OtaProtocol.concat(bad, good));
        assertEquals(1, got.size());
        assertArrayEquals(new byte[]{0x33, 0x44}, got.get(0));
    }

    @Test
    public void parserExposesRawReplyCommandSoStartIsNotConfusedWithGetInfo() {
        List<Integer> rawCmds = new ArrayList<>();
        Ch9329FrameParser p = new Ch9329FrameParser((cmd, raw, payload) -> rawCmds.add(raw));
        // GET_INFO reply (0x81) arrives while a START (0x41) request is pending: the OTA
        // transports match rawCmd == (pending | 0xC0), so 0xC1 matches and 0x81 does not.
        p.feed(replyFrame(0x81, new byte[]{0x00, 0x01, 0x03}));
        p.feed(replyFrame(0xC1, new byte[]{0x00}));
        assertEquals(2, rawCmds.size());
        assertEquals(0x81, (int) rawCmds.get(0));
        assertEquals(0xC1, (int) rawCmds.get(1));
        int pendingStart = OtaProtocol.CMD_OTA_START;
        assertFalse(rawCmds.get(0) == ((pendingStart | 0xC0) & 0xFF));
        assertTrue(rawCmds.get(1) == ((pendingStart | 0xC0) & 0xFF));
    }

    // ---------------------------------------------------------------- headers

    static byte[] makeHeader(int hwId, long fwVersion, long compSize, long rawSize,
                             long rawCrc, long compCrc, int magic, int hdrVer, int flags,
                             boolean fixCrc) {
        byte[] h = new byte[64];
        putLe32(h, 0, magic);
        h[4] = (byte) hdrVer;
        h[5] = (byte) hwId;
        h[6] = (byte) (flags & 0xFF);
        h[7] = (byte) ((flags >> 8) & 0xFF);
        putLe32(h, 8, fwVersion);
        putLe32(h, 12, rawSize);
        putLe32(h, 16, compSize);
        putLe32(h, 20, rawCrc);
        putLe32(h, 24, compCrc);
        long crc = OtaHeader.crc32(h, 0, 28);
        if (!fixCrc) crc ^= 1;
        putLe32(h, 28, crc);
        // bytes 32..63 = payload hash (zeros in synthetic headers)
        return h;
    }

    static byte[] makeHeader(int hwId, long fwVersion, long compSize, long rawSize) {
        return makeHeader(hwId, fwVersion, compSize, rawSize, 0, 0,
                (int) OtaProtocol.OTA_HDR_MAGIC, 1, OtaProtocol.OTA_HDR_FLAG_SIGNED, true);
    }

    static void putLe32(byte[] b, int off, long v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >>> 8) & 0xFF);
        b[off + 2] = (byte) ((v >>> 16) & 0xFF);
        b[off + 3] = (byte) ((v >>> 24) & 0xFF);
    }

    private static OtaInfo info(long floor, int hwId) {
        return new OtaInfo(0, 1, hwId, false, floor, floor,
                OtaProtocol.OTA_MAX_COMP_SIZE, OtaProtocol.OTA_APP_SIZE, 0,
                OtaProtocol.META_OK, 0, OtaProtocol.META_OK, 1);
    }

    @Test
    public void headerValidationMirrorsFirmwareCases() throws Exception {
        int hw = 3;
        OtaInfo dev = info(100, hw);

        // Synthetic 32-byte payload, package total = 64 + 32 + 64 = 160.
        byte[] valid = makeHeader(hw, 100, 32, 32);
        assertEquals(OtaProtocol.STATUS_OK,
                OtaHeader.parse(valid).validateAgainst(dev, 160));

        assertEquals(OtaProtocol.STATUS_ERR_HDR,
                OtaHeader.parse(makeHeader(hw, 100, 32, 32, 0, 0, 0x12345678, 1, 1, true))
                        .validateAgainst(dev, 160));
        assertEquals(OtaProtocol.STATUS_ERR_HDR,
                OtaHeader.parse(makeHeader(hw, 100, 32, 32, 0, 0, (int) OtaProtocol.OTA_HDR_MAGIC,
                        2, 1, true)).validateAgainst(dev, 160));
        assertEquals(OtaProtocol.STATUS_ERR_HDR,
                OtaHeader.parse(makeHeader(hw, 100, 32, 32, 0, 0, (int) OtaProtocol.OTA_HDR_MAGIC,
                        1, 1, false)).validateAgainst(dev, 160));
        assertEquals(OtaProtocol.STATUS_ERR_SIG,
                OtaHeader.parse(makeHeader(hw, 100, 32, 32, 0, 0, (int) OtaProtocol.OTA_HDR_MAGIC,
                        1, 0, true)).validateAgainst(dev, 160));
        assertEquals(OtaProtocol.STATUS_ERR_SIZE,
                OtaHeader.parse(makeHeader(hw, 100, 0, 32)).validateAgainst(dev, 128));
        assertEquals(OtaProtocol.STATUS_ERR_SIZE,
                OtaHeader.parse(makeHeader(hw, 100, OtaProtocol.OTA_MAX_COMP_SIZE + 1,
                        OtaProtocol.OTA_APP_SIZE)).validateAgainst(dev,
                        OtaProtocol.OTA_HDR_SIZE + OtaProtocol.OTA_MAX_COMP_SIZE + 1L + OtaProtocol.OTA_SIG_SIZE));
        assertEquals(OtaProtocol.STATUS_ERR_SIZE,
                OtaHeader.parse(makeHeader(hw, 100, 32, 0)).validateAgainst(dev, 160));
        assertEquals(OtaProtocol.STATUS_ERR_SIZE,
                OtaHeader.parse(makeHeader(hw, 100, 32, OtaProtocol.OTA_APP_SIZE + 1))
                        .validateAgainst(dev, 160));
        assertEquals(OtaProtocol.STATUS_ERR_SIZE,
                OtaHeader.parse(makeHeader(hw, 100, 128, 64)).validateAgainst(dev,
                        64 + 128 + 64));
        assertEquals(OtaProtocol.STATUS_ERR_HW,
                OtaHeader.parse(makeHeader(hw == 3 ? 4 : 3, 100, 32, 32))
                        .validateAgainst(dev, 160));
        assertEquals(OtaProtocol.STATUS_ERR_PARAM,
                OtaHeader.parse(makeHeader(hw, 0, 32, 32)).validateAgainst(dev, 160));
        assertEquals(OtaProtocol.STATUS_ERR_ROLLBACK,
                OtaHeader.parse(makeHeader(hw, 99, 32, 32)).validateAgainst(dev, 160));
        // Total length mismatch (file truncated / trailing bytes).
        assertEquals(OtaProtocol.STATUS_ERR_SIZE,
                OtaHeader.parse(valid).validateAgainst(dev, 159));
        assertEquals(OtaProtocol.STATUS_ERR_SIZE,
                OtaHeader.parse(valid).validateAgainst(dev, 161));
    }

    @Test
    public void headerParsesFieldsCorrectly() throws Exception {
        byte[] h = makeHeader(3, 10215, 148105, 222020, 0x638111e0L, 0x10c5b6efL,
                (int) OtaProtocol.OTA_HDR_MAGIC, 1, 1, true);
        OtaHeader hdr = OtaHeader.parse(h);
        assertEquals(OtaProtocol.OTA_HDR_MAGIC, hdr.magic);
        assertEquals(1, hdr.hdrVer);
        assertEquals(3, hdr.hwId);
        assertTrue(hdr.isSignedFlag());
        assertEquals(10215, hdr.fwVersion);
        assertEquals(222020, hdr.rawSize);
        assertEquals(148105, hdr.compSize);
        assertEquals(0x638111e0L, hdr.rawCrc32);
        assertEquals(0x10c5b6efL, hdr.compCrc32);
        assertEquals(64 + 148105 + 64, hdr.expectedPackageSize());
    }

    // ---------------------------------------------------------------- INFO

    @Test
    public void infoParseLayout() throws Exception {
        byte[] r = new byte[32];
        r[0] = 0x00;
        r[1] = 0x01;
        r[2] = 0x03;
        r[3] = 0x01;
        putLe32(r, 4, 10215);
        putLe32(r, 8, 10215);
        putLe32(r, 12, 159616);
        putLe32(r, 16, 245760);
        putLe32(r, 20, 512);
        r[24] = 2;
        r[25] = 1;
        r[26] = 2;
        r[27] = 0;
        putLe32(r, 28, 7);
        OtaInfo info = OtaInfo.parse(r);
        assertEquals(0, info.status);
        assertEquals(1, info.proto);
        assertEquals(3, info.hwId);
        assertTrue(info.uploadActive);
        assertEquals(10215, info.installedVersion);
        assertEquals(10215, info.rollbackFloor);
        assertEquals(159616, info.maxCompSize);
        assertEquals(245760, info.maxRawSize);
        assertEquals(512, info.received);
        assertEquals(2, info.metaState);
        assertEquals(1, info.metaFlags);
        assertEquals(2, info.okState);
        assertEquals(7, info.metaSeq);
        assertTrue(info.isValidDevice());
    }

    @Test
    public void statusMessagesCoverAcceptanceErrorPaths() {
        assertTrue(OtaProtocol.statusMessage(OtaProtocol.STATUS_ERR_HDR).toLowerCase().contains("header"));
        assertTrue(OtaProtocol.statusMessage(OtaProtocol.STATUS_ERR_HW).toLowerCase().contains("hardware"));
        assertTrue(OtaProtocol.statusMessage(OtaProtocol.STATUS_ERR_ROLLBACK).toLowerCase().contains("rollback"));
        assertTrue(OtaProtocol.statusMessage(OtaProtocol.STATUS_ERR_SIG).toLowerCase().contains("signature"));
        assertTrue(OtaProtocol.statusMessage(OtaProtocol.STATUS_ERR_DENIED).toLowerCase().contains("denied"));
        assertTrue(OtaProtocol.isPackageFatalStatus(OtaProtocol.STATUS_ERR_HDR));
        assertTrue(OtaProtocol.isPackageFatalStatus(OtaProtocol.STATUS_ERR_HW));
        assertTrue(OtaProtocol.isPackageFatalStatus(OtaProtocol.STATUS_ERR_ROLLBACK));
        assertTrue(OtaProtocol.isPackageFatalStatus(OtaProtocol.STATUS_ERR_SIG));
        assertTrue(OtaProtocol.isRestartableStatus(OtaProtocol.STATUS_ERR_CRC));
        assertFalse(OtaProtocol.isPackageFatalStatus(OtaProtocol.STATUS_ERR_OFFSET));
    }

    // ---------------------------------------------------- real package header

    @Test
    public void realBenchPackageHeaderIsAccepted() throws Exception {
        java.io.File f = new java.io.File(System.getProperty("user.home")
                + "/projects/Openterface/Openterface_KM/output/openterface-km-firmware-keymod-plus-v10215.ota");
        org.junit.Assume.assumeTrue(f.isFile());
        byte[] pkg = java.nio.file.Files.readAllBytes(f.toPath());
        OtaHeader hdr = OtaHeader.parse(pkg);
        assertEquals(3, hdr.hwId);
        assertEquals(10215, hdr.fwVersion);
        assertEquals(pkg.length, hdr.expectedPackageSize());
        assertEquals(OtaProtocol.STATUS_OK, hdr.validateLocal());
        OtaInfo dev = info(10215, 3);
        assertEquals(OtaProtocol.STATUS_OK, hdr.validateAgainst(dev, pkg.length));
        // Header CRC must be identical to zlib.crc32 over the first 28 bytes.
        CRC32 crc = new CRC32();
        crc.update(pkg, 0, 28);
        assertEquals(crc.getValue(), hdr.hdrCrc32);
        // Payload CRC must match the header (firmware checks it at APPLY).
        CRC32 comp = new CRC32();
        comp.update(pkg, 64, (int) hdr.compSize);
        assertEquals(comp.getValue(), hdr.compCrc32);
    }

    // random access helper unused warning suppression
    @SuppressWarnings("unused")
    private static byte[] randomBytes(int n, long seed) {
        byte[] b = new byte[n];
        new Random(seed).nextBytes(b);
        return b;
    }

    @SuppressWarnings("unused")
    private static byte[] concatAll(byte[]... parts) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        for (byte[] p : parts) bos.write(p, 0, p.length);
        return bos.toByteArray();
    }
}
