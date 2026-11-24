package com.openterface.keymod;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Shared BLE advertisement name matching for Openterface / KVM / KeyMod / KeyCmd devices.
 * Also supports MAC OUI prefix matching to catch renamed devices.
 */
public final class OpenterfaceBleDeviceNames {

    private static final Pattern NAME_PATTERN = Pattern.compile("(?i)(openterface|kvm|keymod|keycmd).*");

    /**
     * Known OUI prefixes for Openterface BLE hardware.
     * Devices with these MAC prefixes are accepted even if the advertised name
     * doesn't match (e.g., after BLE rename via CMD 0x23).
     */
    private static final String[] KNOWN_OUI_PREFIXES = {
            "C8:17:F5",
    };

    private OpenterfaceBleDeviceNames() {}

    public static boolean matchesAdvertisedName(String sanitizedName) {
        return sanitizedName != null && NAME_PATTERN.matcher(sanitizedName).matches();
    }

    /**
     * Check if a MAC address belongs to a known Openterface device (by OUI prefix).
     * This catches devices that have been renamed via CMD 0x23 and no longer match
     * the advertised name pattern.
     */
    public static boolean matchesKnownOui(String mac) {
        if (mac == null || mac.isEmpty()) {
            return false;
        }
        String upper = mac.toUpperCase(Locale.US);
        for (String prefix : KNOWN_OUI_PREFIXES) {
            if (upper.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
