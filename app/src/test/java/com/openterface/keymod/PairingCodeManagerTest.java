package com.openterface.keymod;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.hid.Ch9329InboundParser;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Golden-frame tests for the BLE security / pairing protocol layer (CH9329 command 0x22).
 *
 * <pre>
 *   Read PIN     : 57 AB 00 22 01 07 2C
 *   Set PIN      : 57 AB 00 22 07 04 31 32 33 34 35 36 64   (PIN 123456)
 *   Bond status  : 57 AB 00 22 01 03 28
 *   Erase all    : 57 AB 00 22 01 02 27
 *   PIN rsp      : 57 AB 00 A2 07 00 [6 ASCII digits] E0   (for 123456)
 *   Status rsp   : 57 AB 00 A2 03 00 [count] [limit] A9    (for 1 of 1)
 *   Ack          : 57 AB 00 A2 01 00 A5
 *   Error        : 57 AB 00 E2 01 E5 CA                     (parameter error)
 * </pre>
 *
 * <p>Security responses use 0xA2/0xE2, which must never be confused with the BLE name
 * responses (0xA3/0xE3) or the ECM responses (0xA6/0xA7/0xE6/0xE7).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PairingCodeManagerTest {

    @After
    public void tearDown() {
        // The remembered invite is process-wide; keep the tests order-independent.
        PairingCodeManager.forgetIssuedInvite();
    }

    private static final String GOLDEN_READ_PIN_CMD = "57AB00220107 2C";
    private static final String GOLDEN_SET_PIN_CMD = "57AB00220704313233343536 64";
    private static final String GOLDEN_STATUS_CMD = "57AB00220103 28";
    private static final String GOLDEN_ERASE_CMD = "57AB00220102 27";

    private static final String GOLDEN_PIN_RSP = "57AB00A20700313233343536 E0";
    private static final String GOLDEN_STATUS_RSP = "57AB00A203000101 A9";
    private static final String GOLDEN_ACK_RSP = "57AB00A20100 A5";
    private static final String GOLDEN_ERROR_RSP = "57AB00E201E5 CA";

    // One-time invite code: sub 0x0A issue, 0x0B cancel, 0x0C status.
    private static final String GOLDEN_INVITE_ISSUE_CMD = "57AB0022030A2C01 5E";
    private static final String GOLDEN_INVITE_CANCEL_CMD = "57AB0022010B 30";
    private static final String GOLDEN_INVITE_STATUS_CMD = "57AB0022010C 31";
    /** Issue response: code 448899, TTL 300 s (2C 01 little-endian). */
    private static final String GOLDEN_INVITE_ISSUE_RSP = "57AB00A20900343438383939 2C01 24";
    /** Status response: active, 200 s (C8 00) left. */
    private static final String GOLDEN_INVITE_STATUS_RSP = "57AB00A2040001C800 71";
    /** Status response: no invite outstanding. */
    private static final String GOLDEN_INVITE_IDLE_RSP = "57AB00A20400000000 A8";

    /** BLE name success response — same 0xA? family, different command. */
    private static final String BLE_NAME_RSP = "57AB00A30100 A6";

    // ---------- Command builders ----------

    @Test
    public void buildReadPinCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_READ_PIN_CMD), PairingCodeManager.buildReadPinCommand());
    }

    @Test
    public void buildSetPinCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_SET_PIN_CMD),
                PairingCodeManager.buildSetPinCommand("123456"));
    }

    @Test
    public void buildGetStatusCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_STATUS_CMD), PairingCodeManager.buildGetStatusCommand());
    }

    @Test
    public void buildEraseAllCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_ERASE_CMD), PairingCodeManager.buildEraseAllCommand());
    }

    @Test
    public void buildSetPinCommand_acceptsAllZeroPin() {
        // 000000 is a legal PIN (only the length and digit set are constrained).
        byte[] frame = PairingCodeManager.buildSetPinCommand("000000");
        assertEquals(13, frame.length);
        assertEquals(0x30, frame[6] & 0xFF);
    }

    @Test(expected = IllegalArgumentException.class)
    public void buildSetPinCommand_rejectsShortPin() {
        PairingCodeManager.buildSetPinCommand("12345");
    }

    @Test(expected = IllegalArgumentException.class)
    public void buildSetPinCommand_rejectsNonDigits() {
        PairingCodeManager.buildSetPinCommand("12345a");
    }

    // ---------- Response parsers ----------

    @Test
    public void parsePinResponse_returnsSixDigits() {
        assertEquals("123456", PairingCodeManager.parsePinResponse(hex(GOLDEN_PIN_RSP)));
    }

    @Test
    public void parsePinResponse_rejectsOtherResponseKinds() {
        // Status response has LEN=3, ack has LEN=1, BLE name is a different command.
        assertNull(PairingCodeManager.parsePinResponse(hex(GOLDEN_STATUS_RSP)));
        assertNull(PairingCodeManager.parsePinResponse(hex(GOLDEN_ACK_RSP)));
        assertNull(PairingCodeManager.parsePinResponse(hex(BLE_NAME_RSP)));
    }

    @Test
    public void parsePinResponse_rejectsBadChecksum() {
        byte[] frame = hex(GOLDEN_PIN_RSP);
        frame[frame.length - 1] = 0x00;
        assertNull(PairingCodeManager.parsePinResponse(frame));
    }

    @Test
    public void parseStatusResponse_returnsCountAndLimit() {
        PairingCodeManager.PairingStatus status =
                PairingCodeManager.parseStatusResponse(hex(GOLDEN_STATUS_RSP));
        assertNotNull(status);
        assertEquals(1, status.bondCount);
        assertEquals(1, status.slotLimit);
        assertTrue(status.isSlotFull());
    }

    @Test
    public void parseStatusResponse_freeSlotIsNotFull() {
        // 0 of 1: count=00, limit=01.
        byte[] frame = hex("57AB00A203000001 A8");
        PairingCodeManager.PairingStatus status = PairingCodeManager.parseStatusResponse(frame);
        assertNotNull(status);
        assertEquals(0, status.bondCount);
        assertFalse(status.isSlotFull());
    }

    @Test
    public void parseCommandStatus_readsSuccessAndError() {
        assertEquals(PairingCodeManager.STATUS_SUCCESS,
                PairingCodeManager.parseCommandStatus(hex(GOLDEN_ACK_RSP)));
        assertEquals(PairingCodeManager.ERROR_PARAM,
                PairingCodeManager.parseCommandStatus(hex(GOLDEN_ERROR_RSP)));
        // Default 666666 device answers the read with the default PIN, not an error.
        assertEquals(PairingCodeManager.STATUS_SUCCESS,
                PairingCodeManager.parseCommandStatus(hex(GOLDEN_PIN_RSP)));
        // A BLE name frame is not a security response.
        assertEquals(-1, PairingCodeManager.parseCommandStatus(hex(BLE_NAME_RSP)));
    }

    // ---------- PIN helpers ----------

    @Test
    public void pinValidation_acceptsOnlySixDigits() {
        assertTrue(PairingCodeManager.isValidPin("666666"));
        assertTrue(PairingCodeManager.isValidPin("000000"));
        assertFalse(PairingCodeManager.isValidPin("66666"));
        assertFalse(PairingCodeManager.isValidPin("6666666"));
        assertFalse(PairingCodeManager.isValidPin("66666a"));
        assertFalse(PairingCodeManager.isValidPin(null));
    }

    @Test
    public void defaultPin_is666666() {
        assertEquals("666666", PairingCodeManager.DEFAULT_PIN);
        assertTrue(PairingCodeManager.isDefaultPin("666666"));
        assertFalse(PairingCodeManager.isDefaultPin("123456"));
    }

    @Test
    public void maskPin_hidesEveryDigit() {
        assertEquals("\u2022\u2022\u2022\u2022\u2022\u2022",
                PairingCodeManager.maskPin("123456"));
        assertEquals(6, PairingCodeManager.maskPin(null).length());
    }

    // ---------- Inbound routing ----------

    @Test
    public void parser_forwardsSecurityResponseToPairingListeners() {
        Ch9329InboundParser parser = new Ch9329InboundParser();
        AtomicReference<byte[]> pairingFrame = new AtomicReference<>();
        AtomicReference<byte[]> ecmFrame = new AtomicReference<>();
        parser.addPairingResponseListener(pairingFrame::set);
        parser.addEcmIpResponseListener(ecmFrame::set);

        byte[] frame = hex(GOLDEN_PIN_RSP);
        parser.append(frame, frame.length);

        assertNotNull(pairingFrame.get());
        assertArrayEquals(frame, pairingFrame.get());
        assertNull(ecmFrame.get());
    }

    @Test
    public void parser_routesErrorFrameToPairingListeners() {
        Ch9329InboundParser parser = new Ch9329InboundParser();
        AtomicReference<byte[]> pairingFrame = new AtomicReference<>();
        parser.addPairingResponseListener(pairingFrame::set);

        byte[] frame = hex(GOLDEN_ERROR_RSP);
        parser.append(frame, frame.length);

        assertNotNull(pairingFrame.get());
        assertArrayEquals(frame, pairingFrame.get());
    }

    @Test
    public void parser_doesNotForwardBleNameFrameToPairingListeners() {
        Ch9329InboundParser parser = new Ch9329InboundParser();
        AtomicReference<byte[]> pairingFrame = new AtomicReference<>();
        parser.addPairingResponseListener(pairingFrame::set);

        byte[] frame = hex(BLE_NAME_RSP);
        parser.append(frame, frame.length);

        assertNull(pairingFrame.get());
    }

    @Test
    public void parser_deliversSplitFrameAcrossAppends() {
        Ch9329InboundParser parser = new Ch9329InboundParser();
        AtomicReference<byte[]> pairingFrame = new AtomicReference<>();
        parser.addPairingResponseListener(pairingFrame::set);

        byte[] frame = hex(GOLDEN_STATUS_RSP);
        parser.append(new byte[]{frame[0], frame[1], frame[2]}, 3);
        assertNull(pairingFrame.get());
        parser.append(java.util.Arrays.copyOfRange(frame, 3, frame.length),
                frame.length - 3);

        assertNotNull(pairingFrame.get());
        assertArrayEquals(frame, pairingFrame.get());
    }

    // ---------- One-time invite code ----------

    @Test
    public void buildIssueInviteCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_INVITE_ISSUE_CMD),
                PairingCodeManager.buildIssueInviteCommand(300));
    }

    @Test
    public void buildIssueInviteCommand_clampsLifetime() {
        // The firmware clamps to 30-600 s; the frame must state the effective value.
        assertEquals(30, PairingCodeManager.clampInviteTtl(5));
        assertEquals(600, PairingCodeManager.clampInviteTtl(3600));
        assertEquals(300, PairingCodeManager.clampInviteTtl(300));
        assertArrayEquals(PairingCodeManager.buildIssueInviteCommand(30),
                PairingCodeManager.buildIssueInviteCommand(5));
        assertArrayEquals(PairingCodeManager.buildIssueInviteCommand(600),
                PairingCodeManager.buildIssueInviteCommand(7200));
    }

    @Test
    public void buildCancelInviteCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_INVITE_CANCEL_CMD),
                PairingCodeManager.buildCancelInviteCommand());
    }

    @Test
    public void buildReadInviteStatusCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_INVITE_STATUS_CMD),
                PairingCodeManager.buildReadInviteStatusCommand());
    }

    @Test
    public void parseInviteIssueResponse_returnsCodeAndTtl() {
        PairingCodeManager.InviteCode invite =
                PairingCodeManager.parseInviteIssueResponse(hex(GOLDEN_INVITE_ISSUE_RSP));
        assertNotNull(invite);
        assertEquals("448899", invite.code);
        assertEquals(300, invite.ttlSeconds);
        // The code is a credential: toString must not leak it.
        assertFalse(invite.toString().contains("448899"));
    }

    @Test
    public void parseInviteIssueResponse_rejectsOtherResponseKinds() {
        assertNull(PairingCodeManager.parseInviteIssueResponse(hex(GOLDEN_PIN_RSP)));
        assertNull(PairingCodeManager.parseInviteIssueResponse(hex(GOLDEN_STATUS_RSP)));
        assertNull(PairingCodeManager.parseInviteIssueResponse(hex(GOLDEN_ACK_RSP)));
    }

    @Test
    public void parseInviteIssueResponse_rejectsBadChecksum() {
        byte[] frame = hex(GOLDEN_INVITE_ISSUE_RSP);
        frame[frame.length - 1] = 0x00;
        assertNull(PairingCodeManager.parseInviteIssueResponse(frame));
    }

    @Test
    public void parseInviteStatusResponse_returnsActiveAndRemaining() {
        PairingCodeManager.InviteStatus active =
                PairingCodeManager.parseInviteStatusResponse(hex(GOLDEN_INVITE_STATUS_RSP));
        assertNotNull(active);
        assertTrue(active.active);
        assertEquals(200, active.remainingSeconds);
    }

    @Test
    public void parseInviteStatusResponse_idleInviteIsInactive() {
        PairingCodeManager.InviteStatus idle =
                PairingCodeManager.parseInviteStatusResponse(hex(GOLDEN_INVITE_IDLE_RSP));
        assertNotNull(idle);
        assertFalse(idle.active);
        assertEquals(0, idle.remainingSeconds);
    }

    @Test
    public void parseInviteStatusResponse_rejectsOtherResponseKinds() {
        assertNull(PairingCodeManager.parseInviteStatusResponse(hex(GOLDEN_STATUS_RSP)));
        assertNull(PairingCodeManager.parseInviteStatusResponse(hex(GOLDEN_INVITE_ISSUE_RSP)));
    }

    @Test
    public void unsupportedInviteFirmware_reportsUnsupportedStatus() {
        // Firmware without invite support answers 0xE2 carrying ERROR_UNSUPPORTED.
        assertEquals(PairingCodeManager.ERROR_UNSUPPORTED,
                PairingCodeManager.parseCommandStatus(hex("57AB00E201E3 C8")));
    }

    // ---------- Regression guards ----------

    @Test
    public void addPairingResponseListener_isIdempotent() {
        // The BluetoothService and the ConnectionManager forward to the same parser, so the
        // dialog registers the listener twice; it must still be called once per frame.
        Ch9329InboundParser parser = new Ch9329InboundParser();
        AtomicInteger calls = new AtomicInteger();
        Ch9329InboundParser.PairingResponseListener listener = frame -> calls.incrementAndGet();

        parser.addPairingResponseListener(listener);
        parser.addPairingResponseListener(listener);

        byte[] frame = hex(GOLDEN_ACK_RSP);
        parser.append(frame, frame.length);

        assertEquals(1, calls.get());
    }

    @Test
    public void parseCommandStatus_rejectsTruncatedFrame() {
        // Six bytes leave no room for a checksum, so the frame cannot be validated.
        assertEquals(-1, PairingCodeManager.parseCommandStatus(hex("57AB00A20100")));
    }

    @Test
    public void pinWithLeadingZeros_roundTrips() {
        // "000042" guards ASCII digit order: a shifted payload would parse as a wrong PIN.
        assertArrayEquals(hex("57AB0022070430303030343255"),
                PairingCodeManager.buildSetPinCommand("000042"));
        assertEquals("000042", PairingCodeManager.parsePinResponse(
                hex("57AB00A20700303030303432D1")));
    }

    // ---------- Remembered invite (reopened panel) ----------

    private static final String DEVICE = "AA:BB:CC:DD:EE:FF";

    @Test
    public void rememberedInvite_survivesUntilDeadline() {
        // The panel is rebuilt on every open; the digits must come back with it.
        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() + 60_000L);

        PairingCodeManager.IssuedInvite remembered = PairingCodeManager.getIssuedInvite(DEVICE);
        assertNotNull(remembered);
        assertEquals("448899", remembered.code);
        // The code is a credential: toString must not leak it.
        assertFalse(remembered.toString().contains("448899"));
    }

    @Test
    public void rememberedInvite_isDroppedAfterDeadline() {
        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() - 1L);

        assertNull(PairingCodeManager.getIssuedInvite(DEVICE));
    }

    @Test
    public void rememberedInvite_nullCodeOnlyRefreshesDeadline() {
        // A status probe reports the lifetime but never the digits; refreshing must keep them.
        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() + 60_000L);
        long extended = System.currentTimeMillis() + 120_000L;
        PairingCodeManager.rememberInvite(DEVICE, null, extended);

        PairingCodeManager.IssuedInvite remembered = PairingCodeManager.getIssuedInvite(DEVICE);
        assertNotNull(remembered);
        assertEquals("448899", remembered.code);
        assertEquals(extended, remembered.deadlineMs);
    }

    @Test
    public void rememberedInvite_doesNotLeakToAnotherDevice() {
        // Switching devices must not show the previous device's code on the new panel.
        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() + 60_000L);

        assertNull(PairingCodeManager.getIssuedInvite("11:22:33:44:55:66"));
    }

    @Test
    public void forgetIssuedInvite_clearsMemory() {
        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() + 60_000L);

        PairingCodeManager.forgetIssuedInvite();

        assertNull(PairingCodeManager.getIssuedInvite(DEVICE));
    }

    @Test
    public void handoverPending_suppressesReconnectsOnlyWhileLive() {
        // While a code is outstanding the device is being handed over; the previous owner must
        // not auto-reconnect and tear the newcomer's pairing down.
        assertFalse(PairingCodeManager.isHandoverPending());

        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() + 60_000L);
        assertTrue(PairingCodeManager.isHandoverPending());

        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() - 1L);
        assertFalse(PairingCodeManager.isHandoverPending());

        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() + 60_000L);
        PairingCodeManager.forgetIssuedInvite();
        assertFalse(PairingCodeManager.isHandoverPending());
    }

    @Test
    public void allowLinkReclaim_liftsTheGuardOnlyForItsWindow() throws InterruptedException {
        // The panel releases the link on purpose, but cancelling the code still needs it back:
        // the explicit reclaim must win over the guard, and must not stay open afterwards.
        PairingCodeManager.rememberInvite(DEVICE, "448899", System.currentTimeMillis() + 60_000L);
        assertTrue(PairingCodeManager.isHandoverPending());

        PairingCodeManager.allowLinkReclaim(1L);
        assertFalse(PairingCodeManager.isHandoverPending());
        assertFalse(PairingCodeManager.isHandoverPendingFor(DEVICE));

        Thread.sleep(20L);
        assertTrue(PairingCodeManager.isHandoverPending());
        assertTrue(PairingCodeManager.isHandoverPendingFor(DEVICE));
    }

    @Test
    public void pauseReconnect_lastsForItsWindowOnly() {
        // A reset empties the device's pairing table, so the reconnect that follows it would
        // re-pair at once and write a record straight back into that table.
        assertEquals(0L, PairingCodeManager.reconnectPauseRemainingMs());

        PairingCodeManager.pauseReconnectFor(60_000L);
        assertTrue(PairingCodeManager.reconnectPauseRemainingMs() > 30_000L);

        PairingCodeManager.pauseReconnectFor(0L);
        assertEquals(0L, PairingCodeManager.reconnectPauseRemainingMs());
    }

    // ---------- Helpers ----------

    /** Accepts "57AB00..." with optional spaces and the checksum separated by a space. */
    private static byte[] hex(String text) {
        String cleaned = text.replace(" ", "");
        assertEquals("hex string must have even length: " + text, 0, cleaned.length() % 2);
        byte[] out = new byte[cleaned.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(cleaned.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}