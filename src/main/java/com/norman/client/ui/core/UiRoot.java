package com.norman.client.ui.core;

import com.norman.client.ui.widget.UiFloatingWindow;
import com.norman.client.ui.widget.UiModalDialog;
import com.norman.client.ui.widget.UiTextInput;

import java.util.ArrayList;
import java.util.List;

/**
 * Top-level UI tree root managing layered overlays (workspace, floating windows, popups, modals),
 * focus, hover, pointer capture, and tooltips.
 */
public class UiRoot extends UiNode {

    private final UiPlatform platform;
    private UiNode workspaceRoot;
    private final List<UiFloatingWindow> floatingWindows = new ArrayList<>();
    private UiNode activePopup;
    private Runnable onPopupDismissed;
    private UiModalDialog activeModal;

    private UiNode hoveredNode;
    private UiNode focusedNode;
    private UiNode capturedNode;
    private int capturedButton = -1;

    private float screenWidth = 960.0f;
    private float screenHeight = 540.0f;
    private UiCanvas lastCanvas;
    private boolean layoutDirty = true;

    public UiRoot(UiPlatform platform) {
        this.platform = platform;
    }

    public UiPlatform platform() {
        return platform;
    }

    public float screenWidth() {
        return screenWidth;
    }

    public float screenHeight() {
        return screenHeight;
    }

    public UiNode workspaceRoot() {
        return workspaceRoot;
    }

    public void setWorkspaceRoot(UiNode workspaceRoot) {
        if (this.workspaceRoot != null) {
            remove(this.workspaceRoot);
        }
        this.workspaceRoot = workspaceRoot;
        if (workspaceRoot != null) {
            add(workspaceRoot);
        }
        invalidateLayout();
    }

    public void addFloatingWindow(UiFloatingWindow window) {
        if (window == null) {
            return;
        }
        if (!floatingWindows.contains(window)) {
            floatingWindows.add(window);
            add(window);
        } else {
            bringToFront(window);
        }
        invalidateLayout();
    }

    public void removeFloatingWindow(UiFloatingWindow window) {
        if (window != null && floatingWindows.remove(window)) {
            remove(window);
            clearTransientReferencesInSubtree(window);
            invalidateLayout();
        }
    }

    public void bringToFront(UiFloatingWindow window) {
        if (window != null && floatingWindows.remove(window)) {
            floatingWindows.add(window);
        }
    }

    public List<UiFloatingWindow> floatingWindows() {
        return List.copyOf(floatingWindows);
    }

    public void showPopup(UiNode popup, Runnable onDismissed) {
        dismissPopup();
        this.activePopup = popup;
        this.onPopupDismissed = onDismissed;
        if (popup != null) {
            add(popup);
        }
        invalidateLayout();
    }

    public void dismissPopup() {
        if (activePopup != null) {
            UiNode old = activePopup;
            Runnable cb = onPopupDismissed;
            activePopup = null;
            onPopupDismissed = null;
            remove(old);
            clearTransientReferencesInSubtree(old);
            if (cb != null) {
                cb.run();
            }
            invalidateLayout();
        }
    }

    public UiNode activePopup() {
        return activePopup;
    }

    public void showModal(UiModalDialog modal) {
        closeModal();
        dismissPopup();
        this.activeModal = modal;
        if (modal != null) {
            add(modal);
        }
        invalidateLayout();
    }

    public void closeModal() {
        if (activeModal != null) {
            UiModalDialog old = activeModal;
            activeModal = null;
            remove(old);
            clearTransientReferencesInSubtree(old);
            invalidateLayout();
        }
    }

    public UiModalDialog activeModal() {
        return activeModal;
    }

    public boolean isModalOpen() {
        return activeModal != null && activeModal.isVisible();
    }

    public UiNode hoveredNode() {
        return hoveredNode;
    }

    public UiNode focusedNode() {
        return focusedNode;
    }

    public UiNode capturedNode() {
        return capturedNode;
    }

