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

    private static final UUID SHARED_SERVICE = UUID.fromString("00000001-e3ec-4c1b-96b1-29195b8d5096");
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
    public void matchesServiceUuid_acceptsSharedAndLegacyOnly() {
        assertTrue(OpenterfaceBleDeviceNames.matchesServiceUuid(SHARED_SERVICE));
        assertTrue(OpenterfaceBleDeviceNames.matchesServiceUuid(FFF0));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuid(
                UUID.fromString("00000002-e3ec-4c1b-96b1-29195b8d5096")));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuid(
                UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuid(
                UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuid(null));
    }

    @Test
    public void matchesServiceUuids_readsScanRecordList() {
        assertTrue(OpenterfaceBleDeviceNames.matchesServiceUuids(
                Collections.singletonList(new ParcelUuid(SHARED_SERVICE))));
        assertTrue(OpenterfaceBleDeviceNames.matchesServiceUuids(
                Collections.singletonList(new ParcelUuid(FFF0))));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuids(
                Collections.singletonList(new ParcelUuid(
                        UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")))));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuids(null));
        assertFalse(OpenterfaceBleDeviceNames.matchesServiceUuids(Collections.emptyList()));
    }

    @Test
    public void primaryServiceUuid_isSharedUuid() {
        assertTrue(SHARED_SERVICE.equals(OpenterfaceBleDeviceNames.primaryServiceUuid()));
        assertFalse(FFF0.equals(OpenterfaceBleDeviceNames.primaryServiceUuid()));
    }

    /** Flags 0x06 + incomplete 16-bit list holding 0xFFF0 + short name "asn". */
    private static final String REAL_ADVERT = "0201060302F0FF040961736E";

    /**
     * Dual-broadcast firmware (P1/P2): flags + legacy incomplete 16-bit 0xFFF0 + shared 128-bit
     * service in a complete list. 25-byte prefix, no name in the main advertisement.
     */
    private static final String DUAL_UUID_ADVERT =
            "020106" + "0302F0FF" + "110796508D5B1929B1961B4CECE301000000";

    /** Final-state firmware (P3): flags + shared 128-bit service only + short name "KeyMod". */
    private static final String SHARED_ONLY_ADVERT =
            "020106" + "110796508D5B1929B1961B4CECE301000000" + "07094B65794D6F64";

    /** Advertises the shared family's TX slot UUID (slot 2) as a service: not our service. */
    private static final String OTHER_SHARED_SLOT_ADVERT =
            "020106" + "110796508D5B1929B1961B4CECE302000000";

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
    public void inspect_recognizesDualUuidAdvertisement() {
        OpenterfaceBleDeviceNames.AdvertFacts facts =
                OpenterfaceBleDeviceNames.inspect(hex(DUAL_UUID_ADVERT));
        assertTrue(facts.targetUuid);
        assertTrue(facts.uuidListIncomplete);
        assertFalse(facts.manufacturerData);
        assertNull(facts.manufacturerHex);
    }

    @Test
    public void inspect_recognizesSharedUuidOnlyAdvertisement() {
        OpenterfaceBleDeviceNames.AdvertFacts facts =
                OpenterfaceBleDeviceNames.inspect(hex(SHARED_ONLY_ADVERT));
        assertTrue(facts.targetUuid);
        assertFalse(facts.uuidListIncomplete);
        assertFalse(facts.manufacturerData);
        assertNull(facts.manufacturerHex);
    }

    @Test
    public void inspect_ignoresOther128BitServiceUuids() {
        assertFalse(OpenterfaceBleDeviceNames.inspect(hex(OTHER_SHARED_SLOT_ADVERT)).targetUuid);
        // Length byte promises a 16-byte UUID but the array ends early: stop, don't read past it.
        assertFalse(OpenterfaceBleDeviceNames.inspect(hex("020106110796")).targetUuid);
    }

    @Test
    public void inspect_toleratesMissingOrMalformedBytes() {
        assertFalse(OpenterfaceBleDeviceNames.inspect(null).targetUuid);
        assertFalse(OpenterfaceBleDeviceNames.inspect(new byte[0]).targetUuid);
        // Length byte promises more data than the array holds: stop instead of reading past it.
        assertFalse(OpenterfaceBleDeviceNames.inspect(hex("0AFF0300")).targetUuid);
    }
}
