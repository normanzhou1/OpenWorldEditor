package com.norman.client.ldlib;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.IGUIContext;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.norman.client.ldlib.ui.AxiomTheme;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTools;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportBlit;
import net.minecraft.client.Minecraft;

/**
 * Presents the editor's world view inside an LDLib2 view and forwards the mouse to the editor
 * camera.
 *
 * <ul>
 *   <li><b>Presentation</b> — LDLib2 draws through the same {@code GuiGraphicsExtractor} vanilla GUI
 *       does ({@code GUIContext.graphics}), so the viewport texture (a {@code TextureTarget} from the
 *       second world render) is blitted here the same way it was on the old hand-drawn screen,
 *       including the fog-colour backdrop for unrendered chunks and the opaque pipeline that ignores
 *       the target's alpha. The element also reports its own rectangle, so the viewport renderer
 *       renders for the shape it is shown in.
 *   <li><b>Input</b> — right-drag orbits, left-drag pans like a photo viewer, middle-drag is vanilla
 *       mouse look. LDLib2's mouse events carry screen GUI coordinates and the vanilla button index,
 *       so they map 1:1 onto the camera calls.
 * </ul>
 *
 * <p>There is no permanently drawn crosshair; one appears only while middle-drag look is active, so
 * the centre marker is visible exactly when the mouse is acting as the vanilla camera.
 */
public class ViewportElement extends UIElement {

    /** Vanilla mouse button indices. */
    private static final int LEFT_BUTTON = 0;
    private static final int RIGHT_BUTTON = 1;
    private static final int MIDDLE_BUTTON = 2;

    public ViewportElement() {
        getLayout().widthPercent(100);
        getLayout().heightPercent(100);
        addEventListener(UIEvents.MOUSE_DOWN, this::onMouseDown);
        addEventListener(UIEvents.MOUSE_MOVE, this::onMouseMove);
        addEventListener(UIEvents.MOUSE_UP, this::onMouseUp);
        addEventListener(UIEvents.MOUSE_WHEEL, this::onMouseWheel);
    }

    @Override
    protected void drawBackgroundAdditional(IGUIContext context) {
        if (!(context instanceof GUIContext gui)) {
            return;
        }
        int x = Math.round(getPositionX());
        int y = Math.round(getPositionY());
        int right = Math.round(getPositionX() + getSizeWidth());
        int bottom = Math.round(getPositionY() + getSizeHeight());
        if (right - x < 8 || bottom - y < 8) {
            return;
        }
        // Report the rectangle first: the viewport renderer renders for its shape, and viewRay()
        // (the mouse-to-view mapping) reads the same rectangle.
        EditorViewport.Rect viewportRect = new EditorViewport.Rect(x, y, right - x, bottom - y);
        EditorViewport.setPresentationRect(viewportRect);
        EditorViewport.Presentation presentation =
                EditorViewport.presentation(Minecraft.getInstance().getWindow(), viewportRect);
        EditorViewport.Rect image = presentation.rect();
        gui.graphics.fill(x, y, right, bottom, AxiomTheme.PANEL_DARK);
        var target = EditorViewport.targetOrNull();
        if (target == null) {
            // The first frame after opening: the world texture for this rectangle is one frame away.
            gui.graphics.fill(image.x(), image.y(), image.right(), image.bottom(), 0xFF14181F);
            return;
        }
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        gui.graphics.fill(image.x(), image.y(), image.right(), image.bottom(), ViewportBlit.backdropColor());
        ViewportBlit.blit(gui.graphics, target.getColorTextureView(), sampler,
                image.x(), image.y(), image.right(), image.bottom(), 0.0f, 1.0f, 1.0f, 0.0f);
        if (EditorCameraController.isLooking()) {
            drawCrosshair(gui, image.x(), image.y(), image.right(), image.bottom());
        }
    }

