package com.openterface.keymod.hid;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Unit tests for {@link Ch9329PacketUtil}.
 *
 * <p>Ch9329PacketUtil provides two foundational utilities used by every HID
 * transport (keyboard, mouse, consumer control):
 * <ul>
 *   <li>{@code makeChecksum} — CH9329 frame checksum (sum of all bytes mod 256)</li>
 *   <li>{@code hexStringToByteArray} — hex string to byte array conversion</li>
 * </ul>
 *
 * <p>All expected checksum values are hand-verified against the protocol spec
 * and cross-checked with hardcoded release packets in production code
 * (e.g. {@code "57AB00020800000000000000000C"} in KeyboardHidTransport).
 */
public class Ch9329PacketUtilTest {

    // ── makeChecksum ──────────────────────────────────────────────────────

    @Test
    public void makeChecksum_keyboardPressPacket_ctrlPlusA() {
        // Real keyboard press packet: Ctrl+A
        // 57+AB+00+02+08+01+00+04+00+00+00+00+00 = 273 → 273%256 = 17 = 0x11
        assertEquals("11", Ch9329PacketUtil.makeChecksum("57AB0002080100040000000000"));
    }

    @Test
    public void makeChecksum_keyboardReleasePacket_matchesHardcoded() {
        // KeyboardHidTransport.sendAllKeysReleased() hardcodes "...0C"
        // 57+AB+00+02+08+00+00+00+00+00+00+00+00 = 268 → 268%256 = 12 = 0x0C
        assertEquals("0C", Ch9329PacketUtil.makeChecksum("57AB0002080000000000000000"));
    }

    @Test
    public void makeChecksum_mouseReleasePacket_matchesHardcoded() {
        // MouseRelHidTransport.releaseAll() hardcodes "...0D"
        // 57+AB+00+05+05+01+00+00+00+00 = 269 → 269%256 = 13 = 0x0D
        assertEquals("0D", Ch9329PacketUtil.makeChecksum("57AB0005050100000000"));
    }

    @Test
    public void makeChecksum_consumerControlVolumeUp() {
        // Consumer Control packet (CMD 0x03) with usage 0x01 (Volume Up)
        // 57+AB+00+03+04+02+01+00 = 268 → 268%256 = 12 = 0x0C
        assertEquals("0C", Ch9329PacketUtil.makeChecksum("57AB000304020100"));
    }

    @Test
    public void makeChecksum_emptyString_returnsZero() {
        assertEquals("00", Ch9329PacketUtil.makeChecksum(""));
    }

    @Test
    public void makeChecksum_singleByteFF() {
        // 0xFF = 255 → 255%256 = 255 = 0xFF
        assertEquals("FF", Ch9329PacketUtil.makeChecksum("FF"));
    }

    @Test
    public void makeChecksum_overflowWrap256_returnsZero() {
        // 0xFF + 0x01 = 256 → 256%256 = 0 = 0x00
        assertEquals("00", Ch9329PacketUtil.makeChecksum("FF01"));
    }

    @Test
    public void makeChecksum_overflowWrap257_returnsOne() {
        // 0xFF + 0x02 = 257 → 257%256 = 1 = 0x01
        assertEquals("01", Ch9329PacketUtil.makeChecksum("FF02"));
    }

    // ── hexStringToByteArray ──────────────────────────────────────────────

    @Test
    public void hexStringToByteArray_twoBytes_highByte() {
        byte[] result = Ch9329PacketUtil.hexStringToByteArray("57AB");
        assertEquals(2, result.length);
        assertEquals(0x57, result[0]);
        assertEquals((byte) 0xAB, result[1]);
    }

    @Test
    public void hexStringToByteArray_emptyString() {
        byte[] result = Ch9329PacketUtil.hexStringToByteArray("");
        assertEquals(0, result.length);
    }

    @Test
    public void hexStringToByteArray_singleByte00() {
        byte[] result = Ch9329PacketUtil.hexStringToByteArray("00");
        assertEquals(1, result.length);
        assertEquals(0x00, result[0]);
    }

    @Test
    public void hexStringToByteArray_singleByteFF() {
        byte[] result = Ch9329PacketUtil.hexStringToByteArray("FF");
        assertEquals(1, result.length);
        assertEquals((byte) 0xFF, result[0]); // -1 as signed byte
    }

    @Test
    public void hexStringToByteArray_fullRange() {
        byte[] result = Ch9329PacketUtil.hexStringToByteArray("0123456789ABCDEF");
        assertEquals(8, result.length);
        assertEquals(0x01, result[0]);
        assertEquals(0x23, result[1]);
        assertEquals(0x45, result[2]);
        assertEquals(0x67, result[3]);
        assertEquals((byte) 0x89, result[4]);
        assertEquals((byte) 0xAB, result[5]);
        assertEquals((byte) 0xCD, result[6]);
        assertEquals((byte) 0xEF, result[7]);
    }

    @Test
    public void hexStringToByteArray_lowercase() {
        byte[] result = Ch9329PacketUtil.hexStringToByteArray("0123456789abcdef");
        assertEquals(8, result.length);
        assertEquals(0x01, result[0]);
        assertEquals(0x23, result[1]);
        assertEquals((byte) 0xEF, result[7]);
    }

    // ── hexStringToByteArray — error cases ────────────────────────────────

    @Test(expected = IllegalArgumentException.class)
    public void hexStringToByteArray_oddLength_throws() {
        Ch9329PacketUtil.hexStringToByteArray("57A");
    }

    @Test
    public void hexStringToByteArray_invalidChars_throwsOrProducesGarbage() {
        // Character.digit('Z', 16) returns -1; production code does NOT validate input.
        // The method either throws (if implementation changes) or silently produces
        // wrong data. Either way the test must catch the problem.
        try {
            byte[] result = Ch9329PacketUtil.hexStringToByteArray("ZZZZ");
            // If no exception thrown, the bytes should be wrong (not 0x00)
            // This documents the current lenient behavior
            assertFalse("Invalid hex should not produce zero bytes silently",
                    result[0] == 0x00 && result[1] == 0x00);
        } catch (IllegalArgumentException expected) {
            // Good — invalid input was rejected
            // (covers both IllegalArgumentException and NumberFormatException)
        }
    }
}
