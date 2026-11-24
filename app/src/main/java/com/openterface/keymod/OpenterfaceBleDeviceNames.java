package com.openterface.keymod;

import android.os.ParcelUuid;

import androidx.annotation.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Shared BLE advertisement matching for Openterface / KVM / KeyMod / KeyCmd devices.
 *
 * <p>Devices are accepted by advertised name or by the 16-bit service UUID 0xFFF0. The UUID
 * check is required after a rename: the user may pick any name, so the name pattern no longer
 * applies, but the firmware always advertises this service.
 *
 * <p><b>The UUID list is a temporary development stand-in and still needs product confirmation;
 * see {@link #SERVICE_UUIDS}.</b>
 */
public final class OpenterfaceBleDeviceNames {

    private static final Pattern NAME_PATTERN = Pattern.compile("(?i)(openterface|kvm|keymod|keycmd).*");

    /**
     * Service UUIDs advertised by supported devices, in acceptance order. Future Openterface
     * models can be added here without touching the scan or auto-reconnect code.
     *
     * <p><b>TEMPORARY: pending the final product UUID decision.</b> 0xFFF0 is the WCH SDK
     * SimpleProfile default ({@code SIMPLEPROFILE_SERV_UUID} in the firmware's
     * {@code gattprofile.h}) and is also the UUID registered by the firmware's {@code ble_usb}
     * service ({@code ble_usb_service.c}). It is therefore <b>not</b> unique to Openterface
     * hardware: any product built on the same WCH example profile advertises it. It is used here
     * only so that a renamed device stays discoverable, because renaming rebuilds the
     * advertisement but keeps these first 7 bytes (flags + UUID) intact
     * ({@code Peripheral_UpdateAdvertData} in {@code peripheral.c}).
     *
     * <p>When the product UUID is finalized, update this array only; the scan, click and
     * auto-reconnect call sites go through {@link #matchesServiceUuids(List)} and do not need
     * to change. If the final rule stops using an advertised service UUID (e.g. a custom
     * 128-bit UUID, Company ID or service data), replace the matching logic here as well.
     */
    private static final UUID[] SERVICE_UUIDS = {
            UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb"),
    };

    private OpenterfaceBleDeviceNames() {}

    public static boolean matchesAdvertisedName(String sanitizedName) {
        return sanitizedName != null && NAME_PATTERN.matcher(sanitizedName).matches();
    }

    /** Primary 0xFFF0 service UUID; characteristics 0xFFF1 (notify) and 0xFFF2 (write) live under it. */
    public static UUID primaryServiceUuid() {
        return SERVICE_UUIDS[0];
    }

    /**
     * True when the advertisement carries one of {@link #SERVICE_UUIDS}.
     *
     * <p>{@code ScanRecord#getServiceUuids()} returns null when no service UUID was parsed,
     * so a null list is simply a miss.
     */
    public static boolean matchesServiceUuids(@Nullable List<ParcelUuid> advertisedUuids) {
        if (advertisedUuids == null || advertisedUuids.isEmpty()) {
            return false;
        }
        for (ParcelUuid parcelUuid : advertisedUuids) {
            if (parcelUuid != null && matchesServiceUuid(parcelUuid.getUuid())) {
                return true;
            }
        }
        return false;
    }

    /** Package-visible UUID comparison so tests do not need {@link ParcelUuid}. */
    static boolean matchesServiceUuid(@Nullable UUID uuid) {
        if (uuid == null) {
            return false;
        }
        for (UUID candidate : SERVICE_UUIDS) {
            if (candidate.equals(uuid)) {
                return true;
            }
        }
        return false;
    }
}
