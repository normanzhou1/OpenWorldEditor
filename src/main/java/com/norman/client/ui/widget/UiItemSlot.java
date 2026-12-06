package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiRect;

/**
 * Square item/block icon slot with selection highlight, empty backdrop, and left/right click handlers.
 */
public class UiItemSlot extends UiNode {

    private Object itemPayload;
    private boolean selected = false;
    private int baseColor = AxiomPalette.CELL;
    private int hoverColor = AxiomPalette.HEADER;
    private Runnable onLeftClick;
    private Runnable onRightClick;

    public UiItemSlot() {
        setWidth(17.0f);
        setHeight(17.0f);
    }

    public UiItemSlot setItemPayload(Object itemPayload) {
        this.itemPayload = itemPayload;
        return this;
    }

    public UiItemSlot setSelected(boolean selected) {
        this.selected = selected;
        return this;
    }

    public UiItemSlot setOnLeftClick(Runnable onLeftClick) {
        this.onLeftClick = onLeftClick;
        return this;
    }

    public UiItemSlot setOnRightClick(Runnable onRightClick) {
        this.onRightClick = onRightClick;
        return this;
    }

    @Override
    protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        UiRect b = bounds();
        boolean hovered = isHovered() || b.contains(mouseX, mouseY);
        int bg = selected
                ? (hovered ? AxiomPalette.ACCENT_HOVER : AxiomPalette.ACCENT)
                : (hovered ? hoverColor : baseColor);
        canvas.fillRect(b.x(), b.y(), b.right(), b.bottom(), bg);

        float inset = 1.0f;
        float ix = b.x() + inset;
        float iy = b.y() + inset;
        float isize = Math.max(4.0f, Math.min(b.width(), b.height()) - inset * 2.0f);
        if (itemPayload == null) {
            canvas.fillRect(ix, iy, ix + isize, iy + isize, AxiomPalette.PANEL_DARK);
        } else {
            canvas.drawItemIcon(itemPayload, ix, iy, isize);
        }
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (!isEnabled()) {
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
