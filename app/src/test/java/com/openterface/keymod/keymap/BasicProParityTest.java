package com.openterface.keymod.keymap;

import com.openterface.keymod.keyboard.BasicKeyboardLayout;
import com.openterface.keymod.keyboard.KeyAction;
import com.openterface.keymod.keyboard.KeyBinding;
import com.openterface.keymod.keyboard.Layer;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Cross-checks the Pro side ({@link LayoutTable}) against the Basic side
 * ({@link BasicKeyboardLayout}), which is the real-device-verified source of truth.
 *
 * <p>Step 1a (done): the gap list is written to {@code build/reports/keyboard-parity.md} and
 * its size is locked by the {@code EXPECTED_*} constants below. The count may only shrink: a new
 * gap, or a gap silently re-classified into a cheaper kind, fails the build.
 * Step 1b fixes the Pro data batch by batch and lowers the constants accordingly.
 *
 * <p>Only base / shift / AltGr are compared: Basic has no fourth layer and cannot express
 * "this character is a dead key", so those differences are reported as
 * {@code DEAD_KEY_SEMANTIC} instead of being asserted. A difference that Basic is the wrong
 * side of is listed in {@link #BASIC_BUGS} rather than asserted as a gap.
 */
public class BasicProParityTest {

    private static final Map<LayoutId, BasicKeyboardLayout> BASIC = new EnumMap<>(LayoutId.class);

    static {
        BASIC.put(LayoutId.US, BasicKeyboardLayout.US_QWERTY);
        BASIC.put(LayoutId.UK, BasicKeyboardLayout.UK_QWERTY);
        BASIC.put(LayoutId.IT, BasicKeyboardLayout.IT_QWERTY);
        BASIC.put(LayoutId.ES_LATAM, BasicKeyboardLayout.ES_LATAM_QWERTY);
        BASIC.put(LayoutId.ES_SPAIN, BasicKeyboardLayout.ES_SPAIN_QWERTY);
        BASIC.put(LayoutId.DE, BasicKeyboardLayout.DE_QWERTZ);
        BASIC.put(LayoutId.FR, BasicKeyboardLayout.FR_AZERTY);
        BASIC.put(LayoutId.BE, BasicKeyboardLayout.BE_AZERTY);
        BASIC.put(LayoutId.JP, BasicKeyboardLayout.JP_JIS);
        BASIC.put(LayoutId.DK, BasicKeyboardLayout.DK_QWERTY);
        BASIC.put(LayoutId.PT, BasicKeyboardLayout.PT_QWERTY);
        BASIC.put(LayoutId.AU, BasicKeyboardLayout.AU_QWERTY);
        BASIC.put(LayoutId.CH, BasicKeyboardLayout.CH_QWERTZ);
        BASIC.put(LayoutId.NORDIC, BasicKeyboardLayout.NORDIC_QWERTY);
        BASIC.put(LayoutId.CA, BasicKeyboardLayout.CA_QWERTY);
    }

    private static final Layer[] LAYERS = {Layer.BASE, Layer.SHIFT, Layer.ALTGR};
    private static final String[] LEVEL_NAMES = {"base", "shift", "altGr"};

    /**
     * Step 1a snapshot. These may only shrink; see {@code docs/KEYBOARD_PARITY.md}.
     * A gap moving from one kind to another is also a failure, so a real difference cannot
     * be hidden by re-labelling it as an expected one.
     *
     * <p>The count covers all fifteen picker layouts. Compared with the first ten, the five
     * added later contribute five {@code SPACE_KEY} rows, fifteen {@code DEAD_KEY_SEMANTIC}
     * rows (five accents each on PT, CH and NORDIC) and four {@code ALTGR_ALIAS} rows (two
     * alias positions each on PT and CH).
     */
    private static final int EXPECTED_TOTAL = 67;
    private static final int EXPECTED_PRO_MISSING = 0;
    private static final int EXPECTED_BASIC_MISSING = 0;
    private static final int EXPECTED_MISMATCH = 0;
    private static final int EXPECTED_DEAD_KEY_SEMANTIC = 36;
    private static final int EXPECTED_SPACE_KEY = 15;
    private static final int EXPECTED_ALTGR_ALIAS = 9;
    private static final int EXPECTED_BASIC_BUG = 7;

    /**
     * Differences where KM Basic is the wrong side: the reference layout says otherwise at that
     * physical position. Basic is frozen for this round (design doc §7), so the Pro value is never
     * bent back to match a Basic bug. The entries stay listed here instead of being counted as a
     * gap Pro should close.
     *
     * <p>Each entry is checked from both ends: it must still describe a difference with exactly
     * these two characters (a silent data change turns it back into a normal gap), and every
     * entry must be hit during the run (fixing Basic forces the entry out of this list).
     */
    private static final BasicBug[] BASIC_BUGS = {
            // LATAM puts ¿ on the base level of 0x2E and ¡ on Shift; Basic has them swapped.
            new BasicBug(LayoutId.ES_LATAM, 0x2E, 0, '¡', '¿'),
            new BasicBug(LayoutId.ES_LATAM, 0x2E, 1, '¿', '¡'),
            // LATAM puts { [ on 0x34 and } ] on 0x31; Basic has both pairs layer-swapped.
            new BasicBug(LayoutId.ES_LATAM, 0x34, 0, '[', '{'),
            new BasicBug(LayoutId.ES_LATAM, 0x34, 1, '{', '['),
            new BasicBug(LayoutId.ES_LATAM, 0x31, 0, ']', '}'),
            new BasicBug(LayoutId.ES_LATAM, 0x31, 1, '}', ']'),
            // LATAM reaches € through AltGr+E; Basic does not declare it at all.
            new BasicBug(LayoutId.ES_LATAM, 0x08, 2, null, '€'),
    };

    /** One Basic-side defect that Pro deliberately does not copy. */
    private static final class BasicBug {
        final LayoutId id;
        final int hid;
        final int level;
        final Character basic;
        final Character pro;
        boolean hit;

        BasicBug(LayoutId id, int hid, int level, Character basic, Character pro) {
            this.id = id;
            this.hid = hid;
            this.level = level;
            this.basic = basic;
            this.pro = pro;
        }

        String describe() {
            return id.name() + " 0x" + Integer.toHexString(hid) + " " + LEVEL_NAMES[level]
                    + " basic=" + show(basic) + " pro=" + show(pro);
        }
    }

    @Test
    public void reportParityGaps() throws Exception {
        for (BasicBug bug : BASIC_BUGS) {
            bug.hit = false;
        }
        List<String> gaps = new ArrayList<>();
        Map<String, Integer> kinds = new TreeMap<>();
        StringBuilder md = new StringBuilder();
        md.append("# Basic vs Pro 字符对照账本\n\n");
        md.append("由 `BasicProParityTest` 自动生成，请勿手改。\n\n");
        md.append("分类：`PRO_MISSING` Pro 少字符（最危险）｜`BASIC_MISSING` Basic 少字符｜")
                .append("`MISMATCH` 两侧字符不同｜`DEAD_KEY_SEMANTIC` 字符相同但 Pro 声明为死键｜")
                .append("`SPACE_KEY` Pro 用专用键处理空格，不需要字符单元｜")
                .append("`ALTGR_ALIAS` 同一字符在宿主上有多个扫描码，Pro 只保留一个发送位置｜")
                .append("`BASIC_BUG` Basic 在该位置与参考布局不符，Pro 已正确（Basic 冻结期不修）。\n");

        for (LayoutId id : LayoutId.values()) {
            LayoutTable pro = LayoutTableRegistry.table(id);
            md.append("\n## ").append(id.name()).append('\n');
            if (!pro.id().equals(id)) {
                md.append("\n无独立表，回落 `").append(pro.id().name()).append("`。\n");
                continue;
            }
            Map<Integer, KeyBinding> basic = bindingsByHid(BASIC.get(id));
            TreeSet<Integer> hids = new TreeSet<>(basic.keySet());
            for (LayoutCell cell : pro.cells()) {
                hids.add(cell.hid);
            }

            int before = gaps.size();
            StringBuilder rows = new StringBuilder();
            for (int hid : hids) {
                LayoutCell cell = pro.cell(hid);
                KeyBinding binding = basic.get(hid);
                for (int level = 0; level < LAYERS.length; level++) {
                    Character b = basicChar(binding, LAYERS[level]);
                    Character p = proChar(cell, level);
                    String kind = classify(id, pro, hid, level, b, p, pro.isDeadKeyLevel(hid, level));
                    if (kind == null) {
                        continue;
                    }
                    kinds.merge(kind, 1, Integer::sum);
                    rows.append("| 0x").append(String.format("%02X", hid)).append(" | ")
                            .append(LEVEL_NAMES[level]).append(" | ")
                            .append(show(b)).append(" | ").append(show(p)).append(" | ")
                            .append(kind).append(" |\n");
                    gaps.add(id.name() + " hid=0x" + Integer.toHexString(hid)
                            + " level=" + LEVEL_NAMES[level] + " " + kind
                            + " basic=" + show(b) + " pro=" + show(p));
                }
            }
            int count = gaps.size() - before;
            md.append("\n").append(count).append(" 条差异\n\n");
            if (rows.length() == 0) {
                md.append("无差异。\n");
            } else {
                md.append("| HID | 层 | Basic | Pro | 分类 |\n|---|---|---|---|---|\n").append(rows);
            }
        }

        md.append("\n## Basic 待修（Basic 冻结期，Pro 不照抄）\n\n")
                .append("下面这些位置 KM Basic 与参考布局（XKB `latam(basic)` / Windows es-419）不符，")
                .append("账本里标记为 `BASIC_BUG`。Pro 保留正确值，等 Basic 解冻后再单独修。\n\n")
                .append("| 布局 | HID | 层 | Basic | Pro（正确） |\n|---|---|---|---|---|\n");
        for (BasicBug bug : BASIC_BUGS) {
            md.append("| ").append(bug.id.name()).append(" | 0x")
                    .append(String.format("%02X", bug.hid)).append(" | ")
                    .append(LEVEL_NAMES[bug.level]).append(" | ")
                    .append(show(bug.basic)).append(" | ").append(show(bug.pro)).append(" |\n");
        }

        File out = new File("build/reports/keyboard-parity.md");
        out.getParentFile().mkdirs();
        try (Writer w = new OutputStreamWriter(
                new FileOutputStream(out), StandardCharsets.UTF_8)) {
            w.write(md.toString());
        }

        System.out.println("[parity] gaps=" + gaps.size() + " kinds=" + kinds
                + " report=" + out.getAbsolutePath());
        assertTrue("parity report should be written", out.isFile());
        assertEquals("total gap count may only shrink", EXPECTED_TOTAL, gaps.size());
        assertEquals("PRO_MISSING may only shrink", EXPECTED_PRO_MISSING,
                kindCount(kinds, "PRO_MISSING"));
        assertEquals("BASIC_MISSING may only shrink", EXPECTED_BASIC_MISSING,
                kindCount(kinds, "BASIC_MISSING"));
        assertEquals("MISMATCH may only shrink", EXPECTED_MISMATCH,
                kindCount(kinds, "MISMATCH"));
        assertEquals("DEAD_KEY_SEMANTIC may only shrink", EXPECTED_DEAD_KEY_SEMANTIC,
                kindCount(kinds, "DEAD_KEY_SEMANTIC"));
        assertEquals("SPACE_KEY may only shrink", EXPECTED_SPACE_KEY,
                kindCount(kinds, "SPACE_KEY"));
        assertEquals("ALTGR_ALIAS may only shrink", EXPECTED_ALTGR_ALIAS,
                kindCount(kinds, "ALTGR_ALIAS"));
        assertEquals("BASIC_BUG count must stay in sync with the list", EXPECTED_BASIC_BUG,
                kindCount(kinds, "BASIC_BUG"));
        for (BasicBug bug : BASIC_BUGS) {
            assertTrue("no longer a difference, drop it from BASIC_BUGS: " + bug.describe(),
                    bug.hit);
        }
    }

    private static int kindCount(Map<String, Integer> kinds, String kind) {
        return kinds.getOrDefault(kind, 0);
    }

    private static Map<Integer, KeyBinding> bindingsByHid(BasicKeyboardLayout layout) {
        Map<Integer, KeyBinding> out = new LinkedHashMap<>();
        KeyBinding[][] rows = {
                layout.getNumberRowMappings(),
                layout.getQwertyRow1Mappings(),
                layout.getQwertyRow2Mappings(),
                layout.getQwertyRow3Mappings(),
                layout.getBottomRowMappings()
        };
        for (KeyBinding[] row : rows) {
            for (KeyBinding b : row) {
                if (b != null && !out.containsKey(b.primaryHidCode)) {
                    out.put(b.primaryHidCode, b);
                }
            }
        }
        return out;
    }

    /** Character Basic actually sends for that layer, or null for non-character keys. */
    private static Character basicChar(KeyBinding binding, Layer layer) {
        if (binding == null) {
            return null;
        }
        KeyAction action = binding.actions.get(layer);
        if (action == null || action.output == null || action.output.length() != 1) {
            return null;
        }
        return action.output.charAt(0);
    }

    private static Character proChar(LayoutCell cell, int level) {
        if (cell == null) {
            return null;
        }
        char c = cell.charAt(level);
        return c == 0 ? null : c;
    }

    private static String classify(LayoutId id, LayoutTable pro, int hid, int level,
                                   Character basic, Character proChar, boolean proDead) {
        if (basic == null && proChar == null) {
            return null;
        }
        if (matchBasicBug(id, hid, level, basic, proChar)) {
            return "BASIC_BUG";
        }
        // Pro models the space bar as a dedicated key, never as a character cell.
        if (proChar == null && basic != null && basic == ' ' && hid == 0x2C) {
            return "SPACE_KEY";
        }
        if (basic != null && proChar == null) {
            // A host may answer one character from more than one scan code: it-IT and es-ES
            // give € on both AltGr+5 and AltGr+E, de-DK keeps € on AltGr+5 while the frame
            // also hints AltGr+E, and be-BE prints ^ on AltGr+6 although Pro already reaches
            // it through the dead key. The frame shows every alias; Pro declares a single
            // sending position per character, so an extra AltGr hint is not a real gap.
            if (level == 2 && pro.resolve(basic) != null) {
                return "ALTGR_ALIAS";
            }
            return "PRO_MISSING";
        }
        if (basic == null) {
            return "BASIC_MISSING";
        }
        if (!basic.equals(proChar)) {
            return "MISMATCH";
        }
        return proDead ? "DEAD_KEY_SEMANTIC" : null;
    }

    /** Marks the matching entry in {@link #BASIC_BUGS} so the run can verify it still applies. */
    private static boolean matchBasicBug(LayoutId id, int hid, int level,
                                         Character basic, Character proChar) {
        for (BasicBug bug : BASIC_BUGS) {
            if (bug.id == id && bug.hid == hid && bug.level == level
                    && same(bug.basic, basic) && same(bug.pro, proChar)) {
                bug.hit = true;
                return true;
            }
        }
        return false;
    }

    private static boolean same(Character a, Character b) {
        return a == null ? b == null : a.equals(b);
    }

    private static String show(Character c) {
        if (c == null) {
            return "—";
        }
        if (c >= 0x20 && c < 0x7F) {
            return "'" + c + "'";
        }
        return String.format("U+%04X", (int) c);
    }
}
