package com.openterface.keymod.hid;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Unit tests for {@link ConsumerControlHidTransport}.
 *
 * <p>The main testable logic is {@code buildPacketHex(int usageCode)}, a pure
 * function that builds a 10-byte CH9329 Consumer Control frame (CMD 0x03) as
 * a hex string. No USB/Bluetooth mock needed.
 *
 * <h3>Frame format (10 bytes)</h3>
 * <pre>
 *   57 AB 00 03 04 02 {usage} 00 00 {checksum}
 * </pre>
 *
 * <p>Checksum = (0x57+0xAB+0x00+0x03+0x04+0x02+usage) % 256 = (0xB1+usage) % 256.
 */
public class ConsumerControlHidTransportTest {

    /** CC_HEADER byte sum: 0x57+0xAB+0x00+0x03+0x04+0x02 = 267 = 0x10B */
    private static final int HEADER_SUM = 0x10B;

    /**
     * Compute expected checksum for a given usage code.
     */
    private static String expectedChecksum(int usage) {
        return String.format("%02X", (HEADER_SUM + usage) % 256);
    }

    /**
     * Build expected packet hex string for a given usage code.
     */
    private static String expectedPacket(int usage) {
        return String.format("57AB00030402%02X0000", usage & 0xFF) + expectedChecksum(usage);
    }

    // ── buildPacketHex — all valid usage codes ────────────────────────────

    @Test
    public void buildPacketHex_volumeUp() {
        assertEquals(expectedPacket(0x01),
                ConsumerControlHidTransport.buildPacketHex(0x01));
        // Explicit: "57AB000304020100000C"
        assertEquals("57AB00030402010000" + "0C",
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_VOLUME_UP));
    }

    @Test
    public void buildPacketHex_volumeDown() {
        assertEquals(expectedPacket(0x02),
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_VOLUME_DOWN));
    }

    @Test
    public void buildPacketHex_mute() {
        assertEquals(expectedPacket(0x04),
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_MUTE));
    }

    @Test
    public void buildPacketHex_playPause() {
        assertEquals(expectedPacket(0x08),
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_PLAY_PAUSE));
    }

    @Test
    public void buildPacketHex_nextTrack() {
        assertEquals(expectedPacket(0x10),
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_NEXT_TRACK));
    }

    @Test
    public void buildPacketHex_prevTrack() {
        assertEquals(expectedPacket(0x20),
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_PREV_TRACK));
    }

    @Test
    public void buildPacketHex_stop() {
        assertEquals(expectedPacket(0x40),
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_STOP));
    }

    @Test
    public void buildPacketHex_eject() {
        assertEquals(expectedPacket(0x80),
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_EJECT));
    }

    // ── buildPacketHex — release ──────────────────────────────────────────

    @Test
    public void buildPacketHex_release_allZeros() {
        assertEquals(expectedPacket(0x00),
                ConsumerControlHidTransport.buildPacketHex(ConsumerControlHidTransport.USAGE_RELEASE));
        // Explicit: header sum 0x10B % 256 = 0x0B → checksum = "0B"
        assertEquals("57AB00030402000000" + "0B",
                ConsumerControlHidTransport.buildPacketHex(0x00));
    }

    // ── buildPacketHex — frame structure verification ─────────────────────

    @Test
    public void buildPacketHex_packetLength_is20HexChars() {
        // 10 bytes = 20 hex characters
        String packet = ConsumerControlHidTransport.buildPacketHex(0x01);
        assertEquals("Packet should be 20 hex chars (10 bytes)", 20, packet.length());
    }

    @Test
    public void buildPacketHex_checksumMatchesUtil() {
        // Cross-check: the checksum appended by buildPacketHex must match
        // what Ch9329PacketUtil.makeChecksum() would produce independently
        String packet = ConsumerControlHidTransport.buildPacketHex(0x01);
        String body = packet.substring(0, 18); // first 9 bytes (18 hex chars)
        String expectedCs = Ch9329PacketUtil.makeChecksum(body);
        String actualCs = packet.substring(18, 20);
        assertEquals("Checksum should match Ch9329PacketUtil.makeChecksum()", expectedCs, actualCs);
    }

    @Test
    public void buildPacketHex_headerIsAlwaysCorrect() {
        // Verify the fixed header portion for every valid usage code
        for (int usage : new int[]{0x01, 0x02, 0x04, 0x08, 0x10, 0x20, 0x40, 0x80}) {
            String packet = ConsumerControlHidTransport.buildPacketHex(usage);
            assertTrue("Header should start with 57AB00030402",
                    packet.startsWith("57AB00030402"));
        }
    }

    // ── buildPacketHex — edge cases ───────────────────────────────────────

    @Test
    public void buildPacketHex_invalidUsage_doesNotCrash() {
        // Usage 0x03 is not a valid single-bit usage, but the method should
        // not throw — it only logs a warning. Verify it still produces a packet.
        String packet = ConsumerControlHidTransport.buildPacketHex(0x03);
        assertNotNull(packet);
        assertEquals(20, packet.length());
        assertTrue(packet.startsWith("57AB00030402"));
    }

    @Test
    public void buildPacketHex_usageMaskedTo8Bits() {
        // 0x101 should be masked to 0x01 (same as Volume Up)
        String packet256 = ConsumerControlHidTransport.buildPacketHex(0x101);
        String packet1 = ConsumerControlHidTransport.buildPacketHex(0x01);
        assertEquals("Usage should be masked to lower 8 bits", packet1, packet256);
    }

    // ── Usage constants verification ──────────────────────────────────────

    @Test
    public void usageConstants_matchExpectedValues() {
        assertEquals(0x01, ConsumerControlHidTransport.USAGE_VOLUME_UP);
        assertEquals(0x02, ConsumerControlHidTransport.USAGE_VOLUME_DOWN);
        assertEquals(0x04, ConsumerControlHidTransport.USAGE_MUTE);
        assertEquals(0x08, ConsumerControlHidTransport.USAGE_PLAY_PAUSE);
        assertEquals(0x10, ConsumerControlHidTransport.USAGE_NEXT_TRACK);
        assertEquals(0x20, ConsumerControlHidTransport.USAGE_PREV_TRACK);
        assertEquals(0x40, ConsumerControlHidTransport.USAGE_STOP);
        assertEquals(0x80, ConsumerControlHidTransport.USAGE_EJECT);
        assertEquals(0x00, ConsumerControlHidTransport.USAGE_RELEASE);
    }
}
