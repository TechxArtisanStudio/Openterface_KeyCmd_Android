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
 * <p>Only positions inside the phone frame get a cap; the rest are folded onto the letters so a
 * touch user can still reach {@code € # [ ] { } \}.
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

        // Letters stay on their ANSI positions; the folded candidates carry everything that
        // only exists on the number row or on a position the frame does not have.
        b.cell(0x04, 'a', 'A', "à,°", "à")
                .cell(0x05, 'b', 'B', ">", ">")
                .cell(0x06, 'c', 'C', "*", "*")
                .cell(0x07, 'd', 'D', "ì,^", "ì")
                .cell(0x08, 'e', 'E', '€', (char) 0, "£", "£")
                .cell(0x09, 'f', 'F', "è,é", "è")
                .cell(0x0A, 'g', 'G', "ù,§", "ù")
                .cell(0x0B, 'h', 'H', "'", "'")
                .cell(0x0C, 'i', 'I', "(", "(")
                .cell(0x0D, 'j', 'J', "?", "?")
                .cell(0x0E, 'k', 'K', "[,{", "[")
                .cell(0x0F, 'l', 'L', "],}", "]")
                .cell(0x10, 'm', 'M', "#", "#")
                .cell(0x11, 'n', 'N', "@", "@")
                .cell(0x12, 'o', 'O', ")", ")")
                .cell(0x13, 'p', 'P', "=", "=")
                .cell(0x14, 'q', 'Q', "!", "!")
                .cell(0x15, 'r', 'R', "$", "$")
                .cell(0x16, 's', 'S', "ò,ç", "ò")
                .cell(0x17, 't', 'T', "%", "%")
                .cell(0x18, 'u', 'U', "/", "/")
                .cell(0x19, 'v', 'V', "<", "<")
                .cell(0x1A, 'w', 'W', "\"", "\"")
                .cell(0x1B, 'x', 'X', "+", "+")
                .cell(0x1C, 'y', 'Y', "&", "&")
                .cell(0x1D, 'z', 'Z', "\\,|", "\\");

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
