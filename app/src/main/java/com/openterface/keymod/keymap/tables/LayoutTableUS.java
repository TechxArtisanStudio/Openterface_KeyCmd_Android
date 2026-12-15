package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * US (ANSI) keyboard table.
 *
 * <p>Positions are HID usage ids, so this file reads the same way as the USB HID spec:
 * {@code 0x04..0x1D} letters, {@code 0x1E..0x27} number row, {@code 0x2D..0x38} symbols.
 * The ISO-only key {@code 0x64} is intentionally absent - the US frame has no such key.
 *
 * <p>The {@code alternates} strings are the phone frame's convenience candidates: they fold the
 * number row onto {@code q..i} and spread the symbol row across the letters, which is why they
 * live here rather than in the XML. The frame XML no longer carries any character data.
 */
public final class LayoutTableUS {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableUS() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.US);

        // A US keyboard has no AltGr layer, so a candidate can only be a character the table
        // itself can type: the digits folded onto q..i and the symbol row spread over the
        // letters. Currency symbols have no stroke behind them on this layout, so they are not
        // offered here - they go through the OS Unicode fallback like any other unmapped
        // character.
        b.cell(0x04, 'a', 'A', "@", "@")
                .cell(0x05, 'b', 'B', "-", "-")
                .cell(0x06, 'c', 'C', ";,~", ";")
                .cell(0x07, 'd', 'D', "$", "$")
                .cell(0x08, 'e', 'E', "3", "3")
                .cell(0x09, 'f', 'F', "%", "%")
                .cell(0x0A, 'g', 'G', "^", "^")
                .cell(0x0B, 'h', 'H', "&,,{,}", "&")
                .cell(0x0C, 'i', 'I', "8", "8")
                .cell(0x0D, 'j', 'J', "*,,<,>", "*")
                .cell(0x0E, 'k', 'K', ",,(,)", "(")
                .cell(0x0F, 'l', 'L', ",,[,]", "[")
                .cell(0x10, 'm', 'M', "+,_", "+")
                .cell(0x11, 'n', 'N', "\",'", "\"")
                .cell(0x12, 'o', 'O', (char) 0, (char) 0, new String[]{"9", ","}, "9")
                .cell(0x13, 'p', 'P', (char) 0, (char) 0, new String[]{"0", "."}, "0")
                .cell(0x14, 'q', 'Q', "1", "1")
                .cell(0x15, 'r', 'R', "4", "4")
                .cell(0x16, 's', 'S', "#", "#")
                .cell(0x17, 't', 'T', "5", "5")
                .cell(0x18, 'u', 'U', "7", "7")
                .cell(0x19, 'v', 'V', ":,`", "`")
                .cell(0x1A, 'w', 'W', "2", "2")
                .cell(0x1B, 'x', 'X', "=,?", "?")
                .cell(0x1C, 'y', 'Y', "6", "6")
                .cell(0x1D, 'z', 'Z', "!", "!");

        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '@')
                .cell(0x20, '3', '#')
                .cell(0x21, '4', '$')
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '^')
                .cell(0x24, '7', '&')
                .cell(0x25, '8', '*')
                .cell(0x26, '9', '(')
                .cell(0x27, '0', ')');

        b.cell(0x2D, '-', '_')
                .cell(0x2E, '=', '+')
                .cell(0x2F, '[', '{')
                .cell(0x30, ']', '}')
                .cell(0x31, '\\', '|')
                .cell(0x33, ';', ':')
                .cell(0x34, '\'', '"')
                .cell(0x35, '`', '~')
                .cell(0x36, ',', '<')
                .cell(0x37, '.', '>')
                .cell(0x38, '/', '?', "\\,|", "\\");

        return b.build();
    }
}
