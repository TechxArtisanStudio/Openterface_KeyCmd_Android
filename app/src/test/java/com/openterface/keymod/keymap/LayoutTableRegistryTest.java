package com.openterface.keymod.keymap;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertEveryAlternateIsSendable;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertEveryLetterHasACapOnAPhoneFrame;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertNoDuplicates;
import static org.junit.Assert.assertEquals;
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
        assertEquals(LayoutId.values().length, LayoutTableRegistry.registered().size());
        for (LayoutId id : LayoutId.values()) {
            assertTrue(id.prefId() + " has no table of its own", LayoutTableRegistry.isImplemented(id));
            assertEquals(id, LayoutTableRegistry.table(id).id());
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
