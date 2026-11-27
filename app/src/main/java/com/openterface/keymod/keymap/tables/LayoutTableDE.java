package com.openterface.keymod.keymap.tables;

import androidx.annotation.NonNull;

import com.openterface.keymod.keymap.LayoutCell;
import com.openterface.keymod.keymap.LayoutId;
import com.openterface.keymod.keymap.LayoutTable;

/**
 * German (de-DE) table, a QWERTZ layout.
 *
 * <p>Three things move compared with US: {@code y} and {@code z} swap positions, the umlauts
 * take over the three keys right of {@code p} and {@code l}, and the punctuation row shifts by
 * one so {@code ß} sits on 0x2D. The two dead keys on 0x2E ({@code ´} and {@code `}) are what
 * make {@code é à} reachable; {@code ä ö ü} are printed directly.
 *
 * <p>Everything that only lives on the number row, on the AltGr layer of a position outside the
 * phone frame, or on the ISO key is folded onto the letter keys, because the frame has no such
 * positions. That is the only place those characters can come from on a touch device. The
 * digits themselves follow the French rule: each one leads the candidate list of the letter
 * below it, so {@code q} offers {@code 1} before {@code !}.
 *
 * <p>The symbol each digit shares its physical key with follows it, so the two levels stay
 * together: {@code q} carries {@code 1 !}, {@code p} carries {@code 0 =}. The umlauts sit on
 * their own vowels ({@code a ä}, {@code o ö}, {@code u ü}) rather than on whichever key had room,
 * and the punctuation the frame lacks ({@code , . ; :}, plus {@code ²}) is folded onto the key
 * that can still show it. No character is offered from two different keys.
 */
public final class LayoutTableDE {

    private static final LayoutTable INSTANCE = build();

    private LayoutTableDE() {
    }

    @NonNull
    public static LayoutTable table() {
        return INSTANCE;
    }

    private static LayoutTable build() {
        LayoutTable.Builder b = LayoutTable.builder(LayoutId.DE);

        // Letters. 0x1C types z, 0x1D types y. The digit that sits above each of the first-row
        // letters on a real QWERTZ deck leads its candidate list, so the frame's missing number
        // row is one short slide away instead of a trip to the symbol page.
        b.cell(0x04, 'a', 'A', "ä,Ä", "ä")
                .cell(0x05, 'b', 'B', "|", "|")
                .cell(0x06, 'c', 'C', "<", "<")
                .cell(0x07, 'd', 'D', "´,`", "´")
                .cell(0x08, 'e', 'E', '€', (char) 0, "3,§,³", "3")
                .cell(0x09, 'f', 'F', "+", "+")
                .cell(0x0A, 'g', 'G', "*", "*")
                .cell(0x0B, 'h', 'H', "#", "#")
                .cell(0x0C, 'i', 'I', "8,(,[", "8")
                .cell(0x0D, 'j', 'J', "'", "'")
                .cell(0x0E, 'k', 'K', "^", "^")
                .cell(0x0F, 'l', 'L', "°", "°")
                .cell(0x10, 'm', 'M', 'µ', (char) 0)
                .cell(0x11, 'n', 'N', "~", "~")
                .cell(0x12, 'o', 'O', "9,),],ö,Ö", "9")
                .cell(0x13, 'p', 'P', "0,=,}", "0")
                .cell(0x14, 'q', 'Q', '@', (char) 0, "1,!", "1")
                .cell(0x15, 'r', 'R', "4,$", "4")
                .cell(0x16, 's', 'S', "ß,?", "ß")
                .cell(0x17, 't', 'T', "5,%", "5")
                .cell(0x18, 'u', 'U', "7,/,{,ü,Ü", "7")
                .cell(0x19, 'v', 'V', ">", ">")
                .cell(0x1A, 'w', 'W', "2,\",²", "2")
                .cell(0x1B, 'x', 'X', "\\", "\\")
                .cell(0x1C, 'z', 'Z', "6,&", "6")
                .cell(0x1D, 'y', 'Y');

        // Number row. Digits stay on the base level; AltGr adds the superscripts.
        b.cell(0x1E, '1', '!')
                .cell(0x1F, '2', '"', '²', (char) 0)
                .cell(0x20, '3', '§', '³', (char) 0)
                .cell(0x21, '4', '$')
                .cell(0x22, '5', '%')
                .cell(0x23, '6', '&')
                .cell(0x24, '7', '/', '{', (char) 0)
                .cell(0x25, '8', '(', '[', (char) 0)
                .cell(0x26, '9', ')', ']', (char) 0)
                .cell(0x27, '0', '=', '}', (char) 0);

        // Symbol row: ß, the two dead accents and the circumflex key.
        b.cell(0x2D, 'ß', '?', '\\', (char) 0)
                .cell(0x2E, '´', '`')
                .cell(0x2F, 'ü', 'Ü')
                .cell(0x30, '+', '*', '~', (char) 0)
                .cell(0x31, '#', '\'')
                .cell(0x33, 'ö', 'Ö')
                .cell(0x34, 'ä', 'Ä')
                .cell(0x35, '^', '°')
                .cell(0x36, ',', ';')
                .cell(0x37, '.', ':')
                .cell(0x38, '-', '_', (char) 0, (char) 0,
                        new String[] {".", ",", "_", ":", ";"}, ".");

        // ISO-only key.
        b.cell(0x64, '<', '>', '|', (char) 0);

        // The acute, the grave and the circumflex - all three are dead keys on a German host,
        // so a lone accent is committed with Space instead of being left pending for the next
        // letter. Declaring the circumflex also makes â ê î ô û reachable.
        b.dead(0x2E, LayoutCell.LEVEL_BASE, '´')
                .dead(0x2E, LayoutCell.LEVEL_SHIFT, '`')
                .dead(0x35, LayoutCell.LEVEL_BASE, '^');

        return b.build();
    }
}
