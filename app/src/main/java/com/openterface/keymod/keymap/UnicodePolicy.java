package com.openterface.keymod.keymap;

/**
 * Decides whether a code point the current layout cannot type may be typed through the
 * host's Unicode entry sequence (see {@link UnicodeEntry}).
 *
 * <p>The policy is a parameter rather than a boolean so that one call site cannot quietly
 * disagree with another: the Compose warning dialog, the on-screen keyboard and the Agent all
 * pass the same answer for the same target OS.
 *
 * <p>Defaults follow what each host actually supports without extra setup: Linux has a
 * universal {@code Ctrl+Shift+U} sequence; macOS needs the Unicode Hex Input source selected
 * and Windows Alt codes only reach {@code 0xFF}, so both stay off unless the user opts in.
 */
public interface UnicodePolicy {

    /** @param codePoint the code point the layout could not produce */
    boolean allows(int codePoint);

    /** Never type through a host sequence. */
    UnicodePolicy OFF = codePoint -> false;

    /** Always type through the host sequence when the OS supports it. */
    UnicodePolicy ON = codePoint -> true;

    /** Constant policy, for call sites that hold a boolean decision. */
    static UnicodePolicy of(boolean enabled) {
        return enabled ? ON : OFF;
    }

    /** Host defaults described in the class comment. */
    static UnicodePolicy forTargetOs(TargetOs os) {
        return os == TargetOs.LINUX ? ON : OFF;
    }
}
