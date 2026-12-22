package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * French (AZERTY) table, the reference implementation for everything the four-level model can
 * express: a rearranged letter block, an AltGr layer that holds most of the symbols, and four
 * dead keys.
 *
 * <p>The physical positions stay in HID terms, so the table reads as "what a fr-FR host
 * produces at usage 0x14": {@code a}, not {@code q}. Getting that backwards is the bug that
 * used to make a French user press {@code z} and receive {@code w}.
 *
 * <p>The {@code alternates} strings are the phone frame's folded layout: the portrait keyboard
 * has no number row and only three punctuation positions, so digits and the AltGr symbols live
 * on the letter keys. The folded digit always leads the list, then the accented forms, so the
 * visible slots follow one rule from key to key. Anything not written out is still appended
 * by {@link KeyCapModel} from the dead-key declarations below, which means the handwritten
 * tokens only decide the order - never whether a character is reachable.
 */
public final class LayoutTableFR {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableFR() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.FR);

        // Letters. AZERTY moves a/q, z/w and m/; around; the rest keeps its ANSI position.
        // One rule orders every candidate list here: the folded digit first, because the phone
        // frame has no number row and the corner hint already promises it, then the accents with
        // the ones French actually uses ahead of the borrowed ones (hold `a` for 1 à â ä ã).
        // KeyCapModel still appends whatever else the key can produce, so these tokens only
        // decide the order - every reachable character stays reachable without being listed.
        b.cell(0x04, 'q', 'Q', "@", "@")
                .cell(0x05, 'b', 'B', ";,.", ";")
                .cell(0x06, 'c', 'C', "ç,'", "'")
                .cell(0x07, 'd', 'D', "¤", "¤")
                .cell(0x08, 'e', 'E', '€', (char) 0, "3,é,è,ê,ë", "3")
                .cell(0x09, 'f', 'F', "{", "{")
                .cell(0x0A, 'g', 'G', "[", "[")
                .cell(0x0B, 'h', 'H', "|", "|")
                .cell(0x0C, 'i', 'I', "8,î,ï", "8")
                .cell(0x0D, 'j', 'J', "\\", "\\")
                // `k` shows the circumflex, and it carries both accents of the dead key at 0x2F:
                // that position has no cap on any phone frame, so `¨` (its Shift level) would
                // otherwise be unreachable. Picking it commits the accent with a space, exactly
                // like `^`, so a lone diaeresis is still one long press away.
                .cell(0x0E, 'k', 'K', "^,¨,~", "^")
                // An AZERTY keyboard has ten home-row keys (q…m); the phone frame only has the
                // nine ANSI ones before Backspace, so `m` - which a fr-FR host produces at 0x33 -
                // has no cap of its own. It leads the l candidates so it is one short slide away
                // instead of the last slot. `M` rides along for the same reason: the centre cell
                // derives from the label `l`, so without it the capital would only be reachable
                // by locking Shift first.
                .cell(0x0F, 'l', 'L', "m,M,],µ", "]")
                // The comma key keeps only what the other caps cannot hold: the underscore `_`,
                // the minus `-`, the brackets `( )` and `%` - five tokens, one screen row.
                // Everything else the phone frame has no cap for is folded onto a neighbour:
                // `;` `.` ride on b, `:` `/` on v, the ISO `<` `>` and the double quote on x,
                // `&` on z, `°` on r, `²` on t, `¤` on d, `µ` on l, `~` on k, and the `=` `+` pair
                // with `$` `£` `}` and the grave symbol on the `!` cap. Twenty-seven caps, no
                // hidden tail.
                .cell(0x10, ',', '?', "_,-,(,),%", "_")
                .cell(0x11, 'n', 'N', "!,ñ", "!")
                .cell(0x12, 'o', 'O', "9,ô,ö", "9")
                .cell(0x13, 'p', 'P', "0", "0")
                .cell(0x14, 'a', 'A', "1,à,â,ä,ã", "1")
                .cell(0x15, 'r', 'R', "4,°", "4")
                .cell(0x16, 's', 'S', "#", "#")
                .cell(0x17, 't', 'T', "5,²", "5")
                .cell(0x18, 'u', 'U', "7,ù,û,ü", "7")
                .cell(0x19, 'v', 'V', ":,/", ":")
                .cell(0x1A, 'z', 'Z', "2,&", "2")
                .cell(0x1B, 'x', 'X', "\",<,>", "\"")
                .cell(0x1C, 'y', 'Y', "6,ÿ", "6")
                .cell(0x1D, 'w', 'W', "*", "*");

        // Number row. The base level is the symbol, Shift gives the digit - the opposite of ANSI.
        b.cell(0x1E, '&', '1')
                .cell(0x1F, 'é', '2', '~', (char) 0)
                .cell(0x20, '"', '3', '#', (char) 0)
                .cell(0x21, '\'', '4', '{', (char) 0)
                .cell(0x22, '(', '5', '[', (char) 0)
                .cell(0x23, '-', '6', '|', (char) 0)
                .cell(0x24, 'è', '7', '`', (char) 0)
                .cell(0x25, '_', '8', '\\', (char) 0)
                .cell(0x26, 'ç', '9', '^', (char) 0)
                .cell(0x27, 'à', '0', '@', (char) 0);

        // Symbol row.
        b.cell(0x2D, ')', '°', ']', (char) 0)
                .cell(0x2E, '=', '+', '}', (char) 0)
                .cell(0x2F, '^', '¨')
                .cell(0x30, '$', '£', '¤', (char) 0)
                // The *µ key sits at 0x32, not at 0x31 - a fr-FR host answers 0x32
                // with *, and so does the phone frame, as confirmed on a real target.
                .cell(0x32, '*', 'µ')
                .cell(0x33, 'm', 'M')
                .cell(0x34, 'ù', '%')
                .cell(0x35, '²', (char) 0)
                .cell(0x36, ';', '.')
                .cell(0x37, ':', '/')
                // The remaining no-cap symbols: `$` `£` and `¤` live on the `$` key, the `=` `+`
                // pair and `}` on the `=` key, and the grave symbol on AltGr+7. None of them has
                // a phone cap, so they fold here; `¤` rides on d instead to keep this grid at six.
                .cell(0x38, '!', '§', "$,£,=,+,},`", "§");

        // ISO-only key. Absent from the phone frames, still sendable from the text pipeline.
        b.cell(0x64, '<', '>');

        // Dead keys: circumflex and diaeresis share one physical key, tilde and grave sit on
        // their AltGr levels. Everything accented in this table is reachable through them.
        b.dead(0x2F, LayoutCell.LEVEL_BASE, '^')
                .dead(0x2F, LayoutCell.LEVEL_SHIFT, '¨')
                .dead(0x1F, LayoutCell.LEVEL_ALTGR, '~')
                .dead(0x24, LayoutCell.LEVEL_ALTGR, '`');

        return b.build();
    }
}
