package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiRect;

/**
 * Pure vector tool icons drawn via {@link UiCanvas} primitives (no external sprite sheets required).
 */
public final class UiToolIcons {

    private static final int FG = 0xFFEAEAEA;
    private static final int ACCENT = 0xFF7CB8FF;

    private UiToolIcons() {
    }

    /** Tool 1: 4-way camera move cross. */
    public static void drawCameraMove(UiCanvas c, UiRect b) {
        float cx = b.x() + b.width() * 0.5f;
        float cy = b.y() + b.height() * 0.5f;
        float r = Math.min(b.width(), b.height()) * 0.34f;
        c.drawLine(cx - r, cy, cx + r, cy, 1.4f, FG);
        c.drawLine(cx, cy - r, cx, cy + r, 1.4f, FG);
        // arrow tips
        c.fillTriangle(cx, cy - r - 2.0f, cx - 2.5f, cy - r + 1.5f, cx + 2.5f, cy - r + 1.5f, ACCENT);
        c.fillTriangle(cx, cy + r + 2.0f, cx - 2.5f, cy + r - 1.5f, cx + 2.5f, cy + r - 1.5f, ACCENT);
        c.fillTriangle(cx - r - 2.0f, cy, cx - r + 1.5f, cy - 2.5f, cx - r + 1.5f, cy + 2.5f, ACCENT);
        c.fillTriangle(cx + r + 2.0f, cy, cx + r - 1.5f, cy - 2.5f, cx + r - 1.5f, cy + 2.5f, ACCENT);
    }

    /** Tool 2: 3x3 selection grid. */
    public static void drawBoxSelect(UiCanvas c, UiRect b) {
        float s = Math.min(b.width(), b.height()) * 0.62f;
        float x0 = b.x() + (b.width() - s) * 0.5f;
        float y0 = b.y() + (b.height() - s) * 0.5f;
        c.drawOutline(x0, y0, s, s, FG);
        c.drawLine(x0 + s / 3.0f, y0, x0 + s / 3.0f, y0 + s, 1.0f, ACCENT);
        c.drawLine(x0 + 2.0f * s / 3.0f, y0, x0 + 2.0f * s / 3.0f, y0 + s, 1.0f, ACCENT);
        c.drawLine(x0, y0 + s / 3.0f, x0 + s, y0 + s / 3.0f, 1.0f, ACCENT);
        c.drawLine(x0, y0 + 2.0f * s / 3.0f, x0 + s, y0 + 2.0f * s / 3.0f, 1.0f, ACCENT);
    }

    /** Tool 3: Foundation datum plane. */
    public static void drawFoundation(UiCanvas c, UiRect b) {
        float cx = b.x() + b.width() * 0.5f;
        float cy = b.y() + b.height() * 0.5f;
        float hw = Math.min(b.width(), b.height()) * 0.36f;
        float hh = hw * 0.55f;
        c.fillQuad(cx, cy - hh, cx + hw, cy, cx, cy + hh, cx - hw, cy, 0x445B8FCC);
        c.drawLine(cx, cy - hh, cx + hw, cy, 1.2f, ACCENT);
        c.drawLine(cx + hw, cy, cx, cy + hh, 1.2f, ACCENT);
        c.drawLine(cx, cy + hh, cx - hw, cy, 1.2f, ACCENT);
        c.drawLine(cx - hw, cy, cx, cy - hh, 1.2f, ACCENT);
    }

    /** Tool 4: Placement cube. */
    public static void drawPlacement(UiCanvas c, UiRect b) {
        float cx = b.x() + b.width() * 0.5f;
        float cy = b.y() + b.height() * 0.5f;
        float r = Math.min(b.width(), b.height()) * 0.30f;
        c.fillQuad(cx, cy - r, cx + r, cy - r * 0.45f, cx, cy + r * 0.1f, cx - r, cy - r * 0.45f, 0xFF7CB8FF);
        c.fillQuad(cx - r, cy - r * 0.45f, cx, cy + r * 0.1f, cx, cy + r, cx - r, cy + r * 0.45f, 0xFF3E6591);
        c.fillQuad(cx, cy + r * 0.1f, cx + r, cy - r * 0.45f, cx + r, cy + r * 0.45f, cx, cy + r, 0xFF5384BA);
    }

