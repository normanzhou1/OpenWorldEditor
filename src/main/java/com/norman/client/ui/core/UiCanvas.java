package com.norman.client.ui.core;

import java.util.List;

/**
 * Version-agnostic 2D rendering & text-measurement canvas.
 */
public interface UiCanvas {

    void fillRect(float x0, float y0, float x1, float y1, int argb);

    void drawOutline(float x, float y, float w, float h, int argb);

    void fillQuad(
            float x0, float y0,
            float x1, float y1,
            float x2, float y2,
            float x3, float y3,
            int argb);

    default void fillTriangle(float x0, float y0, float x1, float y1, float x2, float y2, int argb) {
        fillQuad(x0, y0, x1, y1, x2, y2, x2, y2, argb);
    }

    default void drawLine(float x0, float y0, float x1, float y1, float thickness, int argb) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.0001f) {
            return;
        }
        float half = Math.max(0.5f, thickness) * 0.5f;
        float nx = (-dy / len) * half;
        float ny = (dx / len) * half;
        fillQuad(
                x0 + nx, y0 + ny,
                x0 - nx, y0 - ny,
                x1 - nx, y1 - ny,
                x1 + nx, y1 + ny,
                argb);
    }

    void drawText(String text, float x, float y, int argb, boolean shadow);

    void drawTextScaled(String text, float x, float y, float scale, int argb, boolean shadow);

    void drawTextRotated(String text, float cx, float cy, float radians, int argb, boolean shadow);

    float measureTextWidth(String text);

    default float measureTextWidthScaled(String text, float scale) {
        return measureTextWidth(text) * scale;
    }

    float lineHeight();

    List<String> wrapText(String text, float maxWidth);

    void pushScissor(float x, float y, float w, float h);

    void popScissor();

    void drawItemIcon(Object itemPayload, float x, float y, float size);

    void setTooltip(List<String> lines, float mouseX, float mouseY);

    void drawViewport(float x, float y, float w, float h);
}
