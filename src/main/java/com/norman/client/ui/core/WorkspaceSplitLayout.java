package com.norman.client.ui.core;

import java.util.function.Consumer;

/**
 * Fixed Axiom-style workspace layout:
 * top menu bar (16px), middle 3 columns (left / center / right) with draggable splitters,
 * and bottom status bar with draggable splitter.
 */
public class WorkspaceSplitLayout extends UiNode {

    private static final float TOP_BAR_HEIGHT = 16.0f;
    private static final float SPLITTER_HALF_HIT = 2.5f;
    private static final float MIN_LEFT_RATIO = 0.08f;
    private static final float MAX_LEFT_RATIO = 0.22f;
    private static final float MIN_RIGHT_RATIO = 0.10f;
    private static final float MAX_RIGHT_RATIO = 0.26f;
    private static final float MIN_STATUS_HEIGHT = 16.0f;
    private static final float MAX_STATUS_HEIGHT = 32.0f;

    private enum DragTarget {
        NONE,
        LEFT_SPLITTER,
        RIGHT_SPLITTER,
        BOTTOM_SPLITTER
    }

    private float leftRatio = 0.12f;
    private float rightRatio = 0.13f;
    private float statusHeight = 18.0f;

    private UiNode topBar;
    private UiNode leftPane;
    private UiNode centerPane;
    private UiNode rightPane;
    private UiNode bottomBar;

    private UiRect leftSplitterRect = UiRect.EMPTY;
    private UiRect rightSplitterRect = UiRect.EMPTY;
    private UiRect bottomSplitterRect = UiRect.EMPTY;

    private DragTarget dragTarget = DragTarget.NONE;
    private Consumer<UiRect> onCenterBoundsChanged;

    public WorkspaceSplitLayout() {
        setWidthPercent(100);
        setHeightPercent(100);
    }

    public void setSlots(UiNode topBar, UiNode leftPane, UiNode centerPane, UiNode rightPane, UiNode bottomBar) {
        clearChildren();
        this.topBar = topBar;
        this.leftPane = leftPane;
        this.centerPane = centerPane;
        this.rightPane = rightPane;
        this.bottomBar = bottomBar;
        addAll(topBar, leftPane, centerPane, rightPane, bottomBar);
    }

    public void setOnCenterBoundsChanged(Consumer<UiRect> callback) {
        this.onCenterBoundsChanged = callback;
    }

    public float leftRatio() {
        return leftRatio;
    }

    public float rightRatio() {
        return rightRatio;
    }

    public float statusHeight() {
        return statusHeight;
    }

    public void setRatios(float leftRatio, float rightRatio, float statusHeight) {
        this.leftRatio = clamp(leftRatio, MIN_LEFT_RATIO, MAX_LEFT_RATIO);
        this.rightRatio = clamp(rightRatio, MIN_RIGHT_RATIO, MAX_RIGHT_RATIO);
        this.statusHeight = clamp(statusHeight, MIN_STATUS_HEIGHT, MAX_STATUS_HEIGHT);
    }

    @Override
    public void measure(UiCanvas canvas, float availW, float availH) {
        setMeasuredSize(availW, availH);
        if (topBar != null) {
            topBar.measure(canvas, availW, TOP_BAR_HEIGHT);
        }
        float midH = Math.max(40.0f, availH - TOP_BAR_HEIGHT - statusHeight);
        float leftW = Math.round(availW * leftRatio);
        float rightW = Math.round(availW * rightRatio);
        float centerW = Math.max(40.0f, availW - leftW - rightW);
        if (leftPane != null) {
            leftPane.measure(canvas, leftW, midH);
        }
        if (centerPane != null) {
            centerPane.measure(canvas, centerW, midH);
        }
        if (rightPane != null) {
            rightPane.measure(canvas, rightW, midH);
        }
        if (bottomBar != null) {
            bottomBar.measure(canvas, availW, statusHeight);
        }
    }

