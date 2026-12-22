package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Spanish (Spain, es-ES) table.
 *
 * <p>QWERTY plus {@code ñ} on 0x33, with the inverted marks {@code ¿ ¡} on 0x2E and the two
 * accents that actually see daily use - acute and diaeresis - sharing 0x34 as dead keys. That
 * combination is what makes {@code á é í ó ú ü} reachable without a second layout.
 *
 * <p>Brackets, braces, {@code @ # \ |} all sit on AltGr - braces on 0x31 (AltGr+ç) and 0x34
 * (AltGr+´), brackets on 0x2F and 0x30 - and AltGr itself sits on positions the phone frame
 * does not have, so those characters are folded onto the letter keys.
 *
 * <p>The {@code alternates} use the same folding as the other tables: the number row rides in
 * pairs on {@code q..p} ({@code 1 !}, {@code 2 "}, {@code 3 ·} ... {@code 0 =}), {@code ñ/Ñ} and
 * {@code ç/Ç} are left to derive onto {@code n} and {@code c} from the table itself instead of
 * being repeated on unrelated keys, and the remaining punctuation, braces and AltGr symbols are
 * spread evenly over the rest of the letter block.
 */
public final class LayoutTableES {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableES() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.ES_SPAIN);

        // Letters: QWERTY order, ñ where US keeps the semicolon. Each top-row key folds its
        // number-row pair; the remaining punctuation and AltGr symbols are spread over the
        // other keys. ñ/Ñ and ç/Ç are not listed anywhere - they derive on n and c.
        b.cell(0x04, 'a', 'A', "#", "#")
                .cell(0x05, 'b', 'B', "<,>", "<")
                .cell(0x06, 'c', 'C', "{", "{")
                .cell(0x07, 'd', 'D', "|", "|")
                .cell(0x08, 'e', 'E', '€', (char) 0, "3,·", "3")
                .cell(0x09, 'f', 'F', "¡,¿", "¡")
                .cell(0x0A, 'g', 'G', "}", "}")
                .cell(0x0B, 'h', 'H', ".,:", ".")
                .cell(0x0C, 'i', 'I', "8,(", "8")
                .cell(0x0D, 'j', 'J', "+,*", "+")
                .cell(0x0E, 'k', 'K', (char) 0, (char) 0, new String[]{",", ";"}, ",")
                .cell(0x0F, 'l', 'L', "',?", "'")
                .cell(0x10, 'm', 'M', "[,]", "[")
                .cell(0x11, 'n', 'N', "~", "~")
                .cell(0x12, 'o', 'O', "9,)", "9")
                .cell(0x13, 'p', 'P', "0,=", "0")
                .cell(0x14, 'q', 'Q', "1,!", "1")
                .cell(0x15, 'r', 'R', "4,$", "4")
                .cell(0x16, 's', 'S', "\\", "\\")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,/", "7")
                .cell(0x19, 'v', 'V', "@", "@")
                .cell(0x1A, 'w', 'W', "2,\"", "2")
                .cell(0x1B, 'x', 'X', "º,ª", "º")
                .cell(0x1C, 'y', 'Y', "6,&", "6")
                .cell(0x1D, 'z', 'Z', "¬", "¬");

        // Number row: AltGr carries bar, at and hash.
        b.cell(0x1E, '1', '!', '|', (char) 0)
                .cell(0x1F, '2', '"', '@', (char) 0)
                .cell(0x20, '3', '·', '#', (char) 0)
                .cell(0x21, '4', '$', '~', (char) 0)
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '&', '¬', (char) 0)
                .cell(0x24, '7', '/')
                .cell(0x25, '8', '(')
                .cell(0x26, '9', ')')
                .cell(0x27, '0', '=');

        // Symbol row: quote over dash, inverted marks, then the AltGr bracket pair.
        b.cell(0x2D, '\'', '?')
                .cell(0x2E, '¡', '¿')
                .cell(0x2F, '`', '^', '[', (char) 0)
                .cell(0x30, '+', '*', ']', (char) 0)
                .cell(0x31, 'ç', 'Ç', '}', (char) 0)
                .cell(0x33, 'ñ', 'Ñ')
                .cell(0x34, '´', '¨', '{', (char) 0)
                .cell(0x35, 'º', 'ª', '\\', (char) 0)
                .cell(0x36, ',', ';')
                .cell(0x37, '.', ':')
                .cell(0x38, '-', '_');

        // ISO-only key.
        b.cell(0x64, '<', '>');

        // Grave, circumflex, acute and diaeresis are all dead keys on an es-ES host. The
        // first two share 0x2F, the last two share 0x34, which is what makes à â ä á é í ó ú
        // and ü compose instead of needing a two-key sequence the phone has no room for.
        b.dead(0x2F, LayoutCell.LEVEL_BASE, '`')
                .dead(0x2F, LayoutCell.LEVEL_SHIFT, '^')
                .dead(0x34, LayoutCell.LEVEL_BASE, '´')
                .dead(0x34, LayoutCell.LEVEL_SHIFT, '¨');

        return b.build();
    }
}
