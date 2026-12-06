package com.norman.client.ui.editor;

import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTools;
import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiScrollEvent;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import net.minecraft.client.Minecraft;

/**
 * Center 3D viewport panel presenting the secondary world render and forwarding pointer events
 * to tools, blueprint preview, eyedropper, and camera gestures.
 */
public class ViewportPanel extends UiNode {

    public ViewportPanel() {
        setWidthPercent(100);
        setHeightFlex(1.0f);
    }

    @Override
    public void layout(UiCanvas canvas, float x, float y, float w, float h) {
        super.layout(canvas, x, y, w, h);
        int ix = Math.round(x);
        int iy = Math.round(y);
        int iw = Math.round(w);
        int ih = Math.round(h);
        if (iw >= 8 && ih >= 8) {
            EditorViewport.setPresentationRect(new EditorViewport.Rect(ix, iy, iw, ih));
        }
    }

    @Override
    protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        UiRect b = bounds();
        canvas.drawViewport(b.x(), b.y(), b.width(), b.height());
    }

    @Override
    protected void renderOverlay(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        if (EditorTools.active() == EditorTools.FRUSTUM_SELECT && EditorTools.FRUSTUM_SELECT.isDraggingBox()) {
            double[] r = EditorTools.FRUSTUM_SELECT.dragRect();
            float x = (float) r[0];
            float y = (float) r[1];
            float w = (float) r[2];
            float h = (float) r[3];
            if (w >= 2.0f && h >= 2.0f) {
                canvas.fillRect(x, y, x + w, y + h, 0x335B8FCC);
                canvas.drawOutline(x, y, w, h, 0xFF7CC8FF);
            }
        }
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        Minecraft client = Minecraft.getInstance();
        switch (event.button()) {
            case UiKeyCodes.MOUSE_LEFT -> {
                if (ClientBlockPalette.isEyedropperArmed()) {
                    ClientBlockPalette.pickFromWorld(client, event.x(), event.y());
                    ClientBlockPalette.disarmEyedropper();
                    return true;
                }
                if (ClientBlueprintPreview.isPreviewActive()) {
                    if (!ClientBlueprintPreview.onLeftDown(client, event.x(), event.y())) {
                        EditorCameraController.beginPan(client, event.x(), event.y());
                    }
                    return true;
                }
                return EditorTools.active().onLeftDown(client, event.x(), event.y());
            }
            case UiKeyCodes.MOUSE_MIDDLE -> {
                EditorCameraController.beginLook(client, event.x(), event.y());
                return true;
            }
            case UiKeyCodes.MOUSE_RIGHT -> {
                if (!ClientBlueprintPreview.isPreviewActive()
                        && EditorTools.active().onRightDown(client, event.x(), event.y())) {
                    return true;
                }
                if (EditorCameraController.canOrbit()) {
                    EditorCameraController.beginOrbit(client, event.x(), event.y());
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public boolean onMouseDrag(UiMouseEvent event, double dragX, double dragY) {
        return dispatchPointerMove(event.x(), event.y());
    }

    @Override
    public void onMouseMove(float mouseX, float mouseY) {
        dispatchPointerMove(mouseX, mouseY);
    }

    private boolean dispatchPointerMove(float x, float y) {
        Minecraft client = Minecraft.getInstance();
        if (EditorCameraController.isLooking()) {
            EditorCameraController.look(x, y);
            return true;
        }
        if (EditorCameraController.isOrbiting()) {
            EditorCameraController.orbit(x, y);
            return true;
        }
        if (EditorCameraController.isPanning()) {
            EditorCameraController.pan(client, x, y);
            return true;
        }
        if (ClientBlueprintPreview.isPreviewActive()) {
            ClientBlueprintPreview.onMouseMove(client, x, y);
            return true;
        }
        return EditorTools.active().onMouseMove(client, x, y);
    }

    @Override
    public boolean onMouseUp(UiMouseEvent event) {
        Minecraft client = Minecraft.getInstance();
        switch (event.button()) {
            case UiKeyCodes.MOUSE_LEFT -> {
                if (ClientBlueprintPreview.isPreviewActive()) {
                    if (!ClientBlueprintPreview.onLeftUp()) {
                        EditorCameraController.endPan();
                    }
                    return true;
                }
                return EditorTools.active().onLeftUp(client, event.x(), event.y());
            }
            case UiKeyCodes.MOUSE_MIDDLE -> {
                EditorCameraController.endLook();
                return true;
            }
            case UiKeyCodes.MOUSE_RIGHT -> {
                if (!ClientBlueprintPreview.isPreviewActive()
                        && EditorTools.active().onRightUp(client, event.x(), event.y())) {
                    return true;
                }
                EditorCameraController.endOrbit();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    @Override
    public boolean onMouseWheel(UiScrollEvent event) {
        Minecraft client = Minecraft.getInstance();
        if (ClientBlueprintPreview.onMouseWheel(client, event.x(), event.y(), event.deltaY())) {
            return true;
        }
        if (!EditorTools.active().onMouseWheel(client, event.x(), event.y(), event.deltaY())) {
            EditorCameraController.dolly(event.deltaY() * 1.5);
        }
        return true;
    }
}
