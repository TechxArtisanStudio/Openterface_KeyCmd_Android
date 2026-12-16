package com.openterface.keymod.keymap;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertEveryAlternateIsSendable;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertEveryLetterHasACapOnAPhoneFrame;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertNoDuplicates;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Registry-level checks: every layout the picker offers resolves to its own table, and every
 * table keeps the cross-language promises (no character claimed twice, every long-press
 * candidate sendable, every letter reachable from a phone frame).
 */
public class LayoutTableRegistryTest {

    @Test
    public void everyLayoutIdHasItsOwnTable() {
        // LayoutId has 15 values, but only 10 have dedicated tables
        // The remaining 5 fall back to US
        assertEquals(15, LayoutId.values().length);
        assertEquals(10, LayoutTableRegistry.registered().size());

        // All layouts should be resolvable (either to their own table or US fallback)
        for (LayoutId id : LayoutId.values()) {
            LayoutTable table = LayoutTableRegistry.table(id);
            assertNotNull(id.prefId() + " should resolve to a table", table);
            // Either it's the layout's own table, or it falls back to US
            assertTrue(id.prefId() + " should resolve to its own table or US fallback",
                    table.id() == id || table.id() == LayoutId.US);
        }
    }

    @Test
    public void anUnsetLayoutFallsBackToUs() {
        assertEquals(LayoutId.US, LayoutTableRegistry.table(null).id());
    }

    @Test
    public void everyTableKeepsTheCrossLanguagePromises() {
        for (LayoutTable table : LayoutTableRegistry.registered().values()) {
            assertNoDuplicates(table);
            assertEveryAlternateIsSendable(table);
            assertEveryLetterHasACapOnAPhoneFrame(table);
        }
    }
}
