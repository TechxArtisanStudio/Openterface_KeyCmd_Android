package com.openterface.keymod.keyboard;

/**
 * Represents a keyboard layer (key state context).
 * Each layer defines a different set of actions for the same physical key.
 */
public enum Layer {
    /** Default/base layer - what the key produces with no modifiers */
    BASE,
    /** Shift layer - what the key produces with Shift held */
    SHIFT,
    /** AltGr (Right Alt) layer - what the key produces with AltGr held */
    ALTGR,
    /** Kana layer - Japanese kana input (handled by IME, visual only in KeyBinding) */
    KANA
}
