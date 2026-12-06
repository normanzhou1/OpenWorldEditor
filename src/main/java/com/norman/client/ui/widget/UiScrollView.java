package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiScrollEvent;

/**
 * Vertical scrollable container with scissor clipping, mouse wheel scrolling, and draggable
 * 4px scrollbar thumb.
 */
public class UiScrollView extends UiNode {

    private static final float SCROLLBAR_WIDTH = 4.0f;
    private static final float SCROLL_STEP = 18.0f;

    private final UiBox content = UiBox.column();
    private float scrollY = 0.0f;
    private float contentHeight = 0.0f;
    private boolean draggingThumb = false;
    private float dragStartMouseY = 0.0f;
    private float dragStartScrollY = 0.0f;

    public UiScrollView() {
        setDirection(UiDirection.COLUMN);
        content.setWidthPercent(100);
        super.add(content);
    }

    public UiBox content() {
        return content;
    }

    public float scrollY() {
        return scrollY;
    }

    public void setScrollY(float scrollY) {
        this.scrollY = clampScroll(scrollY);
    }

    public void scrollToTop() {
        this.scrollY = 0.0f;
    }

    @Override
    public void measure(UiCanvas canvas, float availW, float availH) {
        if (!isVisible()) {
            setMeasuredSize(0.0f, 0.0f);
            return;
        }
        float ownW = resolveAxisSize(widthSpec(), availW, availW);
        float ownH = resolveAxisSize(heightSpec(), availH, availH);
        float innerW = Math.max(1.0f, ownW - padding().horizontal() - SCROLLBAR_WIDTH - 2.0f);
        content.measure(canvas, innerW, availH);
        contentHeight = content.measuredHeight();
        setMeasuredSize(ownW, ownH);
    }

    @Override
    protected void layoutChildren(UiCanvas canvas) {
        UiRect b = bounds();
        float innerW = Math.max(1.0f, b.width() - padding().horizontal() - SCROLLBAR_WIDTH - 2.0f);
        float innerH = Math.max(1.0f, b.height() - padding().vertical());
        content.measure(canvas, innerW, innerH);
        contentHeight = content.measuredHeight();
        scrollY = clampScroll(scrollY);
        content.layout(canvas, b.x() + padding().left(), b.y() + padding().top() - scrollY, innerW, contentHeight);
    }

    @Override
    public void render(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        if (!isVisible() || bounds().isEmpty()) {
            return;
        }
        UiRect b = bounds();
        if ((backgroundColor() & 0xFF000000) != 0) {
            canvas.fillRect(b.x(), b.y(), b.right(), b.bottom(), backgroundColor());
        }
        if ((borderColor() & 0xFF000000) != 0) {
            canvas.drawOutline(b.x(), b.y(), b.width(), b.height(), borderColor());
        }

        canvas.pushScissor(b.x(), b.y(), b.width(), b.height());
        content.render(canvas, mouseX, mouseY, partialTick);
        canvas.popScissor();

        float viewH = Math.max(1.0f, b.height() - padding().vertical());
        if (contentHeight > viewH + 0.5f) {
            UiRect track = scrollbarTrackRect();
            canvas.fillRect(track.x(), track.y(), track.right(), track.bottom(), 0xFF1A1A1A);
            UiRect thumb = scrollbarThumbRect(track, viewH);
            int thumbColor = (draggingThumb || thumb.contains(mouseX, mouseY)) ? AxiomPalette.ACCENT : 0xFF555555;
            canvas.fillRect(thumb.x(), thumb.y(), thumb.right(), thumb.bottom(), thumbColor);
        }
    }

    @Override
    public UiNode hitTest(float x, float y) {
        if (!isVisible() || !isHitTestable() || !bounds().contains(x, y)) {
            return null;
        }
        float viewH = Math.max(1.0f, bounds().height() - padding().vertical());
        if (contentHeight > viewH + 0.5f && scrollbarTrackRect().contains(x, y)) {
            return this;
        }
        UiNode hit = content.hitTest(x, y);
        return hit != null ? hit : this;
    }

    @Override
    public boolean onMouseWheel(UiScrollEvent event) {
        if (!isEnabled() || !bounds().contains(event.x(), event.y())) {
            return false;
        }
        float maxScroll = maxScroll();
        if (maxScroll <= 0.0f) {
            return false;
        }
        scrollY = clampScroll(scrollY - (float) (event.deltaY() * SCROLL_STEP));
        return true;
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (!isEnabled() || event.button() != UiKeyCodes.MOUSE_LEFT) {
            return false;
        }
        float viewH = Math.max(1.0f, bounds().height() - padding().vertical());
        if (contentHeight <= viewH + 0.5f) {
            return false;
        }
        UiRect track = scrollbarTrackRect();
        if (track.contains(event.x(), event.y())) {
            UiRect thumb = scrollbarThumbRect(track, viewH);
            if (!thumb.contains(event.x(), event.y())) {
                float ratio = (event.y() - track.y() - thumb.height() * 0.5f) / Math.max(1.0f, track.height() - thumb.height());
                scrollY = clampScroll(ratio * maxScroll());
            }
            draggingThumb = true;
            dragStartMouseY = event.y();
            dragStartScrollY = scrollY;
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseDrag(UiMouseEvent event, double dragX, double dragY) {
        if (!draggingThumb) {
            return false;
        }
        UiRect track = scrollbarTrackRect();
        float viewH = Math.max(1.0f, bounds().height() - padding().vertical());
        UiRect thumb = scrollbarThumbRect(track, viewH);
        float travel = Math.max(1.0f, track.height() - thumb.height());
        float delta = event.y() - dragStartMouseY;
        scrollY = clampScroll(dragStartScrollY + (delta / travel) * maxScroll());
        return true;
    }

    @Override
    public boolean onMouseUp(UiMouseEvent event) {
        if (draggingThumb) {
            draggingThumb = false;
            return true;
        }
        return false;
    }

    private float maxScroll() {
        float viewH = Math.max(1.0f, bounds().height() - padding().vertical());
        return Math.max(0.0f, contentHeight - viewH);
    }

    private float clampScroll(float v) {
        return Math.max(0.0f, Math.min(maxScroll(), v));
    }

    private UiRect scrollbarTrackRect() {
        UiRect b = bounds();
        return new UiRect(b.right() - SCROLLBAR_WIDTH - 1.0f, b.y() + 1.0f, SCROLLBAR_WIDTH, Math.max(4.0f, b.height() - 2.0f));
    }

    private UiRect scrollbarThumbRect(UiRect track, float viewH) {
        float ratio = Math.min(1.0f, viewH / Math.max(1.0f, contentHeight));
        float thumbH = Math.max(16.0f, track.height() * ratio);
        float maxS = maxScroll();
        float scrollFrac = maxS <= 0.0f ? 0.0f : (scrollY / maxS);
        float thumbY = track.y() + scrollFrac * Math.max(0.0f, track.height() - thumbH);
        return new UiRect(track.x(), thumbY, track.width(), thumbH);
    }
}
