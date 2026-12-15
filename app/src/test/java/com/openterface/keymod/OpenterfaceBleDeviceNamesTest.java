package com.openterface.keymod;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.ParcelUuid;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.UUID;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OpenterfaceBleDeviceNamesTest {

    private static final UUID FFF0 = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb");

    @Test
    public void matchesAdvertisedName_acceptsKnownFamilies() {
        assertTrue(OpenterfaceBleDeviceNames.matchesAdvertisedName("KVM-GO"));
        assertTrue(OpenterfaceBleDeviceNames.matchesAdvertisedName("kvmgo-test"));
        assertTrue(OpenterfaceBleDeviceNames.matchesAdvertisedName("KeyMod"));
        assertTrue(OpenterfaceBleDeviceNames.matchesAdvertisedName("KeyCmd-123"));
        assertTrue(OpenterfaceBleDeviceNames.matchesAdvertisedName("Openterface Mini"));
    }

    @Test
    public void matchesAdvertisedName_rejectsUnknownOrNull() {
        assertFalse(OpenterfaceBleDeviceNames.matchesAdvertisedName("my-device"));
        assertFalse(OpenterfaceBleDeviceNames.matchesAdvertisedName(""));
        assertFalse(OpenterfaceBleDeviceNames.matchesAdvertisedName(null));
    }

    @Test
    public void matchesServiceUuid_acceptsPrimaryServiceOnly() {
        assertTrue(OpenterfaceBleDeviceNames.matchesServiceUuid(FFF0));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuid(
                UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuid(
                UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuid(null));
    }

    @Test
    public void matchesServiceUuids_readsScanRecordList() {
        assertTrue(OpenterfaceBleDeviceNames.matchesServiceUuids(
                Collections.singletonList(new ParcelUuid(FFF0))));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuids(
                Collections.singletonList(new ParcelUuid(
                        UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")))));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuids(null));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuids(Collections.emptyList()));
    }

    @Test
    public void primaryServiceUuid_isFff0() {
        assertTrue(FFF0.equals(OpenterfaceBleDeviceNames.primaryServiceUuid()));
    }

    /** Flags 0x06 + incomplete 16-bit list holding 0xFFF0 + short name "asn". */
    private static final String REAL_ADVERT = "0201060302F0FF040961736E";

    /**
     * A KVM box that advertises the same 0xFFF0 service but is not our hardware: complete 16-bit
     * list, manufacturer data (company 0x0003) and a shortened name. Captured with nRF Connect.
     */
    private static final String LOOKALIKE_ADVERT =
            "020106" + "0303F0FF" + "0AFF0300100F8F1FFB143D" + "09084D43314646423134";

    private static byte[] hex(String value) {
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    @Test
    public void inspect_readsOurFirmwareAdvertisement() {
        OpenterfaceBleDeviceNames.AdvertFacts facts =
                OpenterfaceBleDeviceNames.inspect(hex(REAL_ADVERT));
        assertTrue(facts.targetUuid);
        assertTrue(facts.uuidListIncomplete);
        assertFalse(facts.manufacturerData);
        assertNull(facts.manufacturerHex);
    }

    @Test
    public void inspect_flagsLookalikeAsDifferentFirmware() {
        OpenterfaceBleDeviceNames.AdvertFacts facts =
                OpenterfaceBleDeviceNames.inspect(hex(LOOKALIKE_ADVERT));
        assertTrue(facts.targetUuid);
        assertFalse(facts.uuidListIncomplete);
        assertTrue(facts.manufacturerData);
        assertEquals("0300100F8F1FFB143D", facts.manufacturerHex);
    }

    @Test
    public void inspect_toleratesMissingOrMalformedBytes() {
        assertFalse(OpenterfaceBleDeviceNames.inspect(null).targetUuid);
        assertFalse(OpenterfaceBleDeviceNames.inspect(new byte[0]).targetUuid);
        // Length byte promises more data than the array holds: stop instead of reading past it.
        assertFalse(OpenterfaceBleDeviceNames.inspect(hex("0AFF0300")).targetUuid);
    }
}
