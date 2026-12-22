package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * British (en-GB) table.
 *
 * <p>Same letter block as US. What differs is the top row: {@code Shift+2} is {@code "} rather
 * than {@code @}, {@code Shift+3} is {@code £}, and the two keys that sit right of {@code 0} and
 * right of {@code ;} carry {@code #} and {@code @}. The ISO key at 0x64 is the one that types
 * {@code \} and {@code |}, which is why no US-style backslash sits in the symbol row.
 *
 * <p>The {@code alternates} follow the same positional folding as the US table: each number-row
 * key keeps its base and Shift characters together on {@code q..p} ({@code 1 !}, {@code 2 "},
 * {@code 3 £} ... {@code 0 )}), with {@code é} and {@code €} staying on the keys whose AltGr
 * level produces them. The punctuation row and the ISO key, none of which have positions on the
 * phone frame, are spread over the remaining letter keys at no more than three visible
 * candidates per key.
 */
public final class LayoutTableUK {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableUK() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.UK);

        // Letters keep their ANSI positions. Each top-row key folds its own number-row pair:
        // q=1!, w=2", e=3£ (+ AltGr é), r=4$ (+ AltGr €), and so on. The remaining punctuation
        // is spread over the letters that are left; b carries the whole 0x35 key (` ¬ ¦), and
        // l carries 0x34 (' @).
        b.cell(0x04, 'a', 'A', "#,~", "#")
                .cell(0x05, 'b', 'B', "`,¬,¦", "`")
                .cell(0x06, 'c', 'C', "=", "=")
                .cell(0x07, 'd', 'D', "|", "|")
                .cell(0x08, 'e', 'E', 'é', (char) 0, "3,£", "3")
                .cell(0x09, 'f', 'F', "[", "[")
                .cell(0x0A, 'g', 'G', "]", "]")
                .cell(0x0B, 'h', 'H', "{", "{")
                .cell(0x0C, 'i', 'I', "8,*", "8")
                .cell(0x0D, 'j', 'J', "}", "}")
                .cell(0x0E, 'k', 'K', ";,:", ";")
                .cell(0x0F, 'l', 'L', "',@", "'")
                .cell(0x10, 'm', 'M', (char) 0, (char) 0, new String[]{",", "<"}, ",")
                .cell(0x11, 'n', 'N', ".,>", ".")
                .cell(0x12, 'o', 'O', "9,(", "9")
                .cell(0x13, 'p', 'P', "0,)", "0")
                .cell(0x14, 'q', 'Q', "1,!", "1")
                .cell(0x15, 'r', 'R', "4,$,€", "4")
                .cell(0x16, 's', 'S', "\\", "\\")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,&", "7")
                .cell(0x19, 'v', 'V', "+", "+")
                .cell(0x1A, 'w', 'W', "2,\"", "2")
                .cell(0x1B, 'x', 'X', "_", "_")
                .cell(0x1C, 'y', 'Y', "6,^", "6")
                .cell(0x1D, 'z', 'Z', "-", "-");

        // Number row.
        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '"')
                .cell(0x20, '3', '£')
                .cell(0x21, '4', '$', '€', (char) 0)
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '^')
                .cell(0x24, '7', '&')
                .cell(0x25, '8', '*')
                .cell(0x26, '9', '(')
                .cell(0x27, '0', ')');

        // Symbol row. 0x32 is the UK hash key, 0x34 the apostrophe/at key.
        b.cell(0x2D, '-', '_')
                .cell(0x2E, '=', '+')
                .cell(0x2F, '[', '{')
                .cell(0x30, ']', '}')
                .cell(0x32, '#', '~')
                .cell(0x33, ';', ':')
                .cell(0x34, '\'', '@')
                .cell(0x35, '`', '¬', '¦', (char) 0)
                .cell(0x36, ',', '<')
                .cell(0x37, '.', '>')
                .cell(0x38, '/', '?');

        // ISO-only key: backslash and bar live here on a UK keyboard.
        b.cell(0x64, '\\', '|');

        return b.build();
    }
}
