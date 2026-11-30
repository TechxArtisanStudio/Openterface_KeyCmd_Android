package com.openterface.keymod;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.hid.Ch9329InboundParser;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Golden-frame tests for the ECM IP protocol layer.
 *
 * <pre>
 *   GET All  : 57 AB 00 27 01 00 2A
 *   SET All  : 57 AB 00 26 15 00 [host 4][dev 4][mask 4][target_host 4][target_dev 4] 35
 *   Reset    : 57 AB 00 26 01 03 2C
 *   GET rsp  : 57 AB 00 A7 15 00 [20 bytes] B6
 *   SET rsp  : 57 AB 00 A6 01 00 A9
 * </pre>
 *
 * <p>ECM lives in the CH9329 extension command space (0x26/0x27) on both transports, so the
 * BLE-name response (0xA3) must never be mistaken for an ECM config response.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EcmIpManagerTest {

    private static final String GOLDEN_GET_ALL_CMD = "57AB00270100 2A";
    private static final String GOLDEN_RESET_CMD = "57AB00260103 2C";
    private static final String GOLDEN_SET_ALL_CMD =
            "57AB00261500C0A81401C0A81403FFFFFF00C0A81402C0A81405 35";
    private static final String GOLDEN_GET_ALL_RSP =
            "57AB00A71500C0A81401C0A81403FFFFFF00C0A81402C0A81405 B6";
    private static final String GOLDEN_SET_OK_RSP = "57AB00A60100 A9";
    /** BLE name success response (CMD 0xA3, LEN=1) — same code the old ECM GET used. */
    private static final String BLE_NAME_RSP = "57AB00A30100 A6";

    private static EcmIpManager.EcmIpConfig config(
            String host, String dev, String mask, String th, String td) {
        return new EcmIpManager.EcmIpConfig(host, dev, mask, th, td);
    }

    private static EcmIpManager.EcmIpConfig defaultConfig() {
        return config("192.168.20.1", "192.168.20.3", "255.255.255.0",
                "192.168.20.2", "192.168.20.5");
    }

    // ---------- Command builders ----------

    @Test
    public void buildGetAllCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_GET_ALL_CMD), EcmIpManager.buildGetAllCommand());
    }

    @Test
    public void buildResetCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_RESET_CMD), EcmIpManager.buildResetCommand());
    }

    @Test
    public void buildSetAllCommand_isGoldenFrame() {
        assertArrayEquals(hex(GOLDEN_SET_ALL_CMD),
                EcmIpManager.buildSetAllCommand(defaultConfig()));
    }

    @Test(expected = IllegalArgumentException.class)
    public void buildSetAllCommand_rejectsInvalidIp() {
        EcmIpManager.buildSetAllCommand(
                config("192.168.20.256", "192.168.20.3", "255.255.255.0",
                        "192.168.20.2", "192.168.20.5"));
    }

    // ---------- Response parsers ----------

    @Test
    public void parseGetAllResponse_parsesFiveIps() {
        EcmIpManager.EcmIpConfig parsed =
                EcmIpManager.parseGetAllResponse(hex(GOLDEN_GET_ALL_RSP));
        assertNotNull(parsed);
        assertEquals("192.168.20.1", parsed.hostIp);
        assertEquals("192.168.20.3", parsed.devIp);
        assertEquals("255.255.255.0", parsed.subnetMask);
        assertEquals("192.168.20.2", parsed.targetHostIp);
        assertEquals("192.168.20.5", parsed.targetDevIp);
    }

    @Test
    public void parseGetAllResponse_rejectsBleNameFrame() {
        // 0xA3 used to be the ECM GET response; it now belongs to BLE name only.
        assertNull(EcmIpManager.parseGetAllResponse(hex(BLE_NAME_RSP)));
    }

    @Test
    public void parseGetAllResponse_rejectsBadChecksum() {
        byte[] frame = hex(GOLDEN_GET_ALL_RSP);
        frame[frame.length - 1] = 0x00;
        assertNull(EcmIpManager.parseGetAllResponse(frame));
    }

    @Test
    public void parseSetResponse_returnsStatus() {
        assertEquals(EcmIpManager.STATUS_SUCCESS,
                EcmIpManager.parseSetResponse(hex(GOLDEN_SET_OK_RSP)));

        byte[] paramError = hex("57AB00A601E5 8E");
        assertEquals(EcmIpManager.ERROR_PARAM, EcmIpManager.parseSetResponse(paramError));

        // A GET response is not a SET response.
        assertEquals(-1, EcmIpManager.parseSetResponse(hex(GOLDEN_GET_ALL_RSP)));
    }

    // ---------- IP helpers ----------

    @Test
    public void ipBytes_roundTrip() {
        byte[] bytes = EcmIpManager.ipToBytes("10.0.15.254");
        assertArrayEquals(new byte[]{0x0A, 0x00, 0x0F, (byte) 0xFE}, bytes);
        assertEquals("10.0.15.254", EcmIpManager.bytesToIp(bytes));
    }

    @Test
    public void isValidIp_acceptsIpv4AndRejectsGarbage() {
        assertTrue(EcmIpManager.isValidIp("192.168.20.1"));
        assertFalse(EcmIpManager.isValidIp("192.168.20"));
        assertFalse(EcmIpManager.isValidIp("192.168.20.300"));
        assertFalse(EcmIpManager.isValidIp(""));
    }

    // ---------- Inbound routing ----------

    @Test
    public void parser_forwardsEcmGetResponseToEcmListeners() {
        Ch9329InboundParser parser = new Ch9329InboundParser();
        AtomicReference<byte[]> received = new AtomicReference<>();
        parser.addEcmIpResponseListener(received::set);

        byte[] frame = hex(GOLDEN_GET_ALL_RSP);
        parser.append(frame, frame.length);

        assertNotNull(received.get());
        assertArrayEquals(frame, received.get());
    }

    @Test
    public void parser_doesNotForwardBleNameFrameToEcmListeners() {
        Ch9329InboundParser parser = new Ch9329InboundParser();
        AtomicReference<byte[]> received = new AtomicReference<>();
        parser.addEcmIpResponseListener(received::set);

        byte[] frame = hex(BLE_NAME_RSP);
        parser.append(frame, frame.length);

        assertNull(received.get());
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