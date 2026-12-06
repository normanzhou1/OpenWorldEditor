package com.norman.client.ui.core;

/**
 * Version-agnostic typed Unicode character event.
 */
public record UiCharEvent(int codePoint) {

    public boolean isAllowedTextChar() {
        return codePoint >= 32 && codePoint != 127;
    }

    public String asString() {
        return new String(Character.toChars(codePoint));
    }
}