    /** Tool 5: Polyline pipe route. */
    public static void drawPipeRoute(UiCanvas c, UiRect b) {
        float x0 = b.x() + b.width() * 0.24f;
        float y0 = b.y() + b.height() * 0.72f;
        float x1 = b.x() + b.width() * 0.50f;
        float y1 = b.y() + b.height() * 0.72f;
        float x2 = b.x() + b.width() * 0.50f;
        float y2 = b.y() + b.height() * 0.28f;
        float x3 = b.x() + b.width() * 0.76f;
        float y3 = b.y() + b.height() * 0.28f;
        c.drawLine(x0, y0, x1, y1, 1.8f, FG);
        c.drawLine(x1, y1, x2, y2, 1.8f, FG);
        c.drawLine(x2, y2, x3, y3, 1.8f, FG);
        c.fillRect(x0 - 2.0f, y0 - 2.0f, x0 + 2.0f, y0 + 2.0f, ACCENT);
        c.fillRect(x3 - 2.0f, y3 - 2.0f, x3 + 2.0f, y3 + 2.0f, ACCENT);
    }

    /** Tool 6: Inspect/Select cursor pointer. */
    public static void drawInspectSelect(UiCanvas c, UiRect b) {
        float x0 = b.x() + b.width() * 0.30f;
        float y0 = b.y() + b.height() * 0.20f;
        float s = Math.min(b.width(), b.height()) * 0.55f;
        c.fillTriangle(x0, y0, x0, y0 + s, x0 + s * 0.35f, y0 + s * 0.70f, FG);
        c.fillTriangle(x0, y0, x0 + s * 0.35f, y0 + s * 0.70f, x0 + s * 0.78f, y0 + s * 0.62f, FG);
        c.drawLine(x0 + s * 0.32f, y0 + s * 0.68f, x0 + s * 0.52f, y0 + s * 0.96f, 1.6f, ACCENT);
    }

    /** Tool 7: Screen-space frustum marquee selection box. */
    public static void drawFrustumSelect(UiCanvas c, UiRect b) {
        float pad = Math.min(b.width(), b.height()) * 0.20f;
        float x0 = b.x() + pad;
        float y0 = b.y() + pad;
        float x1 = b.right() - pad;
        float y1 = b.bottom() - pad;
        c.fillRect(x0, y0, x1, y1, 0x337CB8FF);
        c.drawLine(x0, y0, x0 + 4.0f, y0, 1.3f, ACCENT);
        c.drawLine(x1 - 4.0f, y0, x1, y0, 1.3f, ACCENT);
        c.drawLine(x0, y1, x0 + 4.0f, y1, 1.3f, ACCENT);
        c.drawLine(x1 - 4.0f, y1, x1, y1, 1.3f, ACCENT);
        c.drawLine(x0, y0, x0, y0 + 4.0f, 1.3f, ACCENT);
        c.drawLine(x0, y1 - 4.0f, x0, y1, 1.3f, ACCENT);
        c.drawLine(x1, y0, x1, y0 + 4.0f, 1.3f, ACCENT);
        c.drawLine(x1, y1 - 4.0f, x1, y1, 1.3f, ACCENT);
    }

    /** Tool 8: Magic wand flood-fill selector. */
    public static void drawMagicSelect(UiCanvas c, UiRect b) {
        float x0 = b.x() + b.width() * 0.24f;
        float y0 = b.y() + b.height() * 0.76f;
        float x1 = b.x() + b.width() * 0.68f;
        float y1 = b.y() + b.height() * 0.32f;
        c.drawLine(x0, y0, x1, y1, 2.0f, FG);
        c.fillRect(x1 - 1.5f, y1 - 1.5f, x1 + 2.0f, y1 + 2.0f, ACCENT);
        c.drawLine(x1, y1 - 5.0f, x1, y1 - 2.0f, 1.2f, ACCENT);
        c.drawLine(x1 + 2.5f, y1, x1 + 5.0f, y1, 1.2f, ACCENT);
        c.drawLine(x1 - 4.5f, y1 - 3.5f, x1 - 2.5f, y1 - 1.5f, 1.2f, ACCENT);
    }
}
