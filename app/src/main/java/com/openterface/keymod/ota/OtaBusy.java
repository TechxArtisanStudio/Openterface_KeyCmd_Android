package com.openterface.keymod.ota;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Global gate that pauses normal HID keyboard/mouse output (and host-lock
 * polling / control commands) while a firmware update is running on the same
 * CH9329/CDC path.
 */
public final class OtaBusy {
    private static final AtomicBoolean ACTIVE = new AtomicBoolean(false);

    private OtaBusy() {
    }

    public static boolean isActive() {
        return ACTIVE.get();
    }

    public static void setActive(boolean active) {
        ACTIVE.set(active);
    }
}