    public void setFocusedNode(UiNode node) {
        if (node != null && (!node.isFocusable() || !node.isEnabled() || !node.isVisibleInHierarchy())) {
            node = null;
        }
        if (focusedNode == node) {
            return;
        }
        UiNode prev = focusedNode;
        focusedNode = node;
        if (prev != null) {
            prev.onFocusLost();
        }
        if (focusedNode != null) {
            focusedNode.onFocusGained();
        }
    }

    public boolean isTextInputFocused() {
        return focusedNode instanceof UiTextInput input
                && input.isVisibleInHierarchy()
                && input.isEnabled();
    }

    public UiTextInput focusedTextInput() {
        return isTextInputFocused() ? (UiTextInput) focusedNode : null;
    }

    public void invalidateLayout() {
        this.layoutDirty = true;
    }

    public void resize(float width, float height) {
        this.screenWidth = Math.max(1.0f, width);
        this.screenHeight = Math.max(1.0f, height);
        invalidateLayout();
        if (lastCanvas != null) {
            ensureLayout(lastCanvas);
        }
    }

    public void ensureLayout(UiCanvas canvas) {
        if (canvas != null) {
            this.lastCanvas = canvas;
        }
        if (canvas == null) {
            return;
        }
        measure(canvas, screenWidth, screenHeight);
        layout(canvas, 0.0f, 0.0f, screenWidth, screenHeight);
        layoutDirty = false;
    }

    @Override
    protected void layoutChildren(UiCanvas canvas) {
        if (workspaceRoot != null && workspaceRoot.isVisible()) {
            workspaceRoot.measure(canvas, screenWidth, screenHeight);
            workspaceRoot.layout(canvas, 0.0f, 0.0f, screenWidth, screenHeight);
        }
        for (UiFloatingWindow win : floatingWindows) {
            if (!win.isVisible()) {
                continue;
            }
            win.clampToScreen(screenWidth, screenHeight);
            win.measure(canvas, screenWidth, screenHeight);
            float w = win.widthSpec().isFixed() ? win.widthSpec().value() : win.measuredWidth();
            float h = win.heightSpec().isFixed() ? win.heightSpec().value() : win.measuredHeight();
            win.layout(canvas, win.absX(), win.absY(), w, h);
        }
        if (activePopup != null && activePopup.isVisible()) {
            activePopup.measure(canvas, screenWidth, screenHeight);
            float pw = activePopup.widthSpec().isFixed() ? activePopup.widthSpec().value() : activePopup.measuredWidth();
            float ph = activePopup.heightSpec().isFixed() ? activePopup.heightSpec().value() : activePopup.measuredHeight();
            float px = Math.max(0.0f, Math.min(activePopup.absX(), screenWidth - pw));
            float py = Math.max(0.0f, Math.min(activePopup.absY(), screenHeight - ph));
            activePopup.layout(canvas, px, py, pw, ph);
        }
        if (activeModal != null && activeModal.isVisible()) {
            activeModal.measure(canvas, screenWidth, screenHeight);
            activeModal.layout(canvas, 0.0f, 0.0f, screenWidth, screenHeight);
        }
    }

    @Override
    public void render(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        this.lastCanvas = canvas;
        ensureLayout(canvas);
        updateHover(mouseX, mouseY);

        if (workspaceRoot != null && workspaceRoot.isVisible()) {
            workspaceRoot.render(canvas, mouseX, mouseY, partialTick);
        }
        for (UiFloatingWindow win : floatingWindows) {
            if (win.isVisible()) {
                win.render(canvas, mouseX, mouseY, partialTick);
            }
        }
        if (activePopup != null && activePopup.isVisible()) {
            activePopup.render(canvas, mouseX, mouseY, partialTick);
        }
        if (activeModal != null && activeModal.isVisible()) {
            activeModal.render(canvas, mouseX, mouseY, partialTick);
        }

        if (hoveredNode != null) {
            List<String> tooltip = findTooltipFrom(hoveredNode);
            if (!tooltip.isEmpty()) {
                canvas.setTooltip(tooltip, mouseX, mouseY);
            }
        }
    }

    private List<String> findTooltipFrom(UiNode node) {
        UiNode cur = node;
        while (cur != null && cur != this) {
            List<String> lines = cur.resolveTooltip();
            if (lines != null && !lines.isEmpty()) {
                return lines;
            }
            cur = cur.parent();
        }
        return List.of();
    }

