package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Latin American Spanish (es-419) table.
 *
 * <p>QWERTY plus {@code ñ} on 0x33, like Spain, but the symbols move: {@code @} is AltGr+Q
 * rather than AltGr+2, {@code ¿ ¡} sit on 0x2E, and the braces split across two ISO positions -
 * {@code { [} on 0x34 with a circumflex dead key behind AltGr, {@code } ]} on 0x31. Acute and
 * diaeresis share 0x2F as dead keys, which is what makes {@code á é í ó ú ü} reachable.
 *
 * <p>Positions follow XKB {@code latam(basic)}, which is also what Windows {@code es-419} ships:
 * 0x35 carries the bar/degree/not-sign triple, 0x2D carries the backslash behind AltGr, and
 * 0x30 puts the tilde on AltGr. Where this table disagrees with KM Basic, Basic is the one
 * that is wrong (it swaps base/Shift on 0x2E, 0x34 and 0x31, and misses AltGr+E {@code €});
 * those entries are recorded as {@code BASIC_BUG} in {@code BasicProParityTest} instead of
 * being copied here.
 *
 * <p>The {@code alternates} use the same folding as the other tables: the number row rides in
 * pairs on {@code q..p} ({@code 1 !}, {@code 2 "}, {@code 3 #} ... {@code 0 =}), {@code } and
 * {@code ]} stay together on {@code m}, {@code ñ/Ñ} derive onto {@code n} from the table itself
 * instead of being repeated on unrelated keys, and the remaining punctuation is spread over the
 * rest of the letter block.
 */
public final class LayoutTableESLatAm {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableESLatAm() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.ES_LATAM);

        // Letters: QWERTY order, ñ where US keeps the semicolon. Each top-row key folds its
        // number-row pair; the remaining punctuation and AltGr symbols are spread over the
        // other keys. ñ/Ñ are not listed anywhere - they derive on n.
        b.cell(0x04, 'a', 'A', "'", "'")
                .cell(0x05, 'b', 'B', "\\", "\\")
                .cell(0x06, 'c', 'C', "~", "~")
                .cell(0x07, 'd', 'D', "|", "|")
                .cell(0x08, 'e', 'E', '€', (char) 0, "3,#", "3")
                .cell(0x09, 'f', 'F', "¡,¿", "¡")
                .cell(0x0A, 'g', 'G', "°", "°")
                .cell(0x0B, 'h', 'H', "¬", "¬")
                .cell(0x0C, 'i', 'I', "8,(", "8")
                .cell(0x0D, 'j', 'J', "+,*", "+")
                .cell(0x0E, 'k', 'K', (char) 0, (char) 0, new String[]{",", ";"}, ",")
                .cell(0x0F, 'l', 'L', "{,[", "{")
                .cell(0x10, 'm', 'M', "},]", "}")
                .cell(0x11, 'n', 'N')
                .cell(0x12, 'o', 'O', "9,)", "9")
                .cell(0x13, 'p', 'P', "0,=", "0")
                .cell(0x14, 'q', 'Q', '@', (char) 0, "1,!", "1")
                .cell(0x15, 'r', 'R', "4,$", "4")
                .cell(0x16, 's', 'S', "?", "?")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,/", "7")
                .cell(0x19, 'v', 'V', "<", "<")
                .cell(0x1A, 'w', 'W', "2,\"", "2")
                .cell(0x1B, 'x', 'X', ">", ">")
                .cell(0x1C, 'y', 'Y', "6,&", "6")
                .cell(0x1D, 'z', 'Z', ".,:", ".");

        // Number row. XKB also answers AltGr+1 with a bar, but 0x35 already carries it as the
        // base character; a table declares one sending position per character, so that alias is
        // left out the same way the other AltGr aliases are.
        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '"')
                .cell(0x20, '3', '#')
                .cell(0x21, '4', '$')
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '&')
                .cell(0x24, '7', '/')
                .cell(0x25, '8', '(')
                .cell(0x26, '9', ')')
                .cell(0x27, '0', '=');

        // Symbol row: ¿ ¡, the dead accents, then the plus and brace keys.
        b.cell(0x2D, '\'', '?', '\\', (char) 0)
                .cell(0x2E, '¿', '¡')
                .cell(0x2F, '´', '¨')
                .cell(0x30, '+', '*', '~', (char) 0)
                .cell(0x33, 'ñ', 'Ñ')
                .cell(0x34, '{', '[', '^', (char) 0)
                .cell(0x36, ',', ';')
                .cell(0x37, '.', ':')
                .cell(0x38, '-', '_');

        // 0x31 closes the brace pair; 0x35 is the bar/degree/not-sign triple left of the 1.
        b.cell(0x31, '}', ']')
                .cell(0x35, '|', '°', '¬', (char) 0);

        // ISO-only key.
        b.cell(0x64, '<', '>');

        b.dead(0x2F, LayoutCell.LEVEL_BASE, '´')
                .dead(0x2F, LayoutCell.LEVEL_SHIFT, '¨')
                .dead(0x34, LayoutCell.LEVEL_ALTGR, '^');

        return b.build();
    }
}