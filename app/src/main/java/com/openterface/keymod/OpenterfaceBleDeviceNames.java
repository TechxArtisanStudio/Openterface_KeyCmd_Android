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

    /**
     * Facts parsed straight out of the raw advertisement bytes.
     *
     * <p>0xFFF0 alone does not identify an Openterface device. It is the WCH SimpleProfile
     * default, so any product built on that firmware advertises it too — a KVM box named
     * {@code MC1FFB14} was observed doing exactly that, and the old UUID-only rule put it in the
     * list next to the real peripheral. Two extra facts separate our firmware from such
     * look-alikes:
     *
     * <ul>
     *   <li>{@link #manufacturerData}: the KeyCmd firmware emits <b>none</b>; the look-alike
     *       advertised company id {@code 0x0003} with a 7-byte payload.
     *   <li>{@link #uuidListIncomplete}: the firmware puts 0xFFF0 in an <em>incomplete</em>
     *       16-bit list (AD type 0x02); the look-alike used a complete list (AD type 0x03).
     * </ul>
     *
     * <p>Neither signal is guaranteed by the protocol, so callers should treat this as a
     * confidence hint, not proof: RSSI still decides for devices that only match weakly.
     */
    public static final class AdvertFacts {

        public static final AdvertFacts EMPTY = new AdvertFacts(false, false, false, null);

        /** 0xFFF0 was advertised (complete or incomplete 16-bit list). */
        public final boolean targetUuid;
        /** 0xFFF0 came from an incomplete list (AD type 0x02), which is what our firmware sends. */
        public final boolean uuidListIncomplete;
        /** Advertisement carries manufacturer specific data (AD type 0xFF). */
        public final boolean manufacturerData;
        /** Manufacturer data as upper-case hex, or {@code null}; logging only. */
        public final String manufacturerHex;

        AdvertFacts(
                boolean targetUuid,
                boolean uuidListIncomplete,
                boolean manufacturerData,
                String manufacturerHex) {
            this.targetUuid = targetUuid;
            this.uuidListIncomplete = uuidListIncomplete;
            this.manufacturerData = manufacturerData;
            this.manufacturerHex = manufacturerHex;
        }
    }

    /**
     * Walks the AD structures of a raw advertisement (advertisement + scan response merged by the
     * platform) and collects the facts described in {@link AdvertFacts}.
     */
    public static AdvertFacts inspect(@Nullable byte[] rawAdvertisement) {
        if (rawAdvertisement == null || rawAdvertisement.length == 0) {
            return AdvertFacts.EMPTY;
        }
        boolean targetUuid = false;
        boolean incomplete = false;
        boolean manufacturer = false;
        String manufacturerHex = null;
        int i = 0;
        while (i < rawAdvertisement.length) {
            int length = rawAdvertisement[i] & 0xFF;
            if (length == 0 || i + 1 + length > rawAdvertisement.length) {
                break;
            }
            int type = rawAdvertisement[i + 1] & 0xFF;
            int end = i + 1 + length;
            if (type == 0x02 || type == 0x03) {
                for (int p = i + 2; p + 1 < end; p += 2) {
                    int uuid16 = (rawAdvertisement[p] & 0xFF) | ((rawAdvertisement[p + 1] & 0xFF) << 8);
                    if (uuid16 == 0xFFF0) {
                        targetUuid = true;
                        if (type == 0x02) {
                            incomplete = true;
                        }
                    }
                }
            } else if (type == 0xFF) {
                manufacturer = true;
                if (manufacturerHex == null) {
                    manufacturerHex = toHex(rawAdvertisement, i + 2, end);
                }
            }
            i = end;
        }
        return new AdvertFacts(targetUuid, incomplete, manufacturer, manufacturerHex);
    }

    private static String toHex(byte[] data, int from, int to) {
        StringBuilder sb = new StringBuilder((to - from) * 2);
        for (int i = from; i < to; i++) {
            int value = data[i] & 0xFF;
            if (value < 0x10) {
                sb.append('0');
            }
            sb.append(Integer.toHexString(value).toUpperCase(java.util.Locale.US));
        }
        return sb.toString();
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
