package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiRect;

import java.util.function.BiConsumer;

/**
 * Clickable button supporting text or custom vector/icon painter, three visual states,
 * and separate left/right click handlers.
 */
public class UiButton extends UiNode {

    private String text = "";
    private int textColor = AxiomPalette.TEXT;
    private float textScale = AxiomPalette.SCALE_BODY;

    private int baseColor = AxiomPalette.CELL;
    private int hoverColor = AxiomPalette.HEADER;
    private int pressedColor = AxiomPalette.PANEL;
    private int activeBorderColor = 0;

    private Runnable onLeftClick;
    private Runnable onRightClick;
    private BiConsumer<UiCanvas, UiRect> customPainter;
    private boolean pressed;
    private int lastModifiers;

    public UiButton() {
        setHeight(16);
    }

    public UiButton(String text, Runnable onLeftClick) {
        this();
        this.text = text == null ? "" : text;
        this.onLeftClick = onLeftClick;
    }

    public String text() {
        return text;
    }

    public UiButton setText(String text) {
        this.text = text == null ? "" : text;
        return this;
    }

    public UiButton setTextColor(int textColor) {
        this.textColor = textColor;
        return this;
    }

    public UiButton setTextScale(float textScale) {
        this.textScale = Math.max(0.5f, textScale);
        return this;
    }

    public UiButton setColors(int baseColor, int hoverColor, int pressedColor) {
        this.baseColor = baseColor;
        this.hoverColor = hoverColor;
        this.pressedColor = pressedColor;
        return this;
    }

    public UiButton setActiveBorderColor(int activeBorderColor) {
        this.activeBorderColor = activeBorderColor;
        return this;
    }

    public UiButton setOnClick(Runnable onLeftClick) {
        this.onLeftClick = onLeftClick;
        return this;
    }

    public UiButton setOnRightClick(Runnable onRightClick) {
        this.onRightClick = onRightClick;
        return this;
    }

    public UiButton setCustomPainter(BiConsumer<UiCanvas, UiRect> customPainter) {
        this.customPainter = customPainter;
        return this;
    }

    @Override
    protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        UiRect b = bounds();
        boolean hovered = isHovered() || b.contains(mouseX, mouseY);
        int bg = !isEnabled() ? AxiomPalette.PANEL_DARK
                : (pressed && hovered ? pressedColor : (hovered ? hoverColor : baseColor));
        canvas.fillRect(b.x(), b.y(), b.right(), b.bottom(), bg);

        if ((activeBorderColor & 0xFF000000) != 0) {
            canvas.drawOutline(b.x(), b.y(), b.width(), b.height(), activeBorderColor);
        }

        if (customPainter != null) {
            customPainter.accept(canvas, b);
        } else if (!text.isEmpty()) {
            float tw = canvas.measureTextWidthScaled(text, textScale);
            float th = canvas.lineHeight() * textScale;
            float tx = b.x() + (b.width() - tw) * 0.5f;
            float ty = b.y() + (b.height() - th) * 0.5f;
            int fg = isEnabled() ? textColor : AxiomPalette.TEXT_MUTED;
            canvas.pushScissor(b.x() + 1, b.y(), Math.max(0, b.width() - 2), b.height());
            canvas.drawTextScaled(text, tx, ty, textScale, fg, false);
            canvas.popScissor();
        }
    }

    public int lastModifiers() {
        return lastModifiers;
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (!isEnabled()) {
            return false;
        }
        if (event.button() == UiKeyCodes.MOUSE_LEFT || event.button() == UiKeyCodes.MOUSE_RIGHT) {
            pressed = true;
            lastModifiers = event.modifiers();
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseUp(UiMouseEvent event) {
        boolean wasPressed = pressed;
        pressed = false;
        if (!wasPressed || !isEnabled() || !bounds().contains(event.x(), event.y())) {
            return false;
        }
        if (event.button() == UiKeyCodes.MOUSE_LEFT && onLeftClick != null) {
            onLeftClick.run();
            return true;
        }
        if (event.button() == UiKeyCodes.MOUSE_RIGHT && onRightClick != null) {
            onRightClick.run();
            return true;
        }
        return false;
    }
}
