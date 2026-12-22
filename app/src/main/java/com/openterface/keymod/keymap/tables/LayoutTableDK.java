package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Danish (da-DK) table.
 *
 * <p>QWERTY plus the three letters Danish adds - {@code å} on 0x2F, {@code æ} and {@code ø} on
 * 0x33 and 0x34 - while {@code +} and the two accents take the rest of the punctuation row. Four
 * dead keys, two per key: acute and grave on 0x2E, diaeresis and circumflex on 0x30. Those are
 * what make {@code ä ö} (which Danish keyboards do not print) and {@code á à â} reachable.
 *
 * <p>Braces, brackets, dollar, euro and the bar are AltGr characters on positions the phone
 * frame does not have, so they are folded onto the letter keys.
 *
 * <p>The {@code alternates} fold each key's own layers together: the number row rides with its
 * base, Shift and AltGr characters on {@code q..p} ({@code 1 !}, {@code 2 " @}, {@code 3 # £}
 * ... {@code 0 = }}), the Danish letters stay on {@code a/s/d}, {@code µ} stays on {@code m}'s
 * AltGr level, and {@code ñ/Ñ} derive onto {@code n} through the tilde dead key.
 */
public final class LayoutTableDK {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableDK() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.DK);

        // Letters keep their ANSI positions; the three Danish letters live on the symbol row.
        // Each top-row key folds its own number-row layers: q=1!, w=2"@, e=3#£, t=5%€ etc.
        // m keeps µ on its AltGr level (derived automatically) and n leaves ñ/Ñ to the
        // tilde dead key; the remaining punctuation is spread over the other letters.
        b.cell(0x04, 'a', 'A', "å,Å", "å")
                .cell(0x05, 'b', 'B', "\\", "\\")
                .cell(0x06, 'c', 'C', "|", "|")
                .cell(0x07, 'd', 'D', "ø,Ø", "ø")
                .cell(0x08, 'e', 'E', "3,#,£", "3")
                .cell(0x09, 'f', 'F', "½,§", "½")
                .cell(0x0A, 'g', 'G', "+", "+")
                .cell(0x0B, 'h', 'H', "'", "'")
                .cell(0x0C, 'i', 'I', "8,(,[", "8")
                .cell(0x0D, 'j', 'J', "*", "*")
                .cell(0x0E, 'k', 'K', (char) 0, (char) 0, new String[]{",", ";"}, ",")
                .cell(0x0F, 'l', 'L', "?", "?")
                .cell(0x10, 'm', 'M', 'µ', (char) 0)
                .cell(0x11, 'n', 'N')
                .cell(0x12, 'o', 'O', "9,),]", "9")
                .cell(0x13, 'p', 'P', "0,=,}", "0")
                .cell(0x14, 'q', 'Q', "1,!", "1")
                .cell(0x15, 'r', 'R', "4,¤,$", "4")
                .cell(0x16, 's', 'S', "æ,Æ", "æ")
                .cell(0x17, 't', 'T', "5,%,€", "5")
                .cell(0x18, 'u', 'U', "7,/,{", "7")
                .cell(0x19, 'v', 'V', "<", "<")
                .cell(0x1A, 'w', 'W', "2,\",@", "2")
                .cell(0x1B, 'x', 'X', ">", ">")
                .cell(0x1C, 'y', 'Y', "6,&", "6")
                .cell(0x1D, 'z', 'Z', ".,:", ".");

        // Number row: @ £ $ € and the brace pair sit on AltGr.
        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '"', '@', (char) 0)
                .cell(0x20, '3', '#', '£', (char) 0)
                .cell(0x21, '4', '¤', '$', (char) 0)
                .cell(0x22, '5', '%', '€', (char) 0)
                .cell(0x23, '6', '&')
                .cell(0x24, '7', '/', '{', (char) 0)
                .cell(0x25, '8', '(', '[', (char) 0)
                .cell(0x26, '9', ')', ']', (char) 0)
                .cell(0x27, '0', '=', '}', (char) 0);

        // Symbol row: plus, the four dead accents, and the three Danish letters.
        b.cell(0x2D, '+', '?')
                .cell(0x2E, '´', '`', '|', (char) 0)
                .cell(0x2F, 'å', 'Å')
                .cell(0x30, '¨', '^', '~', (char) 0)
                .cell(0x31, '\'', '*')
                .cell(0x33, 'æ', 'Æ')
                .cell(0x34, 'ø', 'Ø')
                .cell(0x35, '½', '§')
                .cell(0x36, ',', ';')
                .cell(0x37, '.', ':')
                .cell(0x38, '-', '_');

        // ISO-only key.
        b.cell(0x64, '<', '>', '\\', (char) 0);

        // Four dead keys plus the tilde behind AltGr: a Danish host treats every one of them as
        // a pending accent, so a lone symbol is committed with Space rather than left hanging.
        b.dead(0x2E, LayoutCell.LEVEL_BASE, '´')
                .dead(0x2E, LayoutCell.LEVEL_SHIFT, '`')
                .dead(0x30, LayoutCell.LEVEL_BASE, '¨')
                .dead(0x30, LayoutCell.LEVEL_SHIFT, '^')
                .dead(0x30, LayoutCell.LEVEL_ALTGR, '~');

        return b.build();
    }
}