    private void updateHover(float mouseX, float mouseY) {
        if (capturedNode != null) {
            hoveredNode = capturedNode;
            return;
        }
        hoveredNode = hitTestTopLayers(mouseX, mouseY);
    }

    public UiNode hitTestTopLayers(float x, float y) {
        if (activeModal != null && activeModal.isVisible()) {
            return activeModal.hitTest(x, y);
        }
        if (activePopup != null && activePopup.isVisible()) {
            UiNode popupHit = activePopup.hitTest(x, y);
            if (popupHit != null) {
                return popupHit;
            }
        }
        for (int i = floatingWindows.size() - 1; i >= 0; i--) {
            UiFloatingWindow win = floatingWindows.get(i);
            if (win.isVisible()) {
                UiNode hit = win.hitTest(x, y);
                if (hit != null) {
                    return hit;
                }
            }
        }
        if (workspaceRoot != null && workspaceRoot.isVisible()) {
            return workspaceRoot.hitTest(x, y);
        }
        return null;
    }

    public boolean dispatchMouseDown(UiMouseEvent event) {
        if (lastCanvas != null && layoutDirty) {
            ensureLayout(lastCanvas);
        }
        if (activeModal != null && activeModal.isVisible()) {
            UiNode target = activeModal.hitTest(event.x(), event.y());
            return dispatchMouseDownToTarget(target, event);
        }
        if (activePopup != null && activePopup.isVisible()) {
            UiNode popupHit = activePopup.hitTest(event.x(), event.y());
            if (popupHit != null) {
                return dispatchMouseDownToTarget(popupHit, event);
            }
            dismissPopup();
            return true;
        }
        for (int i = floatingWindows.size() - 1; i >= 0; i--) {
            UiFloatingWindow win = floatingWindows.get(i);
            if (win.isVisible()) {
                UiNode hit = win.hitTest(event.x(), event.y());
                if (hit != null) {
                    bringToFront(win);
                    return dispatchMouseDownToTarget(hit, event);
                }
            }
        }
        if (workspaceRoot != null && workspaceRoot.isVisible()) {
            UiNode hit = workspaceRoot.hitTest(event.x(), event.y());
            return dispatchMouseDownToTarget(hit, event);
        }
        setFocusedNode(null);
        return false;
    }

    private boolean dispatchMouseDownToTarget(UiNode target, UiMouseEvent event) {
        UiNode focusTarget = findFocusableAncestor(target);
        setFocusedNode(focusTarget);

        UiNode cur = target;
        while (cur != null && cur != this) {
            if (cur.isEnabled() && cur.onMouseDown(event)) {
                capturedNode = cur;
                capturedButton = event.button();
                invalidateLayout();
                return true;
            }
            cur = cur.parent();
        }
        return false;
    }

    private UiNode findFocusableAncestor(UiNode node) {
        UiNode cur = node;
        while (cur != null && cur != this) {
            if (cur.isFocusable() && cur.isEnabled() && cur.isVisibleInHierarchy()) {
                return cur;
            }
            cur = cur.parent();
        }
        return null;
    }

    public boolean dispatchMouseDrag(UiMouseEvent event, double dragX, double dragY) {
        if (capturedNode != null) {
            boolean handled = capturedNode.onMouseDrag(event, dragX, dragY);
            invalidateLayout();
            return handled;
        }
        return false;
    }

    public boolean dispatchMouseUp(UiMouseEvent event) {
        if (capturedNode != null) {
            UiNode target = capturedNode;
            if (event.button() == capturedButton || capturedButton < 0) {
                capturedNode = null;
                capturedButton = -1;
            }
            boolean handled = target.onMouseUp(event);
            invalidateLayout();
            return handled;
        }
        UiNode hit = hitTestTopLayers(event.x(), event.y());
        UiNode cur = hit;
        while (cur != null && cur != this) {
            if (cur.isEnabled() && cur.onMouseUp(event)) {
                invalidateLayout();
                return true;
            }
            cur = cur.parent();
        }
        return false;
    }

