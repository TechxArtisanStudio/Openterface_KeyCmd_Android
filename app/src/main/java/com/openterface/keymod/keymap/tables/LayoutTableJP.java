package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Japanese (ja-JP) table for JIS keyboards.
 *
 * <p>The letter block is ANSI - {@code a..z} sit where a US keyboard puts them - but the
 * punctuation row is arranged differently: {@code - =} on 0x2D, {@code ^ ~} on 0x2E,
 * {@code @} and the grave accent on 0x2F, {@code [ {} on 0x30, {@code ] }} on 0x32 (the non-US
 * hash position), {@code ; +} on 0x33 and {@code : *} on 0x34. The two JIS-only usages sit
 * outside the ANSI positions: 0x89 is {@code ¥ |} (International3, at the right end of the number
 * row) and 0x87 is the {@code \ _} key right of the slash (International1). Older 106-key boards
 * print {@code \ |} on 0x89 instead of {@code ¥ |}, which is why both a yen and a backslash are
 * declared.
 *
 * <p>The digits keep {@code ! " # $ % & ' ( )} on Shift, with the parentheses one position to the
 * left of where US puts them: {@code 8} and {@code 9}, not {@code 9} and {@code 0}. Shift+0
 * carries no symbol on JIS X 6002.
 *
 * <p>Japanese punctuation is not keyboard data. {@code 、 。 ・} are what the host IME produces
 * from {@code , . /} while in kana mode, and {@code 〜 「 」 ＋ ＊ （ ）} come out of conversion,
 * so none of them is declared: sending {@code ,} is already the correct keystroke and anything
 * else would be a guess about the host's input mode. Resolving one of them returns null, which
 * the pipeline reports as unsupported rather than typing something else. The IME keys themselves
 * - katakana 0x88, henkan 0x8A, muhenkan 0x8B, eisu 0x90 - are host state rather than
 * characters, so they are not part of the character table either.
 *
 * <p>No dead keys: a JIS keyboard has none.
 *
 * <p>The {@code alternates} fold the number row in pairs onto {@code q..p} ({@code 1 !},
 * {@code 2 "} ... {@code 9 )}, {@code 0}), and spread the JIS punctuation row and the two
 * JIS-only usage characters over the remaining letter keys so every phone frame key offers at
 * least one candidate. Kana mode stays host state and is never invented here.
 */
public final class LayoutTableJP {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableJP() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.JP);

        // Letters keep their ANSI positions; the folded candidates carry each top-row key's
        // number-row pair and spread the JIS punctuation and the two JIS-only characters over
        // the remaining keys, so no frame key is left without a candidate.
        b.cell(0x04, 'a', 'A', "-,=", "-")
                .cell(0x05, 'b', 'B', "<", "<")
                .cell(0x06, 'c', 'C', (char) 0, (char) 0, new String[]{","}, ",")
                .cell(0x07, 'd', 'D', "@,`", "@")
                .cell(0x08, 'e', 'E', "3,#", "3")
                .cell(0x09, 'f', 'F', "[,{", "[")
                .cell(0x0A, 'g', 'G', "],}", "]")
                .cell(0x0B, 'h', 'H', ";,+", ";")
                .cell(0x0C, 'i', 'I', "8,(", "8")
                .cell(0x0D, 'j', 'J', ":", ":")
                .cell(0x0E, 'k', 'K', "*", "*")
                .cell(0x0F, 'l', 'L', "¥", "¥")
                .cell(0x10, 'm', 'M', ">", ">")
                .cell(0x11, 'n', 'N', ".", ".")
                .cell(0x12, 'o', 'O', "9,)", "9")
                .cell(0x13, 'p', 'P', "0", "0")
                .cell(0x14, 'q', 'Q', "1,!", "1")
                .cell(0x15, 'r', 'R', "4,$", "4")
                .cell(0x16, 's', 'S', "^,~", "^")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,'", "7")
                .cell(0x19, 'v', 'V', "|", "|")
                .cell(0x1A, 'w', 'W', "2,\"", "2")
                .cell(0x1B, 'x', 'X', "_", "_")
                .cell(0x1C, 'y', 'Y', "6,&", "6")
                .cell(0x1D, 'z', 'Z', "\\", "\\");

        // Number row. 0 has no shifted symbol on JIS, so it declares only its base level.
        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '"')
                .cell(0x20, '3', '#')
                .cell(0x21, '4', '$')
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '&')
                .cell(0x24, '7', '\'')
                .cell(0x25, '8', '(')
                .cell(0x26, '9', ')')
                .cell(0x27, '0', (char) 0);

        // JIS punctuation row.
        b.cell(0x2D, '-', '=')
                .cell(0x2E, '^', '~')
                .cell(0x2F, '@', '`')
                .cell(0x30, '[', '{')
                .cell(0x32, ']', '}')
                .cell(0x33, ';', '+')
                .cell(0x34, ':', '*')
                .cell(0x36, ',', '<')
                .cell(0x37, '.', '>')
                .cell(0x38, '/', '?');

        // JIS-only usages: yen at the top right, backslash/underscore next to the slash.
        b.cell(0x89, '¥', '|')
                .cell(0x87, '\\', '_');

        return b.build();
    }
}
