package com.norman.openworldeditor.engine.core.ui;

import java.util.Objects;

/**
 * Mutable panel preferences: which side it is docked to and how wide it is.
 *
 * <p>Width is clamped on the way in rather than at draw time, so a stored bad value can never
 * produce a panel that covers the screen or shrinks to nothing.
 */
public final class DockPanelState {

    public static final int MIN_WIDTH = 120;
    public static final int MAX_WIDTH = 400;
    public static final int DEFAULT_WIDTH = 220;
    public static final int DEFAULT_HEADER_HEIGHT = 18;

    private PanelSide side = PanelSide.RIGHT;
    private int width = DEFAULT_WIDTH;

    public PanelSide side() {
        return side;
    }

    public void setSide(PanelSide side) {
        this.side = Objects.requireNonNull(side, "side");
    }

    public void toggleSide() {
        side = side.toggled();
    }

    public int width() {
        return width;
    }

    /** Sets the width, clamped to {@code [MIN_WIDTH, MAX_WIDTH]}. */
    public void setWidth(int requested) {
        width = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, requested));
    }

    /** Lays the panel out for the given GUI-scaled screen size. */
    public DockLayout layout(int screenWidth, int screenHeight) {
        return DockLayout.compute(screenWidth, screenHeight, width, DEFAULT_HEADER_HEIGHT, side);
    }
}
