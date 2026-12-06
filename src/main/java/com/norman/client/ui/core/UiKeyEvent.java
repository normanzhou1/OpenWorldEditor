package com.norman.client.ui.core;

/**
 * Version-agnostic keyboard press/release event.
 */
public record UiKeyEvent(int keyCode, int scanCode, int modifiers) {
}
