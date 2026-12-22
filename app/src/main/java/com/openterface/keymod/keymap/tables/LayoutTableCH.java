package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Swiss German (de-CH) table, a QWERTZ layout with an ISO key.
 *
 * <p>The letters are QWERTZ: 0x1C types {@code z} and 0x1D types {@code y}. The three umlauts
 * own the right end of the symbol row - {@code ü} on 0x2F, {@code ö} on 0x33, {@code ä} on
 * 0x34 - while {@code 0x35} carries the section-sign and degree pair, {@code 0x31} holds the
 * dollar, pound and closing-brace trio and {@code 0x30} prints {@code ¨ ! ]}. The Swiss top row
 * is its own shape: the digits shift to {@code + " * ç % & / ( ) =} and AltGr adds
 * {@code ¦ @ # ¬ | ¢}; the {@code °} and {@code §} aliases on AltGr+4 and AltGr+5 are already
 * printed by {@code 0x35}, so they stay out of the number row. The ISO key at 0x64 gives
 * {@code < >}.
 *
 * <p>Five accents are dead keys: {@code ´} on AltGr+0x2D, {@code ^}, {@code `} and {@code ~}
 * on the three levels of 0x2E, and {@code ¨} on the base level of 0x30. That is what makes
 * {@code é à â ê ñ ã} reachable from a Swiss keyboard.
 *
 * <p>The {@code alternates} fold the number row onto the top letter row in pairs -
 * {@code 1 + ¦}, {@code 2 " @}, {@code 3 * #} ... {@code 0 =} - and spread the symbol row over
 * the remaining caps so every frame key offers a candidate. {@code ü ö ä} are not copied into
 * other keys: they derive onto their own vowels through the diaeresis dead key, and {@code ç}
 * derives onto {@code c}. Two alias positions from the host layout ({@code °} on AltGr+4 and
 * {@code §} on AltGr+5) are left out because {@code 0x35} already prints them; the table keeps
 * one sending position per character.
 */
public final class LayoutTableCH {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableCH() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.CH);

        // Letters: QWERTZ swaps y and z. Each top-row key folds its own number-row pair:
        // q=1+¦, w=2"@, e=3*#, r=4, t=5%, y(0x1C)=6&¬, u=7/|, i=8(¢, o=9), p=0=.
        // The ç that shares the 4 key is left to derive onto c, and the rest of the symbol row
        // is spread one token per consonant so every cap has one.
        b.cell(0x04, 'a', 'A', "¨", "¨")
                .cell(0x05, 'b', 'B', "',?", "'")
                .cell(0x06, 'c', 'C', "`", "`")
                .cell(0x07, 'd', 'D', "]", "]")
                .cell(0x08, 'e', 'E', "3,*,#", "3")
                .cell(0x09, 'f', 'F', "$", "$")
                .cell(0x0A, 'g', 'G', "£", "£")
                .cell(0x0B, 'h', 'H', "}", "}")
                .cell(0x0C, 'i', 'I', "8,(,¢", "8")
                .cell(0x0D, 'j', 'J', "§", "§")
                .cell(0x0E, 'k', 'K', "°", "°")
                .cell(0x0F, 'l', 'L', "<", "<")
                .cell(0x10, 'm', 'M', 'µ', (char) 0, new String[]{",", ";"}, ",")
                .cell(0x11, 'n', 'N', ".,:", ".")
                .cell(0x12, 'o', 'O', "9,)", "9")
                .cell(0x13, 'p', 'P', "0,=", "0")
                .cell(0x14, 'q', 'Q', "1,+,¦", "1")
                .cell(0x15, 'r', 'R', "4", "4")
                .cell(0x16, 's', 'S', "!", "!")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,/,|", "7")
                .cell(0x19, 'v', 'V', "~", "~")
                .cell(0x1A, 'w', 'W', "2,\",@", "2")
                .cell(0x1B, 'x', 'X', "^", "^")
                .cell(0x1C, 'z', 'Z', "6,&,¬", "6")
                .cell(0x1D, 'y', 'Y', ">", ">");

        // Number row: Swiss digits shift to + " * ç % & / ( ) =. The ° of 0x21 AltGr and the §
        // of 0x22 AltGr are printed on 0x35 already, so they stay out of these cells.
        b.cell(0x1E, '1', '+', '¦', (char) 0)
                .cell(0x1F, '2', '"', '@', (char) 0)
                .cell(0x20, '3', '*', '#', (char) 0)
                .cell(0x21, '4', 'ç')
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '&', '¬', (char) 0)
                .cell(0x24, '7', '/', '|', (char) 0)
                .cell(0x25, '8', '(', '¢', (char) 0)
                .cell(0x26, '9', ')')
                .cell(0x27, '0', '=');

        // Symbol row: quote/acute, the three dead accents, the umlauts, the section pairs and
        // the brace pair. 0x38 folds the acute as its candidate so the AltGr+0x2D accent is
        // also reachable from a frame cap.
        b.cell(0x2D, '\'', '?', '´', (char) 0)
                .cell(0x2E, '^', '`', '~', (char) 0)
                .cell(0x2F, 'ü', 'Ü')
                .cell(0x30, '¨', '!', ']', (char) 0)
                .cell(0x31, '$', '£', '}', (char) 0)
                .cell(0x33, 'ö', 'Ö')
                .cell(0x34, 'ä', 'Ä')
                .cell(0x35, '§', '°')
                .cell(0x36, ',', ';')
                .cell(0x37, '.', ':')
                .cell(0x38, '-', '_', "´", "´");

        // ISO-only key.
        b.cell(0x64, '<', '>');

        // Five accents are armed rather than typed. The acute is declared first so the derived
        // candidates on a vowel lead with á é í ó ú; the diaeresis follows because ä ö ü are
        // printed on the umlaut keys and still derive onto a o u.
        b.dead(0x2D, LayoutCell.LEVEL_ALTGR, '´')
                .dead(0x2E, LayoutCell.LEVEL_SHIFT, '`')
                .dead(0x2E, LayoutCell.LEVEL_BASE, '^')
                .dead(0x2E, LayoutCell.LEVEL_ALTGR, '~')
                .dead(0x30, LayoutCell.LEVEL_BASE, '¨');

        return b.build();
    }
}
