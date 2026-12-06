package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiRect;

import java.util.List;

/**
 * Text label supporting single-line clipping, multi-line wrapping, alignment, and scaling.
 */
public class UiLabel extends UiNode {

    private String text = "";
    private int color = AxiomPalette.TEXT;
    private float scale = AxiomPalette.SCALE_BODY;
    private boolean shadow = false;
    private boolean wrap = false;
    private UiAlign horizontalAlign = UiAlign.START;
    private UiAlign verticalAlign = UiAlign.CENTER;

    public UiLabel() {
        setHitTestable(false);
    }

    public UiLabel(String text) {
        this();
        setText(text);
    }

    public UiLabel(String text, int color, float scale) {
        this();
        this.text = text == null ? "" : text;
        this.color = color;
        this.scale = scale;
    }

    public String text() {
        return text;
    }

    public UiLabel setText(String text) {
        this.text = text == null ? "" : text;
        return this;
    }

    public UiLabel setColor(int color) {
        this.color = color;
        return this;
    }

    public UiLabel setScale(float scale) {
        this.scale = Math.max(0.5f, scale);
        return this;
    }

    public UiLabel setShadow(boolean shadow) {
        this.shadow = shadow;
        return this;
    }

    public UiLabel setWrap(boolean wrap) {
        this.wrap = wrap;
        return this;
    }

    public UiLabel setHorizontalAlign(UiAlign align) {
        this.horizontalAlign = align == null ? UiAlign.START : align;
        return this;
    }

    public UiLabel setVerticalAlign(UiAlign align) {
        this.verticalAlign = align == null ? UiAlign.CENTER : align;
        return this;
    }

    @Override
    public void measure(UiCanvas canvas, float availW, float availH) {
        if (!isVisible()) {
            setMeasuredSize(0.0f, 0.0f);
            return;
        }
        float ownW = resolveAxisSize(widthSpec(), availW, Math.min(availW, canvas.measureTextWidthScaled(text, scale) + padding().horizontal()));
        float innerW = Math.max(1.0f, ownW - padding().horizontal());
        float lineH = canvas.lineHeight() * scale;
        int lines = 1;
        if (wrap && !text.isEmpty()) {
            lines = Math.max(1, canvas.wrapText(text, innerW / scale).size());
        }
        float autoH = lines * lineH + (lines > 1 ? (lines - 1) * 2.0f : 0.0f) + padding().vertical();
        float ownH = resolveAxisSize(heightSpec(), availH, autoH);
        setMeasuredSize(ownW, ownH);
    }

    @Override
    protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        if (text.isEmpty()) {
            return;
        }
        UiRect b = bounds();
        float innerX = b.x() + padding().left();
        float innerY = b.y() + padding().top();
        float innerW = Math.max(1.0f, b.width() - padding().horizontal());
        float innerH = Math.max(1.0f, b.height() - padding().vertical());
        float lineH = canvas.lineHeight() * scale;

        canvas.pushScissor(b.x(), b.y(), b.width(), b.height());
        if (wrap) {
            List<String> lines = canvas.wrapText(text, innerW / scale);
            float totalH = lines.size() * lineH + Math.max(0, lines.size() - 1) * 2.0f;
            float startY = switch (verticalAlign) {
                case CENTER -> innerY + Math.max(0.0f, (innerH - totalH) * 0.5f);
                case END -> innerY + Math.max(0.0f, innerH - totalH);
                default -> innerY;
            };
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                float lw = canvas.measureTextWidthScaled(line, scale);
                float lx = switch (horizontalAlign) {
                    case CENTER -> innerX + (innerW - lw) * 0.5f;
                    case END -> innerX + innerW - lw;
                    default -> innerX;
                };
                canvas.drawTextScaled(line, lx, startY + i * (lineH + 2.0f), scale, color, shadow);
            }
        } else {
            float tw = canvas.measureTextWidthScaled(text, scale);
            float tx = switch (horizontalAlign) {
                case CENTER -> innerX + (innerW - tw) * 0.5f;
                case END -> innerX + innerW - tw;
                default -> innerX;
            };
            float ty = switch (verticalAlign) {
                case CENTER -> innerY + (innerH - lineH) * 0.5f;
                case END -> innerY + innerH - lineH;
                default -> innerY;
            };
            canvas.drawTextScaled(text, tx, ty, scale, color, shadow);
        }
        canvas.popScissor();
    }
}