    @Override
    protected void layoutChildren(UiCanvas canvas) {
        float x = bounds().x();
        float y = bounds().y();
        float w = bounds().width();
        float h = bounds().height();

        float topH = Math.min(TOP_BAR_HEIGHT, h);
        float botH = clamp(statusHeight, MIN_STATUS_HEIGHT, Math.min(MAX_STATUS_HEIGHT, Math.max(MIN_STATUS_HEIGHT, h - topH - 40.0f)));
        float midH = Math.max(0.0f, h - topH - botH);

        float leftW = Math.round(w * leftRatio);
        float rightW = Math.round(w * rightRatio);
        float centerW = Math.max(0.0f, w - leftW - rightW);

        if (topBar != null) {
            topBar.layout(canvas, x, y, w, topH);
        }
        float midY = y + topH;
        if (leftPane != null) {
            leftPane.layout(canvas, x, midY, leftW, midH);
        }
        if (centerPane != null) {
            centerPane.layout(canvas, x + leftW, midY, centerW, midH);
            if (onCenterBoundsChanged != null) {
                onCenterBoundsChanged.accept(centerPane.bounds());
            }
        }
        if (rightPane != null) {
            rightPane.layout(canvas, x + leftW + centerW, midY, rightW, midH);
        }
        if (bottomBar != null) {
            bottomBar.layout(canvas, x, midY + midH, w, botH);
        }

        leftSplitterRect = new UiRect(x + leftW - SPLITTER_HALF_HIT, midY, SPLITTER_HALF_HIT * 2.0f, midH);
        rightSplitterRect = new UiRect(x + leftW + centerW - SPLITTER_HALF_HIT, midY, SPLITTER_HALF_HIT * 2.0f, midH);
        bottomSplitterRect = new UiRect(x, midY + midH - SPLITTER_HALF_HIT, w, SPLITTER_HALF_HIT * 2.0f);
    }

    @Override
    public UiNode hitTest(float x, float y) {
        if (!isVisible() || !isHitTestable() || !bounds().contains(x, y)) {
            return null;
        }
        if (leftSplitterRect.contains(x, y) || rightSplitterRect.contains(x, y) || bottomSplitterRect.contains(x, y)) {
            return this;
        }
        return super.hitTest(x, y);
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (event.button() != UiKeyCodes.MOUSE_LEFT) {
            return false;
        }
        if (leftSplitterRect.contains(event.x(), event.y())) {
            dragTarget = DragTarget.LEFT_SPLITTER;
            return true;
        }
        if (rightSplitterRect.contains(event.x(), event.y())) {
            dragTarget = DragTarget.RIGHT_SPLITTER;
            return true;
        }
        if (bottomSplitterRect.contains(event.x(), event.y())) {
            dragTarget = DragTarget.BOTTOM_SPLITTER;
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseDrag(UiMouseEvent event, double dragX, double dragY) {
        if (dragTarget == DragTarget.NONE) {
            return false;
        }
        float w = Math.max(1.0f, bounds().width());
        float h = Math.max(1.0f, bounds().height());
        switch (dragTarget) {
            case LEFT_SPLITTER -> {
                float rel = (event.x() - bounds().x()) / w;
                leftRatio = clamp(rel, MIN_LEFT_RATIO, MAX_LEFT_RATIO);
            }
            case RIGHT_SPLITTER -> {
                float rel = (bounds().right() - event.x()) / w;
                rightRatio = clamp(rel, MIN_RIGHT_RATIO, MAX_RIGHT_RATIO);
            }
            case BOTTOM_SPLITTER -> {
                float newH = bounds().bottom() - event.y();
                statusHeight = clamp(newH, MIN_STATUS_HEIGHT, Math.min(MAX_STATUS_HEIGHT, h - TOP_BAR_HEIGHT - 40.0f));
            }
            default -> {
            }
        }
        return true;
    }

    @Override
    public boolean onMouseUp(UiMouseEvent event) {
        if (dragTarget != DragTarget.NONE) {
            dragTarget = DragTarget.NONE;
            return true;
        }
        return false;
    }

    @Override
    protected void renderOverlay(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        int activeColor = 0xFF5B8FCC;
        if (dragTarget == DragTarget.LEFT_SPLITTER || leftSplitterRect.contains(mouseX, mouseY)) {
            canvas.fillRect(leftSplitterRect.x() + 1.5f, leftSplitterRect.y(),
                    leftSplitterRect.x() + 3.5f, leftSplitterRect.bottom(), activeColor);
        } else if (dragTarget == DragTarget.RIGHT_SPLITTER || rightSplitterRect.contains(mouseX, mouseY)) {
            canvas.fillRect(rightSplitterRect.x() + 1.5f, rightSplitterRect.y(),
                    rightSplitterRect.x() + 3.5f, rightSplitterRect.bottom(), activeColor);
        } else if (dragTarget == DragTarget.BOTTOM_SPLITTER || bottomSplitterRect.contains(mouseX, mouseY)) {
            canvas.fillRect(bottomSplitterRect.x(), bottomSplitterRect.y() + 1.5f,
                    bottomSplitterRect.right(), bottomSplitterRect.y() + 3.5f, activeColor);
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
