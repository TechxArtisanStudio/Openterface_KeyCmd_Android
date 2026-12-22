package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Canadian English (en-CA) table, an ANSI layout.
 *
 * <p>The KM Basic reference side defines Canadian English as the US ANSI key data, so this
 * table reuses the US build under its own {@link LayoutId}. That keeps the parity ledger exact
 * while the picker still shows Canada as a layout with its own table rather than a US
 * fallback.
 */
public final class LayoutTableCA {

    private static final LayoutTable INSTANCE = LayoutTableUS.usAnsi(LayoutId.CA);

    private LayoutTableCA() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }
}
