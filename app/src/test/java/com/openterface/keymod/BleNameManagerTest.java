package com.openterface.keymod;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Protocol and rule tests for CH9329 BLE name management.
 *
 * <pre>
 *   Set name  : 57 AB 00 23 &lt;len&gt; &lt;utf8&gt; &lt;sum&gt;
 *   Response  : 57 AB 00 A3 01 00 &lt;sum&gt;   (0xA3 success / 0xE3 error)
 *   Reset name: 57 AB 00 31 01 00 &lt;sum&gt;
 *   Response  : 57 AB 00 B1 01 00 &lt;sum&gt;   (0xB1 success / 0xF1 error)
 * </pre>
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BleNameManagerTest {

    // ---------- Validation ----------

    @Test
    public void validateName_asciiAtLimit_isOk() {
        assertEquals(BleNameManager.NameError.OK,
                BleNameManager.validateName("abcdefghijklmnopqrst"));
    }

    @Test
    public void validateName_asciiOverLimit_isTooLong() {
        assertEquals(BleNameManager.NameError.TOO_LONG,
                BleNameManager.validateName("abcdefghijklmnopqrstu"));
    }

    @Test
    public void validateName_multibyteCountsUtf8Bytes() {
        // 6 CJK characters = 18 bytes, 7 = 21 bytes.
        assertEquals(BleNameManager.NameError.OK,
                BleNameManager.validateName("\u4e2d\u6587\u4e2d\u6587\u4e2d\u6587"));
        assertEquals(BleNameManager.NameError.TOO_LONG,
                BleNameManager.validateName("\u4e2d\u6587\u4e2d\u6587\u4e2d\u6587\u4e2d"));
    }

    @Test
    public void validateName_controlCharacters_areRejected() {
        assertEquals(BleNameManager.NameError.CONTROL_CHARACTER,
                BleNameManager.validateName("kvm\ngo"));
        assertEquals(BleNameManager.NameError.CONTROL_CHARACTER,
                BleNameManager.validateName("kvm\tgo"));
        assertEquals(BleNameManager.NameError.CONTROL_CHARACTER,
                BleNameManager.validateName("kvm\u007Fgo"));
    }

    @Test
    public void validateName_c1AndFormatCharacters_areRejected() {
        assertEquals(BleNameManager.NameError.CONTROL_CHARACTER,
                BleNameManager.validateName("kvm\u0085go"));
        assertEquals(BleNameManager.NameError.CONTROL_CHARACTER,
                BleNameManager.validateName("kvm\u009Fgo"));
        assertEquals(BleNameManager.NameError.CONTROL_CHARACTER,
                BleNameManager.validateName("kvm\u200Bgo"));
        assertEquals(BleNameManager.NameError.CONTROL_CHARACTER,
                BleNameManager.validateName("\uFEFFkvm"));
    }

    @Test
    public void validateName_blankInput_isEmpty() {
        assertEquals(BleNameManager.NameError.EMPTY, BleNameManager.validateName(null));
        assertEquals(BleNameManager.NameError.EMPTY, BleNameManager.validateName(""));
        assertEquals(BleNameManager.NameError.EMPTY, BleNameManager.validateName("   "));
    }

    @Test
    public void validateName_unpairedSurrogate_isInvalidEncoding() {
        assertEquals(BleNameManager.NameError.INVALID_ENCODING,
                BleNameManager.validateName("kvm\uD800"));
    }

    @Test
    public void utf8Length_matchesEncodedBytes() {
        assertEquals(0, BleNameManager.utf8Length(null));
        assertEquals(3, BleNameManager.utf8Length("kvm"));
        assertEquals(6, BleNameManager.utf8Length("\u4e2d\u6587"));
    }

    // ---------- Command builders ----------

    @Test
    public void buildSetNameCommand_matchesGoldenFrame() {
        byte[] expected = hex("57AB00230A6B766D676F2D7465737440");
        assertArrayEquals(expected, BleNameManager.buildSetNameCommand("kvmgo-test"));
    }

    @Test
    public void buildSetNameCommand_preservesSurroundingSpaces() {
        byte[] withSpaces = BleNameManager.buildSetNameCommand(" kvm ");
        assertEquals(5, withSpaces[4] & 0xFF);
        assertEquals(' ', withSpaces[5] & 0xFF);
        assertEquals(' ', withSpaces[9] & 0xFF);
    }

    @Test(expected = IllegalArgumentException.class)
    public void buildSetNameCommand_rejectsControlCharacter() {
        BleNameManager.buildSetNameCommand("kvm\n");
    }

    @Test(expected = IllegalArgumentException.class)
    public void buildSetNameCommand_rejectsTooLongName() {
        BleNameManager.buildSetNameCommand("abcdefghijklmnopqrstu");
    }

    @Test
    public void buildResetNameCommand_matchesGoldenFrame() {
        assertArrayEquals(hex("57AB0031010034"), BleNameManager.buildResetNameCommand());
    }

    // ---------- Response parsing ----------

    @Test
    public void parseSetNameResponse_success_returnsZero() {
        assertEquals(BleNameManager.STATUS_SUCCESS,
                BleNameManager.parseSetNameResponse(hex("57AB00A30100A6")));
    }

    @Test
    public void parseSetNameResponse_error_returnsErrorCode() {
        assertEquals(BleNameManager.ERROR_PARAM,
                BleNameManager.parseSetNameResponse(hex("57AB00E301E5CB")));
    }

    @Test
    public void parseSetNameResponse_rejectsBadChecksum() {
        assertEquals(-1, BleNameManager.parseSetNameResponse(hex("57AB00A3010000")));
    }

    @Test
    public void parseSetNameResponse_rejectsShortFrame() {
        assertEquals(-1, BleNameManager.parseSetNameResponse(hex("57AB00A301")));
        assertEquals(-1, BleNameManager.parseSetNameResponse(null));
    }

    @Test
    public void parseSetNameResponse_rejectsWrongCommand() {
        assertEquals(-1, BleNameManager.parseSetNameResponse(hex("57AB00B10100B4")));
    }

    @Test
    public void parseResetNameResponse_success_returnsZero() {
        assertEquals(BleNameManager.STATUS_SUCCESS,
                BleNameManager.parseResetNameResponse(hex("57AB00B10100B4")));
    }

    @Test
    public void parseResetNameResponse_error_returnsErrorCode() {
        assertEquals(BleNameManager.ERROR_FLASH_ERASE,
                BleNameManager.parseResetNameResponse(hex("57AB00F101E9DD")));
    }

    @Test
    public void parseResetNameResponse_rejectsSetNameFrame() {
        assertEquals(-1, BleNameManager.parseResetNameResponse(hex("57AB00A30100A6")));
    }

    private static byte[] hex(String hex) {
        int n = hex.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
