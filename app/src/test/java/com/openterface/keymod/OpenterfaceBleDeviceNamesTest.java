package com.openterface.keymod;

import static org.junit.Assert.assertFalse;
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
}
