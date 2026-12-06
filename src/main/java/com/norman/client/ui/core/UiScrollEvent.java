package com.norman.client.ui.core;

/**
 * Version-agnostic scroll wheel event.
 */
public record UiScrollEvent(float x, float y, double deltaX, double deltaY) {
}
