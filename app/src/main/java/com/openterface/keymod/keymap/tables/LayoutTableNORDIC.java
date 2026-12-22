package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Nordic (NO/SE/FI) table, an ISO layout shared by the three languages.
 *
 * <p>QWERTY letters plus the three Nordic letters - {@code å} on 0x2F, {@code æ} on 0x33 and
 * {@code ø} on 0x34 - with {@code § ½} on 0x35, {@code ¨ ^ ~} on the three levels of 0x30 and
 * {@code ´ `} on 0x2E. Five accents are dead keys, so {@code ä ö ü}, {@code á é í ó ú},
 * {@code à è ì ò ù}, {@code â ê î ô û} and {@code ã õ ñ} stay reachable on the shared layout.
 * The ISO key at 0x64 gives {@code < >}.
 *
 * <p>The {@code alternates} follow the same positional folding as the other tables: the top
 * letter row carries the number-row pairs ({@code 1 !}, {@code 2 "}, {@code 3 #}, {@code 4 ¤}
 * ... {@code 0 =}), {@code å/æ/ø} sit on {@code a/s/d}, and the rest of the symbol row plus the
 * dead accents are spread so every frame cap offers at least one candidate.
 *
 * <p>The character set matches the KM Basic {@code NORDIC_QWERTY} reference data exactly: that
 * table declares no AltGr symbols beyond {@code €} on {@code e} and {@code ~} on 0x30, so
 * {@code @ $ { } [ ] \ |} are not part of this layout and fall through to the OS Unicode entry
 * path instead of being guessed on a key that produces something else on a Nordic host.
 */
public final class LayoutTableNORDIC {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableNORDIC() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.NORDIC);

        // Letters keep their ANSI positions; the three Nordic letters live on the symbol row.
        // Each top-row key folds its number-row pair: q=1!, w=2", e=3# (+ AltGr €), r=4¤,
        // t=5%, y=6&, u=7/, i=8(, o=9), p=0=. The Nordic letters sit on a/s/d and the remaining
        // symbol-row characters fill one or two slots on every other cap.
        b.cell(0x04, 'a', 'A', "å,Å", "å")
                .cell(0x05, 'b', 'B', "´,`", "´")
                .cell(0x06, 'c', 'C', "¨,^", "¨")
                .cell(0x07, 'd', 'D', "ø,Ø", "ø")
                .cell(0x08, 'e', 'E', '€', (char) 0, "3,#", "3")
                .cell(0x09, 'f', 'F', "~,§", "~")
                .cell(0x0A, 'g', 'G', "½", "½")
                .cell(0x0B, 'h', 'H', "+", "+")
                .cell(0x0C, 'i', 'I', "8,(", "8")
                .cell(0x0D, 'j', 'J', "?", "?")
                .cell(0x0E, 'k', 'K', "'", "'")
                .cell(0x0F, 'l', 'L', "*", "*")
                .cell(0x10, 'm', 'M', (char) 0, (char) 0, new String[]{","}, ",")
                .cell(0x11, 'n', 'N', ";", ";")
                .cell(0x12, 'o', 'O', "9,)", "9")
                .cell(0x13, 'p', 'P', "0,=", "0")
                .cell(0x14, 'q', 'Q', "1,!", "1")
                .cell(0x15, 'r', 'R', "4,¤", "4")
                .cell(0x16, 's', 'S', "æ,Æ", "æ")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,/", "7")
                .cell(0x19, 'v', 'V', ".", ".")
                .cell(0x1A, 'w', 'W', "2,\"", "2")
                .cell(0x1B, 'x', 'X', ":", ":")
                .cell(0x1C, 'y', 'Y', "6,&", "6")
                .cell(0x1D, 'z', 'Z', "<", "<");

        // Number row. The Nordic table follows the Danish number row: Shift+4 is ¤.
        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '"')
                .cell(0x20, '3', '#')
                .cell(0x21, '4', '¤')
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '&')
                .cell(0x24, '7', '/')
                .cell(0x25, '8', '(')
                .cell(0x26, '9', ')')
                .cell(0x27, '0', '=');

        // Symbol row: plus, the five dead accents, the three Nordic letters and the rest.
        b.cell(0x2D, '+', '?')
                .cell(0x2E, '´', '`')
                .cell(0x2F, 'å', 'Å')
                .cell(0x30, '¨', '^', '~', (char) 0)
                .cell(0x31, '\'', '*')
                .cell(0x33, 'æ', 'Æ')
                .cell(0x34, 'ø', 'Ø')
                .cell(0x35, '§', '½')
                .cell(0x36, ',', ';')
                .cell(0x37, '.', ':')
                .cell(0x38, '-', '_', ">", ">");

        // ISO-only key.
        b.cell(0x64, '<', '>');

        // Five accents are armed rather than typed: acute and grave on 0x2E, diaeresis,
        // circumflex and tilde on 0x30. The acute is declared first so the derived candidates
        // on a vowel lead with á é í ó ú.
        b.dead(0x2E, LayoutCell.LEVEL_BASE, '´')
                .dead(0x2E, LayoutCell.LEVEL_SHIFT, '`')
                .dead(0x30, LayoutCell.LEVEL_BASE, '¨')
                .dead(0x30, LayoutCell.LEVEL_SHIFT, '^')
                .dead(0x30, LayoutCell.LEVEL_ALTGR, '~');

        return b.build();
    }
}
