package com.openterface.keymod;

import androidx.annotation.NonNull;

import java.util.Objects;

/**
 * A BLE device the user has successfully connected to at least once (paired in-app).
 */
public final class PairedBleDevice {
    public final String mac;
    public final String name;
    public final long lastConnectedAtMs;

    public PairedBleDevice(@NonNull String mac, @NonNull String name, long lastConnectedAtMs) {
        this.mac = mac;
        this.name = name;
        this.lastConnectedAtMs = lastConnectedAtMs;
    }

    /**
     * Two paired devices are equal when they share the same MAC address.
     * The name and timestamp can change over the lifetime of a device record,
     * so they are not part of the identity.
     */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PairedBleDevice)) return false;
        PairedBleDevice that = (PairedBleDevice) o;
        return mac.equalsIgnoreCase(that.mac);
    }

    @Override
    public int hashCode() {
        // Use the upper-case MAC so the hash is consistent with equals().
        return Objects.hash(mac.toUpperCase(java.util.Locale.US));
    }
}
