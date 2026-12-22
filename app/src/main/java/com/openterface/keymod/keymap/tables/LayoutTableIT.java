package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Italian (it-IT) table.
 *
 * <p>The letter block is plain QWERTY, and the accented vowels Italian actually types
 * ({@code à è é ì ò ù}) each own a whole position rather than a dead key, so this table declares
 * no dead keys at all. Round brackets moved to AltGr because the symbol row is taken over by the
 * accents, which is why {@code [ { ] }} need the AltGr level.
 *
 * <p>The {@code alternates} fold every key's own layers together: the number row rides in pairs
 * on {@code q..p} ({@code 1 !}, {@code 2 "}, {@code 3 £} ... {@code 0 =}), while the accented
 * vowels are derived onto their plain vowel keys by {@code KeyCapModel} from the table itself
 * rather than declared a second time on an unrelated letter. The remaining punctuation is spread
 * over the letter keys that are left.
 */
public final class LayoutTableIT {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableIT() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.IT);

        // Letters stay on their ANSI positions; the folded candidates carry each key's own
        // number-row pair plus the punctuation that has no position on the phone frame. The
        // accented vowels (à è é ì ò ù ç) are not repeated here: they already derive onto
        // a/c/e/i/o/u from the table's own symbol-row cells.
        b.cell(0x04, 'a', 'A', "°,#", "°")
                .cell(0x05, 'b', 'B', "^", "^")
                .cell(0x06, 'c', 'C', "@", "@")
                .cell(0x07, 'd', 'D', "|", "|")
                .cell(0x08, 'e', 'E', '€', (char) 0, "3,£", "3")
                .cell(0x09, 'f', 'F', "[", "[")
                .cell(0x0A, 'g', 'G', "]", "]")
                .cell(0x0B, 'h', 'H', "{", "{")
                .cell(0x0C, 'i', 'I', "8,(", "8")
                .cell(0x0D, 'j', 'J', "}", "}")
                .cell(0x0E, 'k', 'K', ";,:", ";")
                .cell(0x0F, 'l', 'L', "',?", "'")
                .cell(0x10, 'm', 'M', (char) 0, (char) 0, new String[]{",", "<"}, ",")
                .cell(0x11, 'n', 'N', ".,>", ".")
                .cell(0x12, 'o', 'O', "9,)", "9")
                .cell(0x13, 'p', 'P', "0,=", "0")
                .cell(0x14, 'q', 'Q', "1,!", "1")
                .cell(0x15, 'r', 'R', "4,$", "4")
                .cell(0x16, 's', 'S', "\\", "\\")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,/", "7")
                .cell(0x19, 'v', 'V', "+", "+")
                .cell(0x1A, 'w', 'W', "2,\"", "2")
                .cell(0x1B, 'x', 'X', "*", "*")
                .cell(0x1C, 'y', 'Y', "6,&", "6")
                .cell(0x1D, 'z', 'Z', "§", "§");

        // Number row.
        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '"')
                .cell(0x20, '3', '£')
                .cell(0x21, '4', '$')
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '&')
                .cell(0x24, '7', '/')
                .cell(0x25, '8', '(')
                .cell(0x26, '9', ')')
                .cell(0x27, '0', '=');

        // Symbol row: accents instead of brackets, so brackets move to AltGr. The accented
        // vowels sit on the three positions left of Enter, which on an ISO board are 0x32
        // (ù §), 0x33 (ò ç @) and 0x34 (à ° #). 0x31 is not part of the Italian board.
        b.cell(0x2D, '\'', '?')
                .cell(0x2E, 'ì', '^')
                .cell(0x2F, 'è', 'é', '[', '{')
                .cell(0x30, '+', '*', ']', '}')
                .cell(0x32, 'ù', '§')
                .cell(0x33, 'ò', 'ç', '@', (char) 0)
                .cell(0x34, 'à', '°', '#', (char) 0)
                .cell(0x35, '\\', '|')
                .cell(0x36, ',', ';')
                .cell(0x37, '.', ':')
                .cell(0x38, '-', '_');

        // ISO-only key.
        b.cell(0x64, '<', '>');

        return b.build();
    }
}
