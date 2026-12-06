package com.norman.openworldeditor.engine.core.ui;

/**
 * Pure-Java geometry, docking, clamping, and hit-testing math for the embedded floating machine
 * container window inside the editor viewport.
 */
public final class FloatingWindowBounds {

    public static final int TITLE_BAR_HEIGHT = 18;
    public static final int FRAME_PADDING = 4;
    public static final int CLOSE_BTN_WIDTH = 16;
    public static final int RESET_BTN_WIDTH = 28;
    public static final int BTN_GAP = 2;

    private FloatingWindowBounds() {
    }

    /**
     * Computes default docked {@code (left, top)} inside the right edge of the 3D viewport.
     */
    public static int[] defaultDockedPos(
            int screenW,
            int screenH,
            int viewportRight,
            int imgW,
            int imgH) {
        int anchorRight = (viewportRight > 0 && viewportRight <= screenW) ? viewportRight : screenW;
        int rawLeft = anchorRight - imgW - 12;
        int rawTop = Math.max(TITLE_BAR_HEIGHT + 8, (screenH - imgH) / 2);
        return clamp(rawLeft, rawTop, screenW, screenH, imgW, imgH);
    }

    /** Clamps window {@code (left, top)} so the title bar and container remain on-screen. */
    public static int[] clamp(int left, int top, int screenW, int screenH, int imgW, int imgH) {
        int minLeft = FRAME_PADDING + 4;
        int maxLeft = Math.max(minLeft, screenW - imgW - FRAME_PADDING - 4);
        int minTop = TITLE_BAR_HEIGHT + 4;
        int maxTop = Math.max(minTop, screenH - imgH - FRAME_PADDING - 4);
        int clampedLeft = Math.max(minLeft, Math.min(maxLeft, left));
        int clampedTop = Math.max(minTop, Math.min(maxTop, top));
        return new int[]{clampedLeft, clampedTop};
    }

    /** True when {@code (mx, my)} is inside the outer frame (title bar + container body). */
    public static boolean isInFrame(double mx, double my, int left, int top, int imgW, int imgH) {
        return mx >= left - FRAME_PADDING
                && mx <= left + imgW + FRAME_PADDING
                && my >= top - TITLE_BAR_HEIGHT
                && my <= top + imgH + FRAME_PADDING;
    }

    /** True when {@code (mx, my)} is inside the draggable title bar strip. */
    public static boolean isInTitleBar(double mx, double my, int left, int top, int imgW) {
        return mx >= left - FRAME_PADDING
                && mx <= left + imgW + FRAME_PADDING
                && my >= top - TITLE_BAR_HEIGHT
                && my < top;
    }

    /** True when {@code (mx, my)} hits the {@code [×]} close button at the right end of the title bar. */
    public static boolean isInCloseButton(double mx, double my, int left, int top, int imgW) {
        int right = left + imgW + FRAME_PADDING - 2;
        int x0 = right - CLOSE_BTN_WIDTH;
        int y0 = top - TITLE_BAR_HEIGHT + 2;
        int y1 = top - 2;
        return mx >= x0 && mx <= right && my >= y0 && my <= y1;
    }

    /** True when {@code (mx, my)} hits the {@code [居中]} reset-position button next to close. */
    public static boolean isInResetButton(double mx, double my, int left, int top, int imgW) {
        int right = left + imgW + FRAME_PADDING - 2 - CLOSE_BTN_WIDTH - BTN_GAP;
        int x0 = right - RESET_BTN_WIDTH;
        int y0 = top - TITLE_BAR_HEIGHT + 2;
        int y1 = top - 2;
        return mx >= x0 && mx <= right && my >= y0 && my <= y1;
    }
}
