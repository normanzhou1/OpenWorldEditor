package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiRect;

import java.util.function.Consumer;

/**
 * Horizontal numeric slider with track fill, draggable handle, and change callback.
 */
public class UiSlider extends UiNode {

    private float min = 0.0f;
    private float max = 100.0f;
    private float value = 0.0f;
    private float step = 0.0f;
    private boolean dragging = false;
    private Consumer<Float> onChanged;

    public UiSlider() {
        setHeight(12);
    }

    public UiSlider setRange(float min, float max) {
        this.min = min;
        this.max = Math.max(min + 0.0001f, max);
        this.value = clampAndSnap(this.value);
        return this;
    }

    public UiSlider setStep(float step) {
        this.step = Math.max(0.0f, step);
        return this;
    }

    public UiSlider setValue(float value) {
        this.value = clampAndSnap(value);
        return this;
    }

    public float value() {
        return value;
    }

    public boolean isDragging() {
        return dragging;
    }

    public UiSlider setOnChanged(Consumer<Float> onChanged) {
        this.onChanged = onChanged;
        return this;
    }

    @Override
    protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        UiRect b = bounds();
        float trackH = 3.0f;
        float trackY = b.y() + (b.height() - trackH) * 0.5f;
        float handleW = 7.0f;
        float usableW = Math.max(1.0f, b.width() - handleW);
        float frac = (value - min) / (max - min);
        float handleX = b.x() + frac * usableW;

        canvas.fillRect(b.x(), trackY, b.right(), trackY + trackH, AxiomPalette.BORDER);
        canvas.fillRect(b.x(), trackY, handleX + handleW * 0.5f, trackY + trackH, AxiomPalette.ACCENT);

        int handleColor = dragging ? 0xFFBFBFBF : (b.contains(mouseX, mouseY) ? 0xFFFFFFFF : 0xFFD8D8D8);
        canvas.fillRect(handleX, b.y() + 1.0f, handleX + handleW, b.bottom() - 1.0f, handleColor);
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (!isEnabled() || event.button() != UiKeyCodes.MOUSE_LEFT) {
            return false;
        }
        dragging = true;
        updateFromMouse(event.x());
        return true;
    }

    @Override
    public boolean onMouseDrag(UiMouseEvent event, double dragX, double dragY) {
        if (!dragging) {
            return false;
        }
        updateFromMouse(event.x());
        return true;
    }

    @Override
    public boolean onMouseUp(UiMouseEvent event) {
        if (dragging) {
            dragging = false;
            return true;
        }
        return false;
    }

    private void updateFromMouse(float mouseX) {
        UiRect b = bounds();
        float handleW = 7.0f;
        float usableW = Math.max(1.0f, b.width() - handleW);
        float frac = Math.max(0.0f, Math.min(1.0f, (mouseX - b.x() - handleW * 0.5f) / usableW));
        float next = clampAndSnap(min + frac * (max - min));
        if (Math.abs(next - value) > 0.0001f) {
            value = next;
            if (onChanged != null) {
                onChanged.accept(value);
            }
        }
    }

    private float clampAndSnap(float v) {
        float clamped = Math.max(min, Math.min(max, v));
        if (step > 0.0f) {
            clamped = min + Math.round((clamped - min) / step) * step;
            clamped = Math.max(min, Math.min(max, clamped));
        }
        return clamped;
    }
}