    public void dispatchMouseMove(float mouseX, float mouseY) {
        if (capturedNode != null && capturedButton == UiKeyCodes.MOUSE_LEFT && platform != null && !platform.isLeftMouseDown()) {
            UiNode lost = capturedNode;
            capturedNode = null;
            capturedButton = -1;
            lost.onMouseUp(new UiMouseEvent(mouseX, mouseY, UiKeyCodes.MOUSE_LEFT, 0, false));
        }
        updateHover(mouseX, mouseY);
        if (capturedNode != null) {
            capturedNode.onMouseMove(mouseX, mouseY);
            return;
        }
        if (hoveredNode != null) {
            UiNode cur = hoveredNode;
            while (cur != null && cur != this) {
                cur.onMouseMove(mouseX, mouseY);
                cur = cur.parent();
            }
        }
    }

    public boolean dispatchMouseWheel(UiScrollEvent event) {
        if (activeModal != null && activeModal.isVisible()) {
            UiNode hit = activeModal.hitTest(event.x(), event.y());
            return bubbleWheel(hit, event);
        }
        if (activePopup != null && activePopup.isVisible()) {
            UiNode hit = activePopup.hitTest(event.x(), event.y());
            if (hit != null) {
                return bubbleWheel(hit, event);
            }
        }
        UiNode hit = hitTestTopLayers(event.x(), event.y());
        return bubbleWheel(hit, event);
    }

    private boolean bubbleWheel(UiNode target, UiScrollEvent event) {
        UiNode cur = target;
        while (cur != null && cur != this) {
            if (cur.isEnabled() && cur.onMouseWheel(event)) {
                return true;
            }
            cur = cur.parent();
        }
        return false;
    }

    public boolean dispatchKeyPressed(UiKeyEvent event) {
        if (activeModal != null && activeModal.isVisible()) {
            if (focusedNode != null && isDescendantOf(focusedNode, activeModal) && focusedNode.onKeyPressed(event)) {
                return true;
            }
            return activeModal.onKeyPressed(event);
        }
        if (focusedNode != null && focusedNode.isVisibleInHierarchy() && focusedNode.isEnabled()) {
            if (focusedNode.onKeyPressed(event)) {
                return true;
            }
        }
        if (event.keyCode() == UiKeyCodes.KEY_ESCAPE && activePopup != null) {
            dismissPopup();
            return true;
        }
        return false;
    }

    public boolean dispatchKeyReleased(UiKeyEvent event) {
        if (focusedNode != null && focusedNode.isVisibleInHierarchy() && focusedNode.isEnabled()) {
            return focusedNode.onKeyReleased(event);
        }
        return false;
    }

    public boolean dispatchCharTyped(UiCharEvent event) {
        if (focusedNode != null && focusedNode.isVisibleInHierarchy() && focusedNode.isEnabled()) {
            return focusedNode.onCharTyped(event);
        }
        return false;
    }

    @Override
    public void tick() {
        if (workspaceRoot != null) {
            workspaceRoot.tick();
        }
        for (int i = 0; i < floatingWindows.size(); i++) {
            UiFloatingWindow w = floatingWindows.get(i);
            if (w.isVisible()) {
                w.tick();
            }
        }
        if (activePopup != null && activePopup.isVisible()) {
            activePopup.tick();
        }
        if (activeModal != null && activeModal.isVisible()) {
            activeModal.tick();
        }
    }

    private boolean isDescendantOf(UiNode node, UiNode ancestor) {
        UiNode cur = node;
        while (cur != null) {
            if (cur == ancestor) {
                return true;
            }
            cur = cur.parent();
        }
        return false;
    }

    private void clearTransientReferencesInSubtree(UiNode root) {
        if (hoveredNode != null && isDescendantOf(hoveredNode, root)) {
            hoveredNode = null;
        }
        if (focusedNode != null && isDescendantOf(focusedNode, root)) {
            focusedNode = null;
        }
        if (capturedNode != null && isDescendantOf(capturedNode, root)) {
            capturedNode = null;
            capturedButton = -1;
        }
    }
}
