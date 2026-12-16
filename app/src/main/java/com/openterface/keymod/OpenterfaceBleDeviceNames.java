package com.openterface.keymod;

import android.os.ParcelUuid;

import androidx.annotation.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Shared BLE advertisement matching for Openterface / KVM / KeyMod / KeyCmd devices.
 *
 * <p>Devices are accepted by advertised name or by the Openterface KM service UUID family: the
 * shared 128-bit service UUID is preferred, with the legacy WCH 16-bit service 0xFFF0 kept as a
 * fallback while older firmware is still in the field. The UUID check is required after a rename:
 * the user may pick any name, so the name pattern no longer applies, but the firmware always
 * advertises its service UUID.
 */
public final class OpenterfaceBleDeviceNames {

    private static final Pattern NAME_PATTERN = Pattern.compile("(?i)(openterface|kvm|keymod|keycmd).*");

    /** Shared 128-bit service UUID: slot 1 of the Openterface KM UUID family. */
    static final UUID SHARED_SERVICE_UUID =
            UUID.fromString("00000001-e3ec-4c1b-96b1-29195b8d5096");
    /** Legacy WCH rawpass service UUID, retained for P2 fallback until old hosts/firmware retire. */
    static final UUID LEGACY_SERVICE_UUID =
            UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb");

    /**
     * Service UUIDs advertised by supported devices, in acceptance order: new shared UUID first,
     * legacy 0xFFF0 fallback second. The shared family's fixed tail
     * {@code e3ec-4c1b-96b1-29195b8d5096} identifies the Openterface KM product class.
     *
     * <p>During the P2 transition firmware broadcasts both services and hosts must accept both;
     * 0xFFF0 alone is not unique to Openterface hardware (it is the WCH SDK default), so the
     * advertisement heuristics in {@link #inspect(byte[])} still apply to legacy matches.
     * The scan, click and auto-reconnect call sites all go through
     * {@link #matchesServiceUuids(List)}, so only this array changes when the legacy service
     * is retired in P3.
     */
    private static final UUID[] SERVICE_UUIDS = {
            SHARED_SERVICE_UUID,
            LEGACY_SERVICE_UUID,
    };

    /** Shared service UUID in BLE over-the-air (little-endian) byte order. */
    private static final byte[] SHARED_SERVICE_UUID_LE = toLittleEndianBytes(SHARED_SERVICE_UUID);

    private OpenterfaceBleDeviceNames() {}

    public static boolean matchesAdvertisedName(String sanitizedName) {
        return sanitizedName != null && NAME_PATTERN.matcher(sanitizedName).matches();
    }

    /** Shared 128-bit service UUID advertised by current firmware; legacy 0xFFF0 is the fallback. */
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

        /** Shared 128-bit service UUID or legacy 0xFFF0 was advertised (complete or incomplete). */
        public final boolean targetUuid;
        /**
         * The target UUID came from an incomplete list (AD type 0x02 for 16-bit or 0x06 for
         * 128-bit), which is what our firmware sends for the legacy service.
         */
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
            } else if (type == 0x06 || type == 0x07) {
                // 128-bit service UUID lists, little-endian on the wire.
                for (int p = i + 2; p + 16 <= end; p += 16) {
                    if (matchesSharedServiceUuidLe(rawAdvertisement, p)) {
                        targetUuid = true;
                        if (type == 0x06) {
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

    /** Expands a UUID into the 16 little-endian bytes BLE uses for 128-bit UUIDs. */
    private static byte[] toLittleEndianBytes(UUID uuid) {
        long msb = uuid.getMostSignificantBits();
        long lsb = uuid.getLeastSignificantBits();
        byte[] bytes = new byte[16];
        for (int i = 0; i < 8; i++) {
            bytes[i] = (byte) (lsb >>> (8 * i));
            bytes[8 + i] = (byte) (msb >>> (8 * i));
        }
        return bytes;
    }

    private static boolean matchesSharedServiceUuidLe(byte[] data, int offset) {
        for (int i = 0; i < SHARED_SERVICE_UUID_LE.length; i++) {
            if ((data[offset + i] & 0xFF) != (SHARED_SERVICE_UUID_LE[i] & 0xFF)) {
                return false;
            }
        }
        return true;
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
