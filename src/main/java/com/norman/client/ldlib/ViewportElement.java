package com.norman.client.ldlib;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.IGUIContext;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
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
 *       second world render) can be blitted exactly like on the hand-drawn screen, including the
 *       fog-colour backdrop for unrendered chunks and the opaque pipeline that ignores the target's
 *       alpha. The element also reports its own rectangle, so the viewport renderer renders for the
 *       shape it is shown in.
 *   <li><b>Input</b> — LDLib2's {@code mouseDown/mouseMove/mouseUp/mouseWheel} events carry screen
 *       GUI coordinates and the vanilla button index, so they map 1:1 onto the existing trackball and
 *       dolly calls; the camera controller itself is unchanged.
 * </ul>
 *
 * <p>Deliberately crosshair-free: the camera's centre is not a cursor, and the old screen's centre
 * marker was editor chrome rather than information.
 */
public class ViewportElement extends UIElement {

    /** Vanilla's right mouse button index (0 left, 1 right, 2 middle). */
    private static final int RIGHT_BUTTON = 1;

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
        // (the trackball's screen-to-view mapping) reads the same rectangle.
        EditorViewport.setPresentationRect(new EditorViewport.Rect(x, y, right - x, bottom - y));
        var target = EditorViewport.targetOrNull();
        if (target == null) {
            // The first frame after opening: the world texture for this rectangle is one frame away.
            gui.graphics.fill(x, y, right, bottom, 0xFF14181F);
            return;
        }
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        gui.graphics.fill(x, y, right, bottom, ViewportBlit.backdropColor());
        ViewportBlit.blit(gui.graphics, target.getColorTextureView(), sampler,
                x, y, right, bottom, 0.0f, 1.0f, 1.0f, 0.0f);
    }

    private void onMouseDown(UIEvent event) {
        if (event.button != RIGHT_BUTTON) {
            return;
        }
        // A locked view (top / left / right) refuses rotation: the view cube is the way back to free
        // navigation, and the locked directions are what the dedicated views mean.
        if (EditorCameraController.canOrbit()) {
            EditorCameraController.beginOrbit(Minecraft.getInstance(), event.x, event.y);
        }
        event.stopPropagation();
    }

    private void onMouseMove(UIEvent event) {
        if (!EditorCameraController.isOrbiting()) {
            return;
        }
        EditorCameraController.orbit(Minecraft.getInstance(), event.x, event.y);
        event.stopPropagation();
    }

    private void onMouseUp(UIEvent event) {
        if (event.button != RIGHT_BUTTON) {
            return;
        }
        EditorCameraController.endOrbit();
        event.stopPropagation();
    }

    private void onMouseWheel(UIEvent event) {
        EditorCameraController.dolly(event.deltaY * 1.5);
        event.stopPropagation();
    }
}
