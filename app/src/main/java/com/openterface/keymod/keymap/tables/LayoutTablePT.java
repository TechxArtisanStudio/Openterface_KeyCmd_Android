package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Portuguese (pt-PT) table, an ISO layout.
 *
 * <p>The letter block is ANSI; what differs is the top row and the right end of the symbol row:
 * {@code 7 8 9 0} carry the slash, bracket, brace and equals pairs on Shift and AltGr, the two
 * keys right of {@code ç} hold {@code º ª} and {@code \ |}, and 0x33 is {@code ç}. The ISO key at
 * 0x64 gives {@code < >}. Five accents are dead keys - acute and grave on 0x30, tilde and
 * circumflex on 0x31, diaeresis on the AltGr level of 0x2F - so {@code á é í ó ú}, {@code ã õ},
 * {@code â ê ô} and {@code ü} are composed rather than printed.
 *
 * <p>The {@code alternates} fold the number row onto the top letter row in pairs: {@code 1 !},
 * {@code 2 " @}, {@code 3 # £} ... the zero with its equals and brace, so a digit and the
 * symbols on its physical key stay one long press away on the phone frame, which has no number
 * row. {@code €} lives on {@code e}'s AltGr level only (a Portuguese host also answers
 * AltGr+5 with it, but the table keeps one sending position per character). The symbol row and
 * the ISO key are spread over the remaining letter caps so every frame key offers at least one
 * candidate, and the dead accents are offered as candidates too so a lone accent is still one
 * press away.
 */
public final class LayoutTablePT {

    private static final LayoutTable INSTANCE = build();

    private LayoutTablePT() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.PT);

        // Letters keep their ANSI positions. Each top-row key folds its own number-row pair:
        // q=1!, w=2"@, e=3#£ (+ AltGr €), r=4$§, t=5%, y=6&, u=7/{, i=8([, o=9)], p=0=}.
        // The remaining symbol-row characters are spread over the other letters, one or two
        // per cap, so no key is left without a candidate.
        b.cell(0x04, 'a', 'A')
                .cell(0x05, 'b', 'B', "',?", "'")
                .cell(0x06, 'c', 'C', "«", "«")
                .cell(0x07, 'd', 'D', "¨", "¨")
                .cell(0x08, 'e', 'E', '€', (char) 0, "3,#,£", "3")
                .cell(0x09, 'f', 'F', "»", "»")
                .cell(0x0A, 'g', 'G', "+", "+")
                .cell(0x0B, 'h', 'H', "*", "*")
                .cell(0x0C, 'i', 'I', "8,(,[", "8")
                .cell(0x0D, 'j', 'J', "~,^", "~")
                .cell(0x0E, 'k', 'K', "´,`", "´")
                .cell(0x0F, 'l', 'L', "º", "º")
                .cell(0x10, 'm', 'M', (char) 0, (char) 0, new String[]{",", ";"}, ",")
                .cell(0x11, 'n', 'N', ".,:", ".")
                .cell(0x12, 'o', 'O', "9,),]", "9")
                .cell(0x13, 'p', 'P', "0,=,}", "0")
                .cell(0x14, 'q', 'Q', "1,!", "1")
                .cell(0x15, 'r', 'R', "4,$,§", "4")
                .cell(0x16, 's', 'S', "ª", "ª")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,/,{", "7")
                .cell(0x19, 'v', 'V', "\\", "\\")
                .cell(0x1A, 'w', 'W', "2,\",@", "2")
                .cell(0x1B, 'x', 'X', "|", "|")
                .cell(0x1C, 'y', 'Y', "6,&", "6")
                .cell(0x1D, 'z', 'Z', "<", "<");

        // Number row. AltGr adds @ £ § { [ ] } on the top-row digits. The € alias on 0x22 is
        // deliberately not declared: `e` already sends it, and one character may have only one
        // sending position in the table.
        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '"', '@', (char) 0)
                .cell(0x20, '3', '#', '£', (char) 0)
                .cell(0x21, '4', '$', '§', (char) 0)
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '&')
                .cell(0x24, '7', '/', '{', (char) 0)
                .cell(0x25, '8', '(', '[', (char) 0)
                .cell(0x26, '9', ')', ']', (char) 0)
                .cell(0x27, '0', '=', '}', (char) 0);

        // Symbol row: the quote, guillemets, plus, the dead accents, ç, the ordinals and the
        // backslash pair. 0x30's AltGr ^ is the same accent as 0x31 Shift, so it is declared
        // once, on 0x31.
        b.cell(0x2D, '\'', '?')
                .cell(0x2E, '«', '»')
                .cell(0x2F, '+', '*', '¨', (char) 0)
                .cell(0x30, '´', '`')
                .cell(0x31, '~', '^')
                .cell(0x33, 'ç', 'Ç')
                .cell(0x34, 'º', 'ª')
                .cell(0x35, '\\', '|')
                .cell(0x36, ',', ';')
                .cell(0x37, '.', ':')
                .cell(0x38, '-', '_', ">", ">");

        // ISO-only key.
        b.cell(0x64, '<', '>');

        // Five accents are armed rather than typed. Declaration order also decides the order of
        // the derived candidates, so the acute comes first: á é í ó ú lead what a reader of
        // Portuguese looks for on a vowel key.
        b.dead(0x30, LayoutCell.LEVEL_BASE, '´')
                .dead(0x30, LayoutCell.LEVEL_SHIFT, '`')
                .dead(0x31, LayoutCell.LEVEL_BASE, '~')
                .dead(0x31, LayoutCell.LEVEL_SHIFT, '^')
                .dead(0x2F, LayoutCell.LEVEL_ALTGR, '¨');

        return b.build();
    }
}
