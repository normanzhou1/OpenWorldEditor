package com.norman.openworldeditor.engine.core.ui;

import java.util.Objects;

/**
 * Geometry of the docked editor panel for one frame.
 *
 * <p>Three rectangles, computed from nothing but the screen size and two constants. Keeping the
 * arithmetic here — instead of inside a {@code Screen} subclass — means the layout can be tested at
 * any resolution without opening a window, including the awkward cases (panel as wide as the
 * screen, header taller than the screen).
 *
 * @param panel   the whole panel, full height
 * @param header  the title strip at the top of the panel
 * @param content the area below the header, where tools live
 */
public record DockLayout(PanelSide side, Rect panel, Rect header, Rect content) {

    public DockLayout {
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(panel, "panel");
        Objects.requireNonNull(header, "header");
        Objects.requireNonNull(content, "content");
    }

    /**
     * Lays the panel out.
     *
     * @param screenWidth  the GUI-scaled screen width in pixels
     * @param screenHeight the GUI-scaled screen height in pixels
     * @param panelWidth   desired panel width; clamped to the screen
     * @param headerHeight height of the title strip
     */
    public static DockLayout compute(int screenWidth, int screenHeight,
                                     int panelWidth, int headerHeight, PanelSide side) {
        if (screenWidth <= 0 || screenHeight <= 0) {
            throw new IllegalArgumentException(
                    "screen must be positive, got " + screenWidth + "x" + screenHeight);
        }
        if (panelWidth <= 0) {
            throw new IllegalArgumentException("panelWidth must be positive, got " + panelWidth);
        }
        if (headerHeight < 0) {
            throw new IllegalArgumentException("headerHeight must not be negative, got " + headerHeight);
        }
        Objects.requireNonNull(side, "side");

        int width = Math.min(panelWidth, screenWidth);
        int x = side == PanelSide.LEFT ? 0 : screenWidth - width;

        Rect panel = new Rect(x, 0, width, screenHeight);
        int headerPixelHeight = Math.min(headerHeight, screenHeight);
        Rect header = new Rect(x, 0, width, headerPixelHeight);
        Rect content = new Rect(x, headerPixelHeight, width, screenHeight - headerPixelHeight);
        return new DockLayout(side, panel, header, content);
    }

    /** Whether a GUI-scaled screen point is over the panel. */
    public boolean contains(int pointX, int pointY) {
        return panel.contains(pointX, pointY);
    }

    /** Whether a point is over the panel's title strip (the drag handle). */
    public boolean isOverHeader(int pointX, int pointY) {
        return header.contains(pointX, pointY);
    }
}
