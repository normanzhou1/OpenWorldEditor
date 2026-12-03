package com.norman.openworldeditor.engine.core.ui;

/**
 * A rectangle in GUI pixels, with the origin at the top-left corner.
 *
 * <p>Plain integers on purpose: Minecraft's GUI layer already works in scaled pixels, and keeping
 * this type free of {@code GuiGraphics} is what lets the dock layout be unit tested.
 *
 * <p>{@link #contains} treats the rectangle as half-open: the right and bottom edges are outside it,
 * so adjacent rectangles never both claim the same pixel.
 */
public record Rect(int x, int y, int width, int height) {

    public Rect {
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("rect must not have negative size, got " + width + "x" + height);
        }
    }

    public static Rect of(int x, int y, int width, int height) {
        return new Rect(x, y, width, height);
    }

    public int right() {
        return x + width;
    }

    public int bottom() {
        return y + height;
    }

    public boolean contains(int pointX, int pointY) {
        return pointX >= x && pointX < right() && pointY >= y && pointY < bottom();
    }

    /** Shrinks the rectangle by {@code amount} on every side; degenerate results are allowed. */
    public Rect inset(int amount) {
        int newWidth = Math.max(0, width - 2 * amount);
        int newHeight = Math.max(0, height - 2 * amount);
        return new Rect(x + amount, y + amount, newWidth, newHeight);
    }

    public boolean isEmpty() {
        return width == 0 || height == 0;
    }
}
