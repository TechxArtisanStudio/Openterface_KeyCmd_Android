package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Australian (en-AU) table, an ANSI layout.
 *
 * <p>On the KM Basic reference side the AU mappings are the US ANSI key data verbatim - the
 * host layout produces the same characters at every position, including {@code Shift+2 = @},
 * {@code Shift+4 = $} and the backslash at 0x31 - so this table reuses the US table's build
 * under its own {@link LayoutId}. Keeping one builder is what stops AU from silently drifting
 * from the chars the parity ledger checks.
 */
public final class LayoutTableAU {

    private static final LayoutTable INSTANCE = LayoutTableUS.usAnsi(LayoutId.AU);

    private LayoutTableAU() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }
}
