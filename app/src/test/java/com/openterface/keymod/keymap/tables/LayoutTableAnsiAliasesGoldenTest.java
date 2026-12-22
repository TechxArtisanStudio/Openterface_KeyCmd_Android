package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertEveryAlternateIsSendable;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertEveryLetterHasACapOnAPhoneFrame;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keymap.KeyCapModel;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Golden checks for the two ANSI alias tables. Australia and Canada share the US key data on
 * the KM Basic reference side, so their tables must stay character-for-character identical to
 * US while reporting their own layout id.
 */
public class LayoutTableAnsiAliasesGoldenTest {

    /** The 27 character positions a phone frame draws: 26 letters plus the 0x38 key. */
    private static final int[] PHONE_FRAME = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13,
            0x04, 0x16, 0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F,
            0x1D, 0x1B, 0x06, 0x19, 0x05, 0x11, 0x10, 0x38
    };

    private final LayoutTable us = LayoutTableUS.table();

    @Test
    public void aliasesKeepTheirOwnIdAndTheUsCharacters() {
        LayoutTable[] aliases = {LayoutTableAU.table(), LayoutTableCA.table()};
        LayoutId[] expectedIds = {LayoutId.AU, LayoutId.CA};
        for (int i = 0; i < aliases.length; i++) {
            LayoutTable alias = aliases[i];
            assertEquals(expectedIds[i], alias.id());
            assertEquals("the alias covers the same keys as US",
                    us.cellCount(), alias.cellCount());
            assertEquals("the alias prints the same characters as US",
                    us.characters(), alias.characters());
            for (char c : us.characters()) {
                assertNotNull(alias.id().prefId() + " must resolve '" + c + "'", alias.resolve(c));
            }
            assertTrue(alias.id().prefId() + ": duplicate declarations",
                    alias.duplicateCharacters().isEmpty());
            assertEveryAlternateIsSendable(alias);
            assertEveryLetterHasACapOnAPhoneFrame(alias);
        }
    }

    @Test
    public void everyFrameKeyOffersACandidate() {
        for (LayoutTable alias : new LayoutTable[]{LayoutTableUS.table(),
                LayoutTableAU.table(), LayoutTableCA.table()}) {
            for (int hid : PHONE_FRAME) {
                KeyCapModel m = KeyCapModel.forHid(alias, hid);
                assertNotNull(alias.id().prefId() + " 0x" + Integer.toHexString(hid), m);
                int visible = 0;
                for (String token : m.candidates) {
                    if (!token.equalsIgnoreCase(m.label)) {
                        visible++;
                    }
                }
                assertTrue(alias.id().prefId() + " 0x" + Integer.toHexString(hid)
                        + " shows nothing", visible >= 1);
            }
        }
    }
}
