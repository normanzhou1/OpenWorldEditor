package com.norman.client.ui.core;

/**
 * Version-agnostic mouse button/pointer event.
 */
public record UiMouseEvent(float x, float y, int button, int modifiers, boolean doubleClick) {
}
