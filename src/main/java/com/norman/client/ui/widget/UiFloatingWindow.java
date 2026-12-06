package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiPlatform;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiRoot;

import java.util.function.BiConsumer;

/**
 * Non-modal draggable & optionally resizable floating window.
 * Resize release is guarded in both onMouseUp and onMouseMove (platform left-button check)
 * so the resize grip can never stick to the cursor.
 */
public class UiFloatingWindow extends UiBox {

    private static final float TITLE_BAR_HEIGHT = 16.0f;
    private static final float RESIZE_GRIP_SIZE = 12.0f;

    private final UiBox titleBar;
    private final UiLabel titleLabel;
    private final UiBox headerExtras;
    private final UiButton closeButton;
    private final UiBox contentContainer;

    private boolean resizable = false;
    private float minWinWidth = 200.0f;
    private float maxWinWidth = 800.0f;
    private float minWinHeight = 140.0f;
    private float maxWinHeight = 600.0f;

    private boolean draggingMove = false;
    private float dragOffsetX = 0.0f;
    private float dragOffsetY = 0.0f;

    private boolean draggingResize = false;
    private float resizeStartMouseX = 0.0f;
    private float resizeStartMouseY = 0.0f;
    private float resizeStartW = 0.0f;
    private float resizeStartH = 0.0f;

    private BiConsumer<Float, Float> onMoved;
    private BiConsumer<Float, Float> onResized;
    private Runnable onCloseRequested;

