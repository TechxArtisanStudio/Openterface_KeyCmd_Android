package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * Belgian table. Same letter block as French AZERTY ({@code q a z w m} moved), but the number
 * row keeps the Belgian order: symbols on the base level and digits behind Shift, which is the
 * opposite of French and US.
 *
 * <p>{@code @ # { } [ ]} and the braces are AltGr characters, mostly on positions outside the
 * phone frame, so they are folded onto the letter keys along with the top-row symbols. The
 * accents are the French pair - circumflex and diaeresis on one key - so {@code é è â ê ë ï}
 * compose from those.
 *
 * <p>{@code ~} is not claimed here: which key carries it differs between Belgian Point and
 * Belgian Comma references, and a wrong position would type the wrong character on the host.
 * It goes through the OS Unicode fallback instead and is listed as a known gap.
 *
 * <p>The one position left to the manual verification matrix is 0x38, which carries
 * {@code = +} here: the Belgian bottom row is {@code , ; : } followed by a key that the
 * references disagree on.
 */
public final class LayoutTableBE {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableBE() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.BE);

        // Letters: AZERTY order. m sits on 0x33, which the phone frame does not have, so it is
        // folded onto the neighbouring l key like the other unreachable characters.
        //
        // Two folds deserve a second look, because the frame is smaller than the layout:
        //  * digits live behind Shift on the number row, so they ride on the AZERTY top row in
        //    the same order French uses (a z e r t y u i o p carry 1..0). Without the fold a
        //    Belgian user cannot type a number at all. The digit leads every list, exactly as
        //    on the French table, so the corner badge and the first popup slot agree;
        //  * `;` `:` `.` `/` sit on 0x36/0x37, which no frame draws, so they fold onto the
        //    comma key exactly as the French table does.
        b.cell(0x04, 'q', 'Q', "@", "@")
                .cell(0x05, 'b', 'B', "&", "&")
                .cell(0x06, 'c', 'C', "'", "'")
                .cell(0x07, 'd', 'D', "(", "(")
                .cell(0x08, 'e', 'E', '€', (char) 0, "3,é", "3")
                .cell(0x09, 'f', 'F', "§", "§")
                .cell(0x0A, 'g', 'G', ";", ";")
                .cell(0x0B, 'h', 'H', "!", "!")
                .cell(0x0C, 'i', 'I', "8", "8")
                .cell(0x0D, 'j', 'J', ":", ":")
                // `k` hosts the dead-key pair at 0x2F: `^` on the base level and `¨` behind
                // Shift. That position has no cap on any frame, so both accents have to ride
                // here or they are unreachable. Picking one commits it with a space.
                .cell(0x0E, 'k', 'K', "),^,¨", ")")
                .cell(0x0F, 'l', 'L', "°,m,M", "°")
                // The comma key carries the punctuation the frame has no cap for.
                .cell(0x10, ',', '?', "-,_,.,/", "-")
                // `n` hosts the µ/£/`/´ key at 0x31, `o` the $/* key at 0x30, `u` the ù from 0x34.
                .cell(0x11, 'n', 'N', "£,`,´", "£")
                .cell(0x12, 'o', 'O', "9,$,*", "9")
                .cell(0x13, 'p', 'P', "0", "0")
                .cell(0x14, 'a', 'A', "1,%,²", "1")
                .cell(0x15, 'r', 'R', "4,³", "4")
                .cell(0x16, 's', 'S', "#,[", "#")
                .cell(0x17, 't', 'T', "5,],{", "5")
                .cell(0x18, 'u', 'U', "7,<,},ù", "7")
                .cell(0x19, 'v', 'V', ">,|", ">")
                .cell(0x1A, 'z', 'Z', "2,\\", "2")
                .cell(0x1B, 'x', 'X', "\"", "\"")
                .cell(0x1C, 'y', 'Y', "6", "6")
                .cell(0x1D, 'w', 'W', "µ", "µ");

        // Number row: symbols unshifted, digits with Shift - the Belgian order, the opposite of
        // US. Putting the digits on the base level would type "1" where a Belgian host expects
        // "&", so the two levels must not be swapped here.
        b.cell(0x1E, '&', '1', '|', (char) 0)
                .cell(0x1F, 'é', '2', '@', (char) 0)
                .cell(0x20, '"', '3', '#', (char) 0)
                .cell(0x21, '\'', '4')
                .cell(0x22, '(', '5')
                .cell(0x23, '§', '6')
                .cell(0x24, 'è', '7')
                .cell(0x25, '!', '8')
                .cell(0x26, 'ç', '9', '{', (char) 0)
                .cell(0x27, 'à', '0', '}', (char) 0);

        // Symbol row.
        b.cell(0x2D, ')', '°')
                .cell(0x2E, '-', '_')
                .cell(0x2F, '^', '¨', '[', (char) 0)
                // The $ key carries * behind Shift; £ lives on the µ key, as the Windows
                // on-screen keyboard shows and the phone frame already sends.
                .cell(0x30, '$', '*', ']', (char) 0)
                // µ / £ / ` - the three levels the frame sends and the host confirms.
                .cell(0x31, 'µ', '£', '`', (char) 0)
                .cell(0x33, 'm', 'M')
                .cell(0x34, 'ù', '%', '´', (char) 0)
                .cell(0x35, '²', '³')
                .cell(0x36, ';', '.')
                .cell(0x37, ':', '/')
                .cell(0x38, '=', '+');

        // ISO-only key.
        b.cell(0x64, '<', '>', '\\', (char) 0);

        b.dead(0x2F, LayoutCell.LEVEL_BASE, '^')
                .dead(0x2F, LayoutCell.LEVEL_SHIFT, '¨');

        return b.build();
    }
}
