package com.openterface.keymod.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Guards the invariants of the key data model: every layout table must produce bindings whose
 * visual labels and layered actions agree with each other.
 */
public class BasicKeyboardLayoutInvariantsTest {

    private static KeyBinding[] allRows(BasicKeyboardLayout layout) {
        KeyBinding[] number = layout.getNumberRowMappings();
        KeyBinding[] row1 = layout.getQwertyRow1Mappings();
        KeyBinding[] row2 = layout.getQwertyRow2Mappings();
        KeyBinding[] row3 = layout.getQwertyRow3Mappings();
        KeyBinding[] bottom = layout.getBottomRowMappings();
        KeyBinding[] all = new KeyBinding[number.length + row1.length + row2.length
                + row3.length + bottom.length];
        int i = 0;
        for (KeyBinding[] row : new KeyBinding[][] {number, row1, row2, row3, bottom}) {
            for (KeyBinding binding : row) {
                all[i++] = binding;
            }
        }
        return all;
    }

    private static KeyBinding find(BasicKeyboardLayout layout, String primaryLabel) {
        for (KeyBinding binding : allRows(layout)) {
            if (primaryLabel.equals(binding.cap.primaryLabel)) {
                return binding;
            }
        }
        return null;
    }

    @Test
    public void everyRowIsFullyPopulated() {
        for (BasicKeyboardLayout layout : BasicKeyboardLayout.values()) {
            for (KeyBinding binding : allRows(layout)) {
                assertNotNull(layout.name(), binding);
                assertNotNull(layout.name(), binding.cap);
                assertNotNull(layout.name(), binding.cap.primaryLabel);
            }
        }
    }

    @Test
    public void labelsAlwaysHaveMatchingLayerActions() {
        for (BasicKeyboardLayout layout : BasicKeyboardLayout.values()) {
            for (KeyBinding binding : allRows(layout)) {
                String where = layout.name() + "/" + binding.cap.primaryLabel;
                if (binding.cap.shiftLabel != null) {
                    assertTrue(where + " has shiftLabel but no SHIFT action",
                            binding.actions.containsKey(Layer.SHIFT));
                }
                if (binding.cap.altGrLabel != null) {
                    assertTrue(where + " has altGrLabel but no ALTGR action",
                            binding.actions.containsKey(Layer.ALTGR));
                }
            }
        }
    }

    @Test
    public void spaceProducesSpaceCharacterNotItsLabel() {
        for (BasicKeyboardLayout layout : BasicKeyboardLayout.values()) {
            KeyBinding space = find(layout, "Space");
            assertNotNull(layout.name() + " has no Space key", space);
            assertEquals(layout.name(), " ", space.actions.get(Layer.BASE).output);
        }
    }

    @Test
    public void germanHashKeyProducesApostropheWithShift() {
        KeyBinding hash = find(BasicKeyboardLayout.DE_QWERTZ, "#");
        assertNotNull(hash);
        assertEquals("'", hash.cap.shiftLabel);
        KeyAction shift = hash.actions.get(Layer.SHIFT);
        assertNotNull(shift);
        assertEquals("'", shift.output);
        assertTrue(shift.modifiers.contains(Modifier.LEFT_SHIFT));
    }

    @Test
    public void italianLetterUsesCaseForShiftAndEuroForAltGr() {
        KeyBinding e = find(BasicKeyboardLayout.IT_QWERTY, "E");
        assertNotNull(e);
        assertEquals("e", e.actions.get(Layer.BASE).output);
        KeyAction shift = e.actions.get(Layer.SHIFT);
        assertNotNull(shift);
        assertEquals("E", shift.output);
        KeyAction altGr = e.actions.get(Layer.ALTGR);
        assertNotNull(altGr);
        assertEquals("€", altGr.output);
        assertTrue(altGr.modifiers.contains(Modifier.RIGHT_ALT));
    }

    @Test
    public void letterKeysAlwaysDeriveCaseFromAsciiLetters() {
        for (BasicKeyboardLayout layout : BasicKeyboardLayout.values()) {
            for (KeyBinding binding : allRows(layout)) {
                KeyAction base = binding.actions.get(Layer.BASE);
                String label = binding.cap.primaryLabel;
                if (label.length() == 1 && Character.isLetter(label.charAt(0))
                        && label.charAt(0) < 0x80 && base.output != null) {
                    assertEquals(layout.name() + "/" + label,
                            label.toLowerCase(java.util.Locale.ROOT), base.output);
                }
            }
        }
    }
}
