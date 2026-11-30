package com.openterface.keymod.keymap.tables;

import com.openterface.keymod.keymap.KeyCapModel;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

/**
 * Dump all key candidates for DE layout to generate test checklist.
 */
public class DumpDEKeyCaps {

    private final LayoutTable de = LayoutTableDE.table();

    // Same as LayoutTableDEGoldenTest.FRAME_HIDS
    private static final int[] FRAME_HIDS = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13,
            0x04, 0x16, 0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F,
            0x1D, 0x1B, 0x06, 0x19, 0x05, 0x11, 0x10,
            0x38
    };

    @Test
    public void dumpAllKeyCaps() {
        System.out.println("=== DE QWERTZ Key Candidates ===");
        System.out.println("Phone frame keys (long-press candidates):");
        for (int hid : FRAME_HIDS) {
            KeyCapModel cap = KeyCapModel.forHid(de, hid);
            if (cap != null) {
                String label = cap.label != null ? cap.label : "?";
                String shift = cap.shiftLabel != null ? cap.shiftLabel : "";
                String altGr = cap.altGrHint != null ? cap.altGrHint : "";
                System.out.printf("HID 0x%02X (%s/%s/%s): candidates=%s%n",
                        hid, label, shift, altGr, cap.candidates);
            }
        }
        System.out.println("\n=== Symbol row keys ===");
        int[] symbolHids = {0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38};
        for (int hid : symbolHids) {
            KeyCapModel cap = KeyCapModel.forHid(de, hid);
            if (cap != null) {
                String label = cap.label != null ? cap.label : "?";
                String shift = cap.shiftLabel != null ? cap.shiftLabel : "";
                String altGr = cap.altGrHint != null ? cap.altGrHint : "";
                System.out.printf("HID 0x%02X (%s/%s/%s): candidates=%s%n",
                        hid, label, shift, altGr, cap.candidates);
            }
        }
    }
}
