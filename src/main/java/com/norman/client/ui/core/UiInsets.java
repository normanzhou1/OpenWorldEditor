package com.norman.client.ui.core;

/**
 * Immutable box padding / insets.
 */
public record UiInsets(float top, float right, float bottom, float left) {

    public static final UiInsets ZERO = new UiInsets(0.0f, 0.0f, 0.0f, 0.0f);

    public static UiInsets all(float value) {
        return new UiInsets(value, value, value, value);
    }

    public static UiInsets symmetric(float vertical, float horizontal) {
        return new UiInsets(vertical, horizontal, vertical, horizontal);
    }

    public float horizontal() {
        return left + right;
    }

    public float vertical() {
        return top + bottom;
    }
}
