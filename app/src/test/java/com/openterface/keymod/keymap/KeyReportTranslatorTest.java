package com.openterface.keymod.keymap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.tables.LayoutTableUS;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Behaviour of the text-to-plan translation, including the rules that used to be implicit:
 * what counts as one progress unit, where dead-key pauses go, and what happens to a character
 * the layout cannot type.
 */
public class KeyReportTranslatorTest {

    private final LayoutTable us = LayoutTableUS.table();

    @Test
    public void plainTextIsOneStrokeAndOneUnitPerCharacter() {
        KeyPlan plan = KeyReportTranslator.translate("abc", us, TargetOs.MACOS, true);
        assertEquals(3, plan.units());
        assertEquals(3, plan.strokeCount());
        assertEquals(new KeyStroke(0, 0x04), firstStroke(plan));
        assertTrue(plan.skipped().isEmpty());
    }

    @Test
    public void shiftLevelsComeFromTheTable() {
        KeyPlan plan = KeyReportTranslator.translate("A!", us, TargetOs.WINDOWS, true);
        assertEquals(2, plan.units());
        assertEquals(new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04), plan.actions().get(0).stroke);
        assertEquals(new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1E), plan.actions().get(1).stroke);
    }

    @Test
    public void whitespaceBecomesItsDedicatedKey() {
        KeyPlan plan = KeyReportTranslator.translate(" \t\n", us, TargetOs.MACOS, true);
        assertEquals(3, plan.units());
        assertEquals(new KeyStroke(0, KeyReportTranslator.HID_SPACE), plan.actions().get(0).stroke);
        assertEquals(new KeyStroke(0, KeyReportTranslator.HID_TAB), plan.actions().get(1).stroke);
        assertEquals(new KeyStroke(0, KeyReportTranslator.HID_ENTER), plan.actions().get(2).stroke);
    }

    @Test
    public void carriageReturnIsIgnoredSoPastedCrlfTypesOneLineBreak() {
        KeyPlan plan = KeyReportTranslator.translate("a\r\nb", us, TargetOs.MACOS, true);
        assertEquals(3, plan.units());
        assertEquals(3, plan.strokeCount());
    }

    @Test
    public void modifierTagAppliesToTheFollowingKey() {
        KeyPlan plan = KeyReportTranslator.translate("<CTRL>c", us, TargetOs.MACOS, true);
        assertEquals(1, plan.units());
        assertEquals(new KeyStroke(Modifier.LEFT_CTRL.mask, 0x06), firstStroke(plan));
    }

    @Test
    public void closingTagReleasesTheModifier() {
        KeyPlan plan = KeyReportTranslator.translate("<CTRL>c</CTRL>d", us, TargetOs.MACOS, true);
        assertEquals(2, plan.units());
        assertEquals(new KeyStroke(Modifier.LEFT_CTRL.mask, 0x06), plan.actions().get(0).stroke);
        assertEquals(new KeyStroke(0, 0x07), plan.actions().get(1).stroke);
    }

    @Test
    public void namedKeyTagsBecomeOneUnitEach() {
        KeyPlan plan = KeyReportTranslator.translate("a<ENTER>b", us, TargetOs.MACOS, true);
        assertEquals(3, plan.units());
        assertEquals(new KeyStroke(0, KeyReportTranslator.HID_ENTER), plan.actions().get(1).stroke);
    }

    @Test
    public void delayTokenBecomesAPauseWithoutCounting() {
        KeyPlan plan = KeyReportTranslator.translate("<DELAY1S>x", us, TargetOs.MACOS, true);
        assertEquals(1, plan.units());
        assertEquals(KeyPlan.ActionKind.DELAY, plan.actions().get(0).kind);
        assertEquals(1000, plan.actions().get(0).delayMs);
    }

    @Test
    public void deadKeyCompositionIsTwoStrokesButOneUnit() {
        LayoutTable table = LayoutTable.builder(LayoutId.FR)
                .cell(0x04, 'a', 'A')
                .cell(0x2F, '^', '¨')
                .dead(0x2F, LayoutCell.LEVEL_BASE, '^')
                .build();

        KeyPlan plan = KeyReportTranslator.translate("â", table, TargetOs.MACOS, true);

        assertEquals("a composed character must not count twice", 1, plan.units());
        assertEquals(2, plan.strokeCount());
        assertEquals(new KeyStroke(0, 0x2F), plan.actions().get(0).stroke);
        assertEquals(KeyPlan.ActionKind.DELAY, plan.actions().get(1).kind);
        assertEquals(KeyReportTranslator.DEAD_KEY_SETTLE_MS, plan.actions().get(1).delayMs);
        assertEquals(new KeyStroke(0, 0x04), plan.actions().get(2).stroke);
        assertTrue(plan.actions().get(2).endsUnit);
    }

    @Test
    public void unprintableAsciiIsReportedRatherThanGuessed() {
        LayoutTable noQ = LayoutTable.builder(LayoutId.US).cell(0x04, 'a', 'A').build();
        KeyPlan plan = KeyReportTranslator.translate("q", noQ, TargetOs.LINUX, true);
        assertEquals(0, plan.units());
        assertEquals(1, plan.skipped().size());
        assertEquals(KeyPlan.SkipReason.NO_MAPPING, plan.skipped().get(0).reason);
    }

    @Test
    public void nonAsciiIsSkippedWhenUnicodeEntryIsOff() {
        KeyPlan plan = KeyReportTranslator.translate("é", us, TargetOs.MACOS, false);
        assertEquals(0, plan.units());
        assertEquals(1, plan.skipped().size());
        assertEquals(KeyPlan.SkipReason.UNICODE_DISABLED, plan.skipped().get(0).reason);
    }

    @Test
    public void macosUsesOptionPlusFourHexDigits() {
        KeyPlan plan = KeyReportTranslator.translate("é", us, TargetOs.MACOS, true);
        assertEquals(1, plan.units());
        List<KeyStroke> strokes = strokesOf(plan);
        // Option + "00e9"
        assertEquals(5, strokes.size());
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0), strokes.get(0));
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x27), strokes.get(1)); // '0'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x27), strokes.get(2)); // '0'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x08), strokes.get(3)); // 'e'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x26), strokes.get(4)); // '9'
        assertTrue("Option must stay held across the digits", plan.actions().get(4).keepModifiers);
    }

    @Test
    public void linuxUsesCtrlShiftUThenHexThenEnter() {
        KeyPlan plan = KeyReportTranslator.translate("é", us, TargetOs.LINUX, true);
        List<KeyStroke> strokes = strokesOf(plan);
        assertEquals(6, strokes.size());
        assertEquals(new KeyStroke(Modifier.LEFT_CTRL.mask | Modifier.LEFT_SHIFT.mask, 0x18),
                strokes.get(0));
        assertEquals(new KeyStroke(0, 0x08), strokes.get(3)); // 'e'
        assertEquals(new KeyStroke(0, KeyReportTranslator.HID_ENTER), strokes.get(5));
        assertEquals(1, plan.units());
    }

    @Test
    public void windowsUsesNumpadAltCodeWithinTheSupportedRange() {
        KeyPlan plan = KeyReportTranslator.translate("é", us, TargetOs.WINDOWS, true);
        List<KeyStroke> strokes = strokesOf(plan);
        // Alt held + "0233"
        assertEquals(4, strokes.size());
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x62), strokes.get(0)); // '0'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x5A), strokes.get(1)); // '2'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x5B), strokes.get(2)); // '3'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x5B), strokes.get(3)); // '3'
        assertEquals(1, plan.units());
    }

    @Test
    public void windowsUsesCp1252ByteForCharactersOutsideLatin1() {
        // CP1252 places these glyphs in 0x80..0x9F, so Alt+0156 types œ, not Alt+0339.
        KeyPlan plan = KeyReportTranslator.translate("œ", us, TargetOs.WINDOWS, true);
        assertEquals(1, plan.units());
        List<KeyStroke> strokes = strokesOf(plan);
        assertEquals(4, strokes.size());
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x62), strokes.get(0)); // '0'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x59), strokes.get(1)); // '1'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x5D), strokes.get(2)); // '5'
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x5E), strokes.get(3)); // '6'

        KeyPlan euro = KeyReportTranslator.translate("€", us, TargetOs.WINDOWS, true);
        List<KeyStroke> euroStrokes = strokesOf(euro);
        // Alt+0128
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x62), euroStrokes.get(0));
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x59), euroStrokes.get(1));
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x5A), euroStrokes.get(2));
        assertEquals(new KeyStroke(Modifier.LEFT_ALT.mask, 0x60), euroStrokes.get(3));
    }

    @Test
    public void windowsReportsUnsupportedOutsideLatin1AndCp1252() {
        KeyPlan plan = KeyReportTranslator.translate("λ", us, TargetOs.WINDOWS, true);
        assertEquals(0, plan.units());
        assertEquals(1, plan.skipped().size());
        assertEquals(KeyPlan.SkipReason.UNSUPPORTED_OS_SEQUENCE, plan.skipped().get(0).reason);
    }

    @Test
    public void unitCountNeverExceedsTheAcceptedCharacterCount() {
        KeyPlan plan = KeyReportTranslator.translate("aé b", us, TargetOs.MACOS, true);
        assertEquals(4, plan.units());
        int marked = 0;
        for (KeyPlan.Action action : plan.actions()) {
            if (action.endsUnit) {
                marked++;
            }
        }
        assertEquals(plan.units(), marked);
    }

    private static KeyStroke firstStroke(KeyPlan plan) {
        return strokesOf(plan).get(0);
    }

    private static List<KeyStroke> strokesOf(KeyPlan plan) {
        List<KeyStroke> strokes = new ArrayList<>();
        for (KeyPlan.Action action : plan.actions()) {
            if (action.kind == KeyPlan.ActionKind.STROKE) {
                assertNotNull(action.stroke);
                strokes.add(action.stroke);
            }
        }
        return strokes;
    }
}