    public UiFloatingWindow(String title, float x, float y, float width, float height) {
        setAbsolutePos(x, y);
        setWidth(width);
        setHeight(height);
        setDirection(UiDirection.COLUMN);
        setPadding(UiInsets.all(1.0f));
        setBackgroundColor(AxiomPalette.BORDER);

        titleLabel = new UiLabel(title, AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
        titleLabel.setWidthFlex(1.0f);
        titleLabel.setHeightPercent(100);

        headerExtras = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
        headerExtras.setHeightPercent(100);

        closeButton = new UiButton("×", this::requestClose);
        closeButton.setWidth(14.0f);
        closeButton.setHeight(12.0f);
        closeButton.setTextScale(AxiomPalette.SCALE_BODY);
        closeButton.setColors(AxiomPalette.HEADER, AxiomPalette.DANGER, AxiomPalette.DANGER_PRESSED);

        titleBar = new UiBox() {
            @Override
            public boolean onMouseDown(UiMouseEvent event) {
                if (event.button() == UiKeyCodes.MOUSE_LEFT) {
                    draggingMove = true;
                    dragOffsetX = event.x() - UiFloatingWindow.this.absX();
                    dragOffsetY = event.y() - UiFloatingWindow.this.absY();
                    return true;
                }
                return false;
            }

            @Override
            public boolean onMouseDrag(UiMouseEvent event, double dragX, double dragY) {
                if (!draggingMove) {
                    return false;
                }
                moveTo(event.x() - dragOffsetX, event.y() - dragOffsetY);
                return true;
            }

            @Override
            public boolean onMouseUp(UiMouseEvent event) {
                if (draggingMove) {
                    draggingMove = false;
                    return true;
                }
                return false;
            }

            @Override
            public void onMouseMove(float mouseX, float mouseY) {
                if (draggingMove && !isPlatformLeftButtonDown()) {
                    draggingMove = false;
                }
            }
        };
        titleBar.setWidthPercent(100);
        titleBar.setHeight(TITLE_BAR_HEIGHT);
        titleBar.setDirection(UiDirection.ROW);
        titleBar.setCrossAlign(UiAlign.CENTER);
        titleBar.setPadding(UiInsets.symmetric(0.0f, 4.0f));
        titleBar.setGap(4.0f);
        titleBar.setBackgroundColor(AxiomPalette.HEADER);
        titleBar.addAll(titleLabel, headerExtras, closeButton);

        contentContainer = UiBox.column().pad(4.0f).gap(3.0f).bg(AxiomPalette.PANEL);
        contentContainer.setWidthPercent(100);
        contentContainer.setHeightFlex(1.0f);

        addAll(titleBar, contentContainer);
    }

    public UiFloatingWindow setTitle(String title) {
        titleLabel.setText(title);
        return this;
    }

    public UiBox headerExtras() {
        return headerExtras;
    }

    public UiBox content() {
        return contentContainer;
    }

    public UiFloatingWindow setResizable(boolean resizable, float minW, float maxW, float minH, float maxH) {
        this.resizable = resizable;
        this.minWinWidth = minW;
        this.maxWinWidth = maxW;
        this.minWinHeight = minH;
        this.maxWinHeight = maxH;
        return this;
    }

    public UiFloatingWindow setOnMoved(BiConsumer<Float, Float> onMoved) {
        this.onMoved = onMoved;
        return this;
    }

    public UiFloatingWindow setOnResized(BiConsumer<Float, Float> onResized) {
        this.onResized = onResized;
        return this;
    }

    public UiFloatingWindow setOnCloseRequested(Runnable onCloseRequested) {
        this.onCloseRequested = onCloseRequested;
        return this;
    }

    public void requestClose() {
        draggingMove = false;
        draggingResize = false;
        if (onCloseRequested != null) {
            onCloseRequested.run();
        } else {
            setVisible(false);
        }
    }

    public void clampToScreen(float screenW, float screenH) {
        float curW = widthSpec().isFixed() ? widthSpec().value() : measuredWidth();
        float curH = heightSpec().isFixed() ? heightSpec().value() : measuredHeight();
        if (resizable) {
            float clampedW = clamp(curW, minWinWidth, Math.min(maxWinWidth, Math.max(minWinWidth, screenW - 8.0f)));
            float clampedH = clamp(curH, minWinHeight, Math.min(maxWinHeight, Math.max(minWinHeight, screenH - 8.0f)));
            if (Math.abs(clampedW - curW) > 0.5f || Math.abs(clampedH - curH) > 0.5f) {
                setWidth(clampedW);
                setHeight(clampedH);
                curW = clampedW;
                curH = clampedH;
            }
        }
        float maxX = Math.max(0.0f, screenW - Math.max(40.0f, curW));
        float maxY = Math.max(0.0f, screenH - Math.max(40.0f, curH));
        float nx = clamp(absX(), 0.0f, maxX);
        float ny = clamp(absY(), 0.0f, maxY);
        setAbsolutePos(nx, ny);
    }

    private void moveTo(float x, float y) {
        UiRoot root = findRoot();
        float maxX = root != null ? Math.max(0.0f, root.screenWidth() - bounds().width()) : Float.MAX_VALUE;
        float maxY = root != null ? Math.max(0.0f, root.screenHeight() - bounds().height()) : Float.MAX_VALUE;
        float nx = clamp(x, 0.0f, maxX);
        float ny = clamp(y, 0.0f, maxY);
        setAbsolutePos(nx, ny);
        if (onMoved != null) {
            onMoved.accept(nx, ny);
        }
    }

    private UiRect resizeGripRect() {
        UiRect b = bounds();
        return new UiRect(b.right() - RESIZE_GRIP_SIZE, b.bottom() - RESIZE_GRIP_SIZE, RESIZE_GRIP_SIZE, RESIZE_GRIP_SIZE);
    }

    @Override
    public UiNode hitTest(float x, float y) {
        if (!isVisible() || !isHitTestable() || !bounds().contains(x, y)) {
            return null;
        }
        if (resizable && resizeGripRect().contains(x, y)) {
            return this;
        }
        return super.hitTest(x, y);
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (resizable && event.button() == UiKeyCodes.MOUSE_LEFT && resizeGripRect().contains(event.x(), event.y())) {
            draggingResize = true;
            resizeStartMouseX = event.x();
            resizeStartMouseY = event.y();
            resizeStartW = bounds().width();
            resizeStartH = bounds().height();
            return true;
        }
        // Consume clicks inside floating window body so they do not fall through to the 3D viewport
        return true;
    }

    @Override
    public boolean onMouseDrag(UiMouseEvent event, double dragX, double dragY) {
        if (!draggingResize) {
            return false;
        }
        if (!isPlatformLeftButtonDown()) {
            draggingResize = false;
            return false;
        }
        UiRoot root = findRoot();
        float maxW = root != null ? Math.min(maxWinWidth, root.screenWidth() - absX()) : maxWinWidth;
        float maxH = root != null ? Math.min(maxWinHeight, root.screenHeight() - absY()) : maxWinHeight;
        float nw = clamp(resizeStartW + (event.x() - resizeStartMouseX), minWinWidth, Math.max(minWinWidth, maxW));
        float nh = clamp(resizeStartH + (event.y() - resizeStartMouseY), minWinHeight, Math.max(minWinHeight, maxH));
        setWidth(nw);
        setHeight(nh);
        if (onResized != null) {
            onResized.accept(nw, nh);
        }
        return true;
    }

    @Override
    public boolean onMouseUp(UiMouseEvent event) {
        boolean handled = draggingResize || draggingMove;
        draggingResize = false;
        draggingMove = false;
        return handled;
    }

    @Override
    public void onMouseMove(float mouseX, float mouseY) {
        if ((draggingResize || draggingMove) && !isPlatformLeftButtonDown()) {
            draggingResize = false;
            draggingMove = false;
        }
    }

    @Override
    protected void renderOverlay(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        if (!resizable) {
            return;
        }
        UiRect g = resizeGripRect();
        int col = (draggingResize || g.contains(mouseX, mouseY)) ? AxiomPalette.ACCENT : AxiomPalette.TEXT_MUTED;
        canvas.fillTriangle(
                g.right() - 2.0f, g.bottom() - 2.0f,
                g.right() - 9.0f, g.bottom() - 2.0f,
                g.right() - 2.0f, g.bottom() - 9.0f,
                col);
    }

    private boolean isPlatformLeftButtonDown() {
        UiRoot root = findRoot();
        UiPlatform platform = root == null ? null : root.platform();
        return platform == null || platform.isLeftMouseDown();
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
