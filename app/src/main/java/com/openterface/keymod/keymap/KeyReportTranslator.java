package com.openterface.keymod.keymap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.openterface.keymod.keyboard.Modifier;

// KM Basic and KM Pro both build their keys through this one enum, so a modifier is defined
// once for both product lines; CH9329MSKBMap is only the raw CH9329 frame table.

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The toReports layer: text plus a {@link LayoutTable} becomes a {@link KeyPlan}.
 *
 * <p>Order of resolution for every character, and the reason for it:
 * <ol>
 *   <li>a key of this layout prints it - one stroke, the level's modifier byte;</li>
 *   <li>a dead key plus a base key composes it - two strokes;</li>
 *   <li>the host can type it through a Unicode sequence - see {@link UnicodeEntry};</li>
 *   <li>nothing works - the character is recorded in {@link KeyPlan#skipped()}. It is never
 *       silently replaced with a US key, because a wrong character on the host is worse
 *       than a reported gap.</li>
 * </ol>
 *
 * <p>Pure function: no {@code Context}, no transport, no sleeping, no logging.
 */
public final class KeyReportTranslator {

    /** Pause between the dead-key stroke and the base-key stroke. */
    public static final int DEAD_KEY_SETTLE_MS = 80;

    public static final int HID_ENTER = 0x28;
    public static final int HID_ESCAPE = 0x29;
    public static final int HID_BACKSPACE = 0x2A;
    public static final int HID_TAB = 0x2B;
    public static final int HID_SPACE = 0x2C;

    /**
     * One tag or one character. The tag alternative comes first so {@code <ENTER>} is a single
     * token; anything that does not match a tag falls through one UTF-16 unit at a time.
     */
    private static final Pattern TOKEN = Pattern.compile("</?[A-Za-z0-9]+>|[\\s\\S]");

    private KeyReportTranslator() {
    }

    /**
     * @param text         text plus optional {@code <TAG>} tokens
     * @param table        the layout in use; never {@code null}
     * @param os           target host, decides the Unicode fallback sequence
     * @param allowUnicode when {@code false} a character with no key mapping is reported as
     *                     skipped instead of being typed through the host's Unicode input
     */
    @NonNull
    public static KeyPlan translate(@NonNull String text,
                                    @NonNull LayoutTable table,
                                    @NonNull TargetOs os,
                                    boolean allowUnicode) {
        return translate(text, table, os, UnicodePolicy.of(allowUnicode));
    }

    /**
     * Same as {@link #translate(String, LayoutTable, TargetOs, boolean)}, but the Unicode
     * fallback is decided per code point by {@code policy} so every call site can share one
     * host-default answer instead of inventing its own boolean.
     */
    @NonNull
    public static KeyPlan translate(@NonNull String text,
                                    @NonNull LayoutTable table,
                                    @NonNull TargetOs os,
                                    @NonNull UnicodePolicy policy) {
        KeyPlan.Builder plan = KeyPlan.builder();
        int activeMods = 0;

        for (String token : tokenize(text)) {
            if (isClosingTag(token)) {
                activeMods = 0;
                continue;
            }

            Integer tagMod = modifierTokenToMask(token);
            if (tagMod != null) {
                activeMods |= tagMod;
                continue;
            }

            int delayMs = delayTokenToMillis(token);
            if (delayMs > 0) {
                plan.delay(delayMs);
                continue;
            }

            int specialHid = specialTokenToHidCode(token);
            if (specialHid > 0) {
                plan.endUnit(new KeyStroke(activeMods, specialHid));
                continue;
            }

            appendCharacters(plan, token, table, os, policy, activeMods);
        }
        return plan.build();
    }

    private static void appendCharacters(@NonNull KeyPlan.Builder plan,
                                         @NonNull String token,
                                         @NonNull LayoutTable table,
                                         @NonNull TargetOs os,
                                         @NonNull UnicodePolicy policy,
                                         int activeMods) {
        for (int ci = 0; ci < token.length(); ) {
            int codePoint = token.codePointAt(ci);
            ci += Character.charCount(codePoint);
            appendCodePoint(plan, codePoint, table, os, policy, activeMods);
        }
    }

    private static void appendCodePoint(@NonNull KeyPlan.Builder plan,
                                        int codePoint,
                                        @NonNull LayoutTable table,
                                        @NonNull TargetOs os,
                                        @NonNull UnicodePolicy policy,
                                        int activeMods) {
        if (codePoint == '\r') {
            // Text pasted from Windows carries CRLF; the LF already produced the Enter.
            return;
        }
        if (codePoint == '\n') {
            plan.endUnit(new KeyStroke(activeMods, HID_ENTER));
            return;
        }
        if (codePoint == '\t') {
            plan.endUnit(new KeyStroke(activeMods, HID_TAB));
            return;
        }
        if (codePoint == ' ') {
            plan.endUnit(new KeyStroke(activeMods, HID_SPACE));
            return;
        }

        if (codePoint <= Character.MAX_VALUE) {
            KeyStroke[] strokes = table.resolve((char) codePoint);
            if (strokes != null) {
                appendStrokes(plan, strokes, activeMods);
                return;
            }
        }

        if (codePoint <= 0x7E) {
            // Printable ASCII the layout cannot type: report it, never guess a key.
            plan.skip(codePoint, String.valueOf((char) codePoint), KeyPlan.SkipReason.NO_MAPPING);
            return;
        }
        if (!policy.allows(codePoint)) {
            plan.skip(codePoint, label(codePoint), KeyPlan.SkipReason.UNICODE_DISABLED);
            return;
        }
        UnicodeEntry.Sequence sequence = UnicodeEntry.forCodePoint(codePoint, os);
        if (sequence == null) {
            plan.skip(codePoint, label(codePoint),
                    KeyPlan.SkipReason.UNSUPPORTED_OS_SEQUENCE);
            return;
        }
        sequence.appendTo(plan);
    }

    private static void appendStrokes(@NonNull KeyPlan.Builder plan,
                                      @NonNull KeyStroke[] strokes,
                                      int activeMods) {
        if (strokes.length == 0) {
            return;
        }
        if (strokes.length == 1) {
            plan.endUnit(overrideModifiers(strokes[0], activeMods));
            return;
        }
        // Dead-key composition: the pair is one unit, with a settle pause in between so the
        // host registers the accent before the base key arrives.
        for (int i = 0; i < strokes.length - 1; i++) {
            plan.stroke(overrideModifiers(strokes[i], activeMods));
            if (i == 0) {
                plan.delay(DEAD_KEY_SETTLE_MS);
            }
        }
        plan.endUnit(overrideModifiers(strokes[strokes.length - 1], activeMods));
    }

    /**
     * A tagging modifier such as {@code <CTRL>} replaces the layout's own modifier byte for the
     * keys that follow, which is what the previous implementation did and what users expect
     * from {@code <CTRL>c}.
     */
    @NonNull
    private static KeyStroke overrideModifiers(@NonNull KeyStroke stroke, int activeMods) {
        return activeMods == 0 ? stroke : new KeyStroke(activeMods, stroke.hid);
    }

    @NonNull
    private static String label(int codePoint) {
        return new String(Character.toChars(codePoint));
    }

    /** Splits text into tags and single characters. */
    @NonNull
    public static List<String> tokenize(@NonNull String text) {
        Matcher matcher = TOKEN.matcher(text);
        List<String> tokens = new ArrayList<>();
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        return tokens;
    }

    private static boolean isClosingTag(@NonNull String token) {
        return token.length() > 2 && token.startsWith("</") && token.endsWith(">");
    }

    /** Modifier byte for a single modifier tag, or {@code null} when the token is not one. */
    @Nullable
    public static Integer modifierTokenToMask(@NonNull String token) {
        if (!token.startsWith("<") || !token.endsWith(">") || token.startsWith("</")) {
            return null;
        }
        switch (token.substring(1, token.length() - 1).toUpperCase(Locale.ROOT)) {
            case "CTRL":
                return Modifier.LEFT_CTRL.mask;
            case "SHIFT":
                return Modifier.LEFT_SHIFT.mask;
            case "ALT":
                return Modifier.LEFT_ALT.mask;
            case "CMD":
            case "WIN":
                return Modifier.LEFT_GUI.mask;
            default:
                return null;
        }
    }

    /** Milliseconds for a {@code <DELAYnS>} token, or {@code 0} when the token is not one. */
    public static int delayTokenToMillis(@NonNull String token) {
        if (!token.startsWith("<") || !token.endsWith(">") || token.startsWith("</")) {
            return 0;
        }
        switch (token.substring(1, token.length() - 1).toUpperCase(Locale.ROOT)) {
            case "DELAY1S":
                return 1000;
            case "DELAY2S":
                return 2000;
            case "DELAY5S":
                return 5000;
            case "DELAY10S":
                return 10000;
            default:
                return 0;
        }
    }

    /** HID usage for a named key tag such as {@code <ENTER>}, or {@code -1}. */
    public static int specialTokenToHidCode(@NonNull String token) {
        if (!token.startsWith("<") || !token.endsWith(">") || token.startsWith("</")) {
            return -1;
        }
        String content = token.substring(1, token.length() - 1).toUpperCase(Locale.ROOT);
        switch (content) {
            case "ENTER":
                return 0x28;
            case "ESC":
                return 0x29;
            case "BACK":
            case "BACKSPACE":
                return 0x2A;
            case "TAB":
                return 0x2B;
            case "SPACE":
                return 0x2C;
            case "RIGHT":
                return 0x4F;
            case "LEFT":
                return 0x50;
            case "DOWN":
                return 0x51;
            case "UP":
                return 0x52;
            case "HOME":
                return 0x4A;
            case "END":
                return 0x4D;
            case "PAGEUP":
            case "PGUP":
                return 0x4B;
            case "PAGEDOWN":
            case "PGDN":
                return 0x4E;
            case "INSERT":
                return 0x49;
            case "DELETE":
            case "DEL":
                return 0x4C;
            default:
                return functionKeyToHidCode(content);
        }
    }

    private static int functionKeyToHidCode(@NonNull String content) {
        if (content.length() < 2 || content.charAt(0) != 'F') {
            return -1;
        }
        if (content.length() == 2) {
            return singleDigitFunctionKey(content.charAt(1));
        }
        if ("F10".equals(content)) {
            return 0x43;
        }
        if ("F11".equals(content)) {
            return 0x44;
        }
        if ("F12".equals(content)) {
            return 0x45;
        }
        return -1;
    }

    private static int singleDigitFunctionKey(char digit) {
        if (digit < '1' || digit > '9') {
            return -1;
        }
        return 0x3A + (digit - '1');
    }
}
