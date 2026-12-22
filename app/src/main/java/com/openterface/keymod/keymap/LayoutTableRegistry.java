package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.keymap.tables.LayoutTableAU;
import com.openterface.keymod.keymap.tables.LayoutTableBE;
import com.openterface.keymod.keymap.tables.LayoutTableCA;
import com.openterface.keymod.keymap.tables.LayoutTableCH;
import com.openterface.keymod.keymap.tables.LayoutTableDE;
import com.openterface.keymod.keymap.tables.LayoutTableDK;
import com.openterface.keymod.keymap.tables.LayoutTableES;
import com.openterface.keymod.keymap.tables.LayoutTableESLatAm;
import com.openterface.keymod.keymap.tables.LayoutTableFR;
import com.openterface.keymod.keymap.tables.LayoutTableIT;
import com.openterface.keymod.keymap.tables.LayoutTableJP;
import com.openterface.keymod.keymap.tables.LayoutTableNORDIC;
import com.openterface.keymod.keymap.tables.LayoutTablePT;
import com.openterface.keymod.keymap.tables.LayoutTableUK;
import com.openterface.keymod.keymap.tables.LayoutTableUS;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Lookup from {@link LayoutId} to the immutable {@link LayoutTable} that describes it.
 *
 * <p>Registration order matters only for {@link #registered()}: the first entry (US) is also
 * the fallback used by every not-yet-implemented layout, so a table can be added one language
 * at a time without any caller changing.
 *
 * <p>No {@code Context}, no I/O: the whole registry is built in the static initialiser.
 */
public final class LayoutTableRegistry {

    private static final Map<LayoutId, LayoutTable> TABLES = new EnumMap<>(LayoutId.class);

    static {
        register(LayoutTableUS.table());
        register(LayoutTableUK.table());
        register(LayoutTableDE.table());
        register(LayoutTableFR.table());
        register(LayoutTableIT.table());
        register(LayoutTableES.table());
        register(LayoutTableESLatAm.table());
        register(LayoutTableBE.table());
        register(LayoutTableDK.table());
        register(LayoutTableJP.table());
        register(LayoutTablePT.table());
        register(LayoutTableAU.table());
        register(LayoutTableCH.table());
        register(LayoutTableNORDIC.table());
        register(LayoutTableCA.table());
    }

    private LayoutTableRegistry() {
    }

    private static void register(@NonNull LayoutTable table) {
        TABLES.put(table.id(), table);
    }

    /**
     * Table for {@code id}. Layouts whose data has not landed yet fall back to US so input
     * never breaks; {@link #isImplemented(LayoutId)} tells the two cases apart.
     */
    @NonNull
    public static LayoutTable table(@Nullable LayoutId id) {
        LayoutTable table = id == null ? null : TABLES.get(id);
        if (table != null) {
            return table;
        }
        LayoutTable fallback = TABLES.get(LayoutId.US);
        if (fallback == null) {
            throw new IllegalStateException("LayoutTableRegistry has no US fallback");
        }
        return fallback;
    }

    /** True when {@code id} has its own table rather than the US fallback. */
    public static boolean isImplemented(@Nullable LayoutId id) {
        return id != null && TABLES.containsKey(id);
    }

    /** Tables that currently exist, in registration order. */
    @NonNull
    public static Map<LayoutId, LayoutTable> registered() {
        return Collections.unmodifiableMap(new EnumMap<>(TABLES));
    }
}
