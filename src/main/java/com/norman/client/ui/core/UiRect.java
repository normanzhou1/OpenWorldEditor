package com.norman.client.ui.core;

/**
 * Immutable 2D rectangle in logical UI coordinates.
 */
public record UiRect(float x, float y, float width, float height) {

    public static final UiRect EMPTY = new UiRect(0.0f, 0.0f, 0.0f, 0.0f);

    public UiRect {
        width = Math.max(0.0f, width);
        height = Math.max(0.0f, height);
    }

    public float right() {
        return x + width;
    }

    public float bottom() {
        return y + height;
    }

    public boolean isEmpty() {
        return width <= 0.0f || height <= 0.0f;
    }

    public boolean contains(float px, float py) {
        return !isEmpty() && px >= x && px < right() && py >= y && py < bottom();
    }

    public UiRect intersect(UiRect other) {
        if (other == null || isEmpty() || other.isEmpty()) {
            return EMPTY;
        }
        float nx0 = Math.max(x, other.x);
        float ny0 = Math.max(y, other.y);
        float nx1 = Math.min(right(), other.right());
        float ny1 = Math.min(bottom(), other.bottom());
        if (nx1 <= nx0 || ny1 <= ny0) {
            return EMPTY;
        }
        return new UiRect(nx0, ny0, nx1 - nx0, ny1 - ny0);
    }
}
