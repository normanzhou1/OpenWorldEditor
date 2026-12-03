package com.norman.openworldeditor.engine.core.ui;

/**
 * Splits the screen into the editor's dock regions and the central viewport.
 *
 * <p>The viewport matters more than the panels: it is the rectangle the 3D world is rendered into,
 * so it must never collapse. The manager therefore reserves {@link #MIN_VIEWPORT} pixels first and
 * only then hands the rest to the docked panels, scaling them down proportionally if the user drags
 * them too far (or the window is tiny). That single rule replaces a pile of per-panel clamps.
 *
 * <p>Geometry only — no Minecraft types — so every clamping case is unit tested instead of being
 * squinted at in-game.
 */
public final class DockLayoutManager {

    /** Narrowest viewport allowed; below this the 3D view stops being usable. */
    public static final int MIN_VIEWPORT = 64;

    /** Preferred minimum panel width/height. Panels may shrink below it when the screen is tiny. */
    public static final int MIN_PANEL = 120;

    /** Widest a single docked panel may get, so one panel cannot swallow the whole screen. */
    public static final int MAX_PANEL = 400;

    /** Half-width of the splitter grab zone, in pixels. */
    public static final int SPLITTER_GRAB = 4;

    // Deliberately slim: at GUI scale 3 a 220/260 pair eats half the screen and the viewport
    // (the actually useful part) collapses. 140/180 leaves ~55-65% of the width to the viewport at
    // common GUI scales; the user can still drag them wider.
    private int leftWidth = 140;
    private int rightWidth = 180;
    private int menuBarHeight = 24;
    private int statusBarHeight = 20;

    public int leftWidth() {
        return leftWidth;
    }

    public int rightWidth() {
        return rightWidth;
    }

    public int menuBarHeight() {
        return menuBarHeight;
    }

    public int statusBarHeight() {
        return statusBarHeight;
    }

    /** Requests a panel width; values are clamped at layout time, never here. */
    public void setLeftWidth(int value) {
        leftWidth = requireNonNegative("leftWidth", value);
    }

    public void setRightWidth(int value) {
        rightWidth = requireNonNegative("rightWidth", value);
    }

    public void setMenuBarHeight(int value) {
        menuBarHeight = requireNonNegative("menuBarHeight", value);
    }

    public void setStatusBarHeight(int value) {
        statusBarHeight = requireNonNegative("statusBarHeight", value);
    }

    private static int requireNonNegative(String name, int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative, got " + value);
        }
        return value;
    }

    /**
     * Computes the layout for a screen size.
     *
     * <p>Negative sizes are treated as zero rather than rejected: a window can report a degenerate
     * size for a frame while it is being resized, and the editor must survive that frame.
     */
    public EditorLayout layout(int screenWidth, int screenHeight) {
        int width = Math.max(0, screenWidth);
        int height = Math.max(0, screenHeight);

        int[] horizontal = distribute(width, leftWidth, rightWidth);
        int[] vertical = distribute(height, menuBarHeight, statusBarHeight);
        int left = horizontal[0];
        int right = horizontal[1];
        int top = vertical[0];
        int bottom = vertical[1];

        Rect menuBar = Rect.of(0, 0, width, top);
        Rect statusBar = Rect.of(0, height - bottom, width, bottom);
        int bodyHeight = height - top - bottom;
        Rect leftPanel = Rect.of(0, top, left, bodyHeight);
        Rect rightPanel = Rect.of(width - right, top, right, bodyHeight);
        Rect viewport = Rect.of(left, top, width - left - right, bodyHeight);
        return new EditorLayout(menuBar, statusBar, leftPanel, rightPanel, viewport);
    }

    /**
     * Splits one axis: {@code first} gets {@code firstRequested}, {@code second} gets
     * {@code secondRequested}, the middle keeps at least {@link #MIN_VIEWPORT}.
     *
     * <p>A panel is additionally capped at a quarter of the axis (never below {@link #MIN_PANEL},
     * never above {@link #MAX_PANEL}): at a small GUI scale two default-width panels would otherwise
     * leave a viewport only a few dozen pixels wide, which is what the first spike screenshot showed.
     *
     * @return {@code {first, second}} whose sum never exceeds {@code extent - MIN_VIEWPORT}
     */
    private static int[] distribute(int extent, int firstRequested, int secondRequested) {
        int usable = Math.max(0, extent - MIN_VIEWPORT);
        int limit = Math.min(MAX_PANEL, Math.max(MIN_PANEL, extent / 4));
        int first = Math.min(limit, Math.max(0, firstRequested));
        int second = Math.min(limit, Math.max(0, secondRequested));
        int total = first + second;
        if (total <= usable) {
            return new int[]{first, second};
        }
        if (total == 0) {
            return new int[]{0, 0};
        }
        // Proportional shrink, and the remainder goes to the second one so the sum is exact.
        int scaledFirst = (int) Math.floor((double) usable * first / total);
        return new int[]{scaledFirst, usable - scaledFirst};
    }
}