    /** Vanilla-like white cross with a soft shadow, only while middle-drag look is active. */
    private static void drawCrosshair(GUIContext gui, int x, int y, int right, int bottom) {
        int centreX = (x + right) / 2;
        int centreY = (y + bottom) / 2;
        int shadow = 0x66000000;
        int white = 0xFFFFFFFF;
        // Shadow one pixel down-right, then the cross.
        gui.graphics.fill(centreX - 5 + 1, centreY + 1, centreX + 6 + 1, centreY + 2, shadow);
        gui.graphics.fill(centreX + 1, centreY - 5 + 1, centreX + 2, centreY + 6 + 1, shadow);
        gui.graphics.fill(centreX - 5, centreY, centreX + 6, centreY + 1, white);
        gui.graphics.fill(centreX, centreY - 5, centreX + 1, centreY + 6, white);
    }

    private void onMouseDown(UIEvent event) {
        Minecraft client = Minecraft.getInstance();
        switch (event.button) {
            case LEFT_BUTTON -> {
                if (ClientBlockPalette.isEyedropperArmed()) {
                    ClientBlockPalette.pickFromWorld(client, event.x, event.y);
                    ClientBlockPalette.disarmEyedropper();
                } else if (ClientBlueprintPreview.isPreviewActive()) {
                    if (!ClientBlueprintPreview.onLeftDown(client, event.x, event.y)) {
                        EditorCameraController.beginPan(client, event.x, event.y);
                    }
                } else if (!EditorTools.active().onLeftDown(client, event.x, event.y)) {
                    return;
                }
            }
            case MIDDLE_BUTTON -> EditorCameraController.beginLook(client, event.x, event.y);
            case RIGHT_BUTTON -> {
                if (!ClientBlueprintPreview.isPreviewActive()
                        && EditorTools.active().onRightDown(client, event.x, event.y)) {
                    break;
                }
                // A locked view (top / left / right) refuses rotation: the view cube is the way back
                // to free navigation, and the locked directions are what the dedicated views mean.
                if (EditorCameraController.canOrbit()) {
                    EditorCameraController.beginOrbit(client, event.x, event.y);
                }
            }
            default -> {
                return;
            }
        }
        event.stopPropagation();
    }

    private void onMouseMove(UIEvent event) {
        Minecraft client = Minecraft.getInstance();
        if (EditorCameraController.isLooking()) {
            EditorCameraController.look(event.x, event.y);
        } else if (EditorCameraController.isOrbiting()) {
            EditorCameraController.orbit(event.x, event.y);
        } else if (EditorCameraController.isPanning()) {
            EditorCameraController.pan(client, event.x, event.y);
        } else if (ClientBlueprintPreview.isPreviewActive()) {
            ClientBlueprintPreview.onMouseMove(client, event.x, event.y);
        } else if (EditorTools.active().onMouseMove(client, event.x, event.y)) {
            // Consumed by the active tool (e.g. left-drag panning).
        } else {
            return;
        }
        event.stopPropagation();
    }

    private void onMouseUp(UIEvent event) {
        Minecraft client = Minecraft.getInstance();
        switch (event.button) {
            case LEFT_BUTTON -> {
                if (ClientBlueprintPreview.isPreviewActive()) {
                    if (!ClientBlueprintPreview.onLeftUp()) {
                        EditorCameraController.endPan();
                    }
                } else if (!EditorTools.active().onLeftUp(client, event.x, event.y)) {
                    return;
                }
            }
            case MIDDLE_BUTTON -> EditorCameraController.endLook();
            case RIGHT_BUTTON -> {
                if (!ClientBlueprintPreview.isPreviewActive()
                        && EditorTools.active().onRightUp(client, event.x, event.y)) {
                    break;
                }
                EditorCameraController.endOrbit();
            }
            default -> {
                return;
            }
        }
        event.stopPropagation();
    }

    private void onMouseWheel(UIEvent event) {
        Minecraft client = Minecraft.getInstance();
        if (ClientBlueprintPreview.onMouseWheel(client, event.x, event.y, event.deltaY)) {
            event.stopPropagation();
            return;
        }
        if (!EditorTools.active().onMouseWheel(client, event.x, event.y, event.deltaY)) {
            EditorCameraController.dolly(event.deltaY * 1.5);
        }
        event.stopPropagation();
    }
}
