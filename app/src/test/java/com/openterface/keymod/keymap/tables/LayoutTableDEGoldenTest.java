package com.openterface.keymod.keymap.tables;

import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertResolves;
import static com.openterface.keymod.keymap.tables.LayoutGoldenSupport.assertStrokes;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.openterface.keymod.keyboard.Modifier;
import com.openterface.keymod.keymap.KeyCapModel;
import com.openterface.keymod.keymap.KeyStroke;
import com.openterface.keymod.keymap.LayoutTable;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Golden values for the German table. The two things a user notices first are asserted here:
 * {@code z} and {@code y} are swapped, and everything a US keyboard prints in plain sight
 * ({@code @ \ { } [ ] ~}) is an AltGr character.
 */
public class LayoutTableDEGoldenTest {

    /**
     * The character keys the no-GUI phone frames actually show: the ANSI letter block plus the
     * bottom-right key. The number row and 0x36/0x37 are not on any of those frames.
     */
    private static final int[] FRAME_HIDS = {
            0x14, 0x1A, 0x08, 0x15, 0x17, 0x1C, 0x18, 0x0C, 0x12, 0x13,
            0x04, 0x16, 0x07, 0x09, 0x0A, 0x0B, 0x0D, 0x0E, 0x0F,
            0x1D, 0x1B, 0x06, 0x19, 0x05, 0x11, 0x10,
            0x38
    };

    /** Mirrors {@code CustomKeyboardView.alternatesFor}: the model's own candidate limit. */
    private static final int MAX_POPUP_TOKENS = KeyCapModel.MAX_CANDIDATES;

    private final LayoutTable de = LayoutTableDE.table();

    @Test
    public void qwertzSwapsYAndZ() {
        assertStrokes(de, 'z', new KeyStroke(0, 0x1C));
        assertStrokes(de, 'y', new KeyStroke(0, 0x1D));
        assertStrokes(de, 'Z', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x1C));
    }

    @Test
    public void umlautsAndSharpSMoveNoFurther() {
        assertStrokes(de, 'ä', new KeyStroke(0, 0x34));
        assertStrokes(de, 'Ä', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x34));
        assertStrokes(de, 'ö', new KeyStroke(0, 0x33));
        assertStrokes(de, 'ü', new KeyStroke(0, 0x2F));
        assertStrokes(de, 'ß', new KeyStroke(0, 0x2D));
        assertStrokes(de, '?', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2D));
    }

    @Test
    public void altGrCarriesWhatAUsKeyboardPrintsPlainly() {
        assertStrokes(de, '@', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x14));
        assertStrokes(de, '€', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x08));
        assertStrokes(de, 'µ', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x10));
        assertStrokes(de, '\\', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x2D));
        assertStrokes(de, '|', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x64));
        assertStrokes(de, '[', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x25));
        assertStrokes(de, ']', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x26));
        assertStrokes(de, '{', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x24));
        assertStrokes(de, '}', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x27));
        assertStrokes(de, '~', new KeyStroke(Modifier.RIGHT_ALT.mask, 0x30));
    }

    @Test
    public void theCircumflexIsADeadKeyLikeOnAGermanHost() {
        // A German keyboard arms the accent instead of typing it, so the table must send the
        // dead key followed by Space - not a bare keystroke that would leave the host pending.
        assertStrokes(de, '^', new KeyStroke(0, 0x35),
                new KeyStroke(0, LayoutTable.HID_SPACE));
        assertStrokes(de, 'â', new KeyStroke(0, 0x35), new KeyStroke(0, 0x04));
        assertStrokes(de, 'Â', new KeyStroke(0, 0x35),
                new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x04));
        assertStrokes(de, 'é', new KeyStroke(0, 0x2E), new KeyStroke(0, 0x08));
        assertStrokes(de, 'à', new KeyStroke(Modifier.LEFT_SHIFT.mask, 0x2E),
                new KeyStroke(0, 0x04));
    }

    @Test
    public void theCharactersTheManualMatrixChecks() {
        assertResolves(de, "ßäöüÄÖÜ€@\\{}[]~|^°§µ€");
        assertResolves(de, "!\"#$%&'()*+,-./0123456789:;<=>?`");
        assertResolves(de, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ");
    }

    @Test
    public void umlautsLiveOnTheirVowels() {
        assertTrue(visibleCandidates(0x04).contains("ä"));
        assertFalse("a must not steal ü from u", visibleCandidates(0x04).contains("ü"));
        assertTrue("o offers its own umlaut", visibleCandidates(0x12).contains("ö"));
        assertTrue("u offers its own umlaut", visibleCandidates(0x18).contains("ü"));
        assertFalse("u must not carry ö", visibleCandidates(0x18).contains("ö"));
        assertTrue("s carries ß", visibleCandidates(0x16).contains("ß"));
        assertTrue("d carries the acute dead key", visibleCandidates(0x07).contains("´"));
        assertTrue("d carries the grave dead key", visibleCandidates(0x07).contains("`"));
    }

    @Test
    public void phoneFrameCandidatesAreUniqueAndSendable() {
        Map<String, Integer> seen = new HashMap<>();
        StringBuilder duplicates = new StringBuilder();
        for (int hid : FRAME_HIDS) {
            for (String token : visibleCandidates(hid)) {
                assertNotNull("0x" + Integer.toHexString(hid) + " offers an unsendable " + token,
                        de.resolve(token.charAt(0)));
                Integer previous = seen.put(token, hid);
                if (previous != null) {
                    duplicates.append(token).append("@0x")
                            .append(Integer.toHexString(previous)).append(",0x")
                            .append(Integer.toHexString(hid)).append(' ');
                }
            }
        }
        assertEquals("characters offered twice on the phone frame", "", duplicates.toString());
    }

    @Test
    public void thePhoneFrameTypesCommaPeriodSemicolonColonAndSquared() {
        StringBuilder reached = new StringBuilder();
        for (String token : visibleCandidatesOfTheWholeFrame()) {
            reached.append(token);
        }
        String all = reached.toString();
        for (char wanted : new char[] {',', '.', ';', ':', '\u00B2'}) {
            assertTrue("the phone frame cannot long-press '" + wanted + "'",
                    all.indexOf(wanted) >= 0);
        }
    }

    private List<String> visibleCandidatesOfTheWholeFrame() {
        List<String> out = new ArrayList<>();
        for (int hid : FRAME_HIDS) {
            out.addAll(visibleCandidates(hid));
        }
        return out;
    }

    /** The long-press row as the view builds it, so the six-cell cap is part of the assertion. */
    private List<String> visibleCandidates(int hid) {
        KeyCapModel cap = KeyCapModel.forHid(de, hid);
        assertNotNull("no cap for HID 0x" + Integer.toHexString(hid), cap);
        List<String> out = new ArrayList<>();
        for (String candidate : cap.candidates) {
            if (out.size() >= MAX_POPUP_TOKENS) {
                break;
            }
            if (candidate.codePointCount(0, candidate.length()) != 1) {
                continue;
            }
            if (cap.label != null && candidate.equalsIgnoreCase(cap.label)) {
                continue;
            }
            out.add(candidate);
        }
        return out;
    }
}
