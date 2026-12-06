package com.norman.client.ui.core;

/**
 * Standard GLFW-compatible key and modifier constants used across MC versions.
 */
public final class UiKeyCodes {

    public static final int MOUSE_LEFT = 0;
    public static final int MOUSE_RIGHT = 1;
    public static final int MOUSE_MIDDLE = 2;

    public static final int KEY_ESCAPE = 256;
    public static final int KEY_ENTER = 257;
    public static final int KEY_TAB = 258;
    public static final int KEY_BACKSPACE = 259;
    public static final int KEY_DELETE = 261;
    public static final int KEY_RIGHT = 262;
    public static final int KEY_LEFT = 263;
    public static final int KEY_DOWN = 264;
    public static final int KEY_UP = 265;
    public static final int KEY_HOME = 268;
    public static final int KEY_END = 269;
    public static final int KEY_KP_ENTER = 335;

    public static final int KEY_A = 65;
    public static final int KEY_C = 67;
    public static final int KEY_V = 86;
    public static final int KEY_X = 88;

    public static final int MOD_SHIFT = 1;
    public static final int MOD_CONTROL = 2;
    public static final int MOD_ALT = 4;

    private UiKeyCodes() {
    }

    public static boolean hasShift(int modifiers) {
        return (modifiers & MOD_SHIFT) != 0;
    }

    public static boolean hasControl(int modifiers) {
        return (modifiers & MOD_CONTROL) != 0;
    }

    public static boolean hasAlt(int modifiers) {
        return (modifiers & MOD_ALT) != 0;
    }
}
