package com.openterface.keymod.keymap;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Temporary generator: dumps per-layout acceptance probes for the Step 6 matrix document.
 * Runs only when {@code KMPRO_PROBE_OUT} points at an output file, so a normal test run
 * does nothing.
 */
public class LayoutProbeExportTest {

    private static final char[] UNTYPEABLE_PROBES = {'œ', 'Œ', '中', '€', 'ß', 'ẞ', '·', 'ł'};

    @Test
    public void exportProbeTables() throws Exception {
        String out = System.getenv("KMPRO_PROBE_OUT");
        if (out == null || out.isEmpty()) {
            return;
        }
        File file = new File(out);
        File parent = file.getParentFile();
        if (parent != null) {
            parent.mkdirs();
        }
        try (Writer w = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            for (LayoutId id : LayoutId.ordered()) {
                writeLayout(w, LayoutTableRegistry.table(id));
            }
        }
    }

    private static void writeLayout(Writer w, LayoutTable table) throws Exception {
        LayoutId id = table.id();
        w.write("### " + id.name() + " — " + id.displayName() + " (`" + id.prefId() + "`)\n\n");
        w.write("- 直发字符数：" + table.characters().size()
                + "；键位数：" + table.cellCount()
                + "；ISO 多一键：" + (id.isIso() ? "是 (0x64)" : "否") + "\n");

        List<String> deads = new ArrayList<>();
        for (LayoutCell cell : table.cells()) {
            for (int level = LayoutCell.LEVEL_BASE; level <= LayoutCell.LEVEL_ALTGR_SHIFT; level++) {
                LayoutTable.DeadKey dead = table.deadKeyAt(cell.hid, level);
                if (dead == null) {
                    continue;
                }
                List<Character> comps = table.compositionsForDeadKeyAt(cell.hid, level);
                StringBuilder sample = new StringBuilder();
                for (int i = 0; i < comps.size() && i < 5; i++) {
                    sample.append(comps.get(i));
                }
                deads.add("0x" + hex(cell.hid) + " " + levelName(level) + " `" + dead.accent
                        + "`（可组合 " + comps.size() + " 个，前 5：" + sample + "）");
            }
        }
        w.write("- 死键：" + (deads.isEmpty() ? "无" : String.join("；", deads)) + "\n");

        // Dead key + e / a, the two combinations every reviewer should try.
        List<String> combos = new ArrayList<>();
        for (char base : new char[]{'e', 'a', 'u'}) {
            for (char accent : table.deadKeyAccents()) {
                char composed = compose(accent, base);
                if (composed != 0) {
                    combos.add("`" + accent + "`+" + base + "→" + composed);
                }
            }
        }
        w.write("- 死键组合抽查：" + (combos.isEmpty() ? "无（该布局无死键）" : join(combos, 6)) + "\n");

        // AltGr samples.
        List<String> altgr = new ArrayList<>();
        for (LayoutCell cell : table.cells()) {
            if (!cell.hasAltGrLayer()) {
                continue;
            }
            StringBuilder one = new StringBuilder("0x" + hex(cell.hid) + " `" + cell.base + "`→");
            one.append(cell.altGr != 0 ? "`" + cell.altGr + "`" : "—");
            if (cell.altGrShift != 0) {
                one.append(" / ShiftAltGr→`").append(cell.altGrShift).append("`");
            }
            altgr.add(one.toString());
        }
        w.write("- AltGr 抽查：" + (altgr.isEmpty() ? "无 AltGr 层" : join(altgr, 4)) + "\n");

        // Letter swap positions: the fastest way to catch a wrong table.
        List<String> letters = new ArrayList<>();
        for (int hid : new int[]{0x14, 0x1A, 0x15, 0x1C, 0x1D, 0x10, 0x27}) {
            LayoutCell cell = table.cell(hid);
            if (cell == null) {
                continue;
            }
            letters.add("0x" + hex(hid) + "=" + pair(cell.base, cell.shift));
        }
        w.write("- 关键字母位：" + String.join(" ", letters) + "\n");

        List<String> digits = new ArrayList<>();
        for (int hid = 0x1E; hid <= 0x27; hid++) {
            LayoutCell cell = table.cell(hid);
            if (cell == null) {
                continue;
            }
            digits.add(pair(cell.base, cell.shift));
        }
        w.write("- 数字行（base/Shift）：" + String.join(" ", digits) + "\n");

        List<String> untypeable = new ArrayList<>();
        List<String> typeable = new ArrayList<>();
        for (char c : UNTYPEABLE_PROBES) {
            if (table.resolve(c) == null) {
                untypeable.add(String.valueOf(c));
            } else {
                typeable.add(String.valueOf(c));
            }
        }
        w.write("- E 项候选（本表**不可**直发/组合）：" + (untypeable.isEmpty() ? "—" : String.join(" ", untypeable)) + "\n");
        w.write("- 供参考（本表**可以**打出，不要用作跳过样本）：" + (typeable.isEmpty() ? "—" : String.join(" ", typeable)) + "\n\n");
    }

    private static char compose(char accent, char base) {
        for (LayoutId id : LayoutId.values()) {
            LayoutTable table = LayoutTableRegistry.table(id);
            if (!table.deadKeyAccents().contains(accent)) {
                continue;
            }
            char composed = composeFrom(table, accent, base);
            if (composed != 0) {
                return composed;
            }
        }
        return 0;
    }

    private static char composeFrom(LayoutTable table, char accent, char base) {
        for (LayoutCell cell : table.cells()) {
            for (int level = LayoutCell.LEVEL_BASE; level <= LayoutCell.LEVEL_ALTGR_SHIFT; level++) {
                LayoutTable.DeadKey dead = table.deadKeyAt(cell.hid, level);
                if (dead == null || dead.accent != accent) {
                    continue;
                }
                for (Character candidate : table.compositionsForDeadKeyAt(cell.hid, level)) {
                    String nfd = java.text.Normalizer.normalize(String.valueOf(candidate),
                            java.text.Normalizer.Form.NFD);
                    if (nfd.length() == 2 && nfd.charAt(0) == base) {
                        return candidate;
                    }
                }
            }
        }
        return 0;
    }

    private static String pair(char base, char shift) {
        return (base == 0 ? "—" : String.valueOf(base)) + "/" + (shift == 0 ? "—" : String.valueOf(shift));
    }

    private static String levelName(int level) {
        switch (level) {
            case LayoutCell.LEVEL_SHIFT:
                return "Shift";
            case LayoutCell.LEVEL_ALTGR:
                return "AltGr";
            case LayoutCell.LEVEL_ALTGR_SHIFT:
                return "ShiftAltGr";
            case LayoutCell.LEVEL_BASE:
            default:
                return "Base";
        }
    }

    private static String join(List<String> items, int max) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size() && i < max; i++) {
            if (i > 0) {
                sb.append("；");
            }
            sb.append(items.get(i));
        }
        if (items.size() > max) {
            sb.append("；…共 ").append(items.size()).append(" 个");
        }
        return sb.toString();
    }

    private static String hex(int value) {
        return String.format("%02X", value);
    }
}