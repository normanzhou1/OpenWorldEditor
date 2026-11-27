package com.norman.client.viewport;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The Axiom-style editor screen: dock panels around a central viewport that shows the world rendered
 * by the editor camera.
 *
 * <p>The viewport image is a texture produced by {@link ViewportRenderer} in the same frame; this
 * screen only blits it and paints the panels around it. Screen input owns the viewport: right-drag
 * is a trackball orbit around the geometry under the cursor, the wheel dollies the camera, and
 * WASD/Space/Shift translate it along the world axes (read by {@link EditorCameraController} every
 * client tick, because Minecraft stops feeding key mappings while a screen is open).
 */
public final class EditorScreen extends Screen {

    private static final int PANEL_BACKGROUND = 0xFF1B1F2A;
    private static final int HEADER_BACKGROUND = 0xFF232936;
    private static final int BORDER = 0xFF4A90D9;
    private static final int TEXT_COLOR = 0xFFE8E8E8;
    private static final int HINT_COLOR = 0xFF9AA0A6;

    public EditorScreen() {
        super(Component.literal("OpenWorldEditor"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        EditorViewport.Rect viewport = EditorViewport.viewportRect(width, height);

        drawViewport(graphics, viewport);
        drawPanels(graphics, viewport, width, height);
    }

    private static void drawViewport(GuiGraphicsExtractor graphics, EditorViewport.Rect viewport) {
        TextureTarget target = EditorViewport.targetOrNull();
        if (target == null || viewport.width() <= 0 || viewport.height() <= 0) {
            return;
        }
        var window = Minecraft.getInstance().getWindow();
        EditorViewport.Rect presentation = EditorViewport.presentation(window, viewport).rect();
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        // NOTE: the int arguments are x0,y0,x1,y1 (bottom-right corner), not width/height, and render
        // targets are bottom-up, so v is flipped.
        // Backdrop first: the view's fog colour covers the pixels where the second render has alpha 0
        // (the ring of unrendered chunks), exactly like vanilla's fog there. The texture is blitted
        // after it, so rendered pixels win. In letterbox mode the bars are editor chrome, so only the
        // game frame itself gets the fog backdrop.
        if (presentation.equals(viewport)) {
            graphics.fill(viewport.x(), viewport.y(), viewport.right(), viewport.bottom(),
                    ViewportBlit.backdropColor());
        } else {
            graphics.fill(viewport.x(), viewport.y(), viewport.right(), viewport.bottom(), PANEL_BACKGROUND);
            graphics.fill(presentation.x(), presentation.y(), presentation.right(), presentation.bottom(),
                    ViewportBlit.backdropColor());
        }
        ViewportBlit.blit(
                graphics,
                target.getColorTextureView(),
                sampler,
                presentation.x(),
                presentation.y(),
                presentation.right(),
                presentation.bottom(),
                0.0f, 1.0f, 1.0f, 0.0f);
    }

    private static void drawPanels(GuiGraphicsExtractor graphics, EditorViewport.Rect viewport, int width, int height) {
        int bottomTop = height - EditorViewport.PANEL_BOTTOM;

        // Top menu bar.
        drawPanel(graphics, 0, 0, width, EditorViewport.PANEL_TOP, "OpenWorldEditor");
        // Left toolbox.
        drawPanel(graphics, 0, EditorViewport.PANEL_TOP, EditorViewport.panelLeft(width), bottomTop,
                "Toolbox");
        // Right inspector.
        drawPanel(graphics, width - EditorViewport.panelRight(width), EditorViewport.PANEL_TOP, width,
                bottomTop, "Inspector");
        // Status bar. P switches how the complete game frame is fitted into this viewport.
        drawPanel(graphics, 0, bottomTop, width, height,
                "P: " + EditorViewport.frameMode().label()
                        + "  |  RMB orbit  |  wheel dolly  |  WASD move  |  ESC close");

        drawBorder(graphics, viewport.x(), viewport.y(), viewport.right(), viewport.bottom(), BORDER);

        if (viewport.width() > 220) {
            graphics.text(Minecraft.getInstance().font,
                    "editor camera  x=" + String.format("%.1f", EditorViewport.camera().x())
                            + "  y=" + String.format("%.1f", EditorViewport.camera().y())
                            + "  z=" + String.format("%.1f", EditorViewport.camera().z()),
                    viewport.x() + 6, viewport.y() + 6, HINT_COLOR);
            var window = Minecraft.getInstance().getWindow();
            TextureTarget target = EditorViewport.targetOrNull();
            EditorViewport.Presentation presentation = EditorViewport.presentation(window, viewport);
            // Kept short so the line fits inside the viewport rectangle (it is clipped by the panels).
            graphics.text(Minecraft.getInstance().font,
                    "target " + (target == null ? "none" : target.width + "x" + target.height)
                            + "  " + EditorViewport.frameMode().label()
                            + "  fov " + String.format("%.0f", presentation.fov())
                            + "  fps " + Minecraft.getInstance().getFps(),
                    viewport.x() + 6, viewport.y() + 18, HINT_COLOR);
        }

        // Crosshair in the middle: where the editor camera points.
        int centerX = viewport.x() + viewport.width() / 2;
        int centerY = viewport.y() + viewport.height() / 2;
        graphics.fill(centerX - 5, centerY, centerX + 6, centerY + 1, 0xFFFFFFFF);
        graphics.fill(centerX, centerY - 5, centerX + 1, centerY + 6, 0xFFFFFFFF);
    }

    private static void drawPanel(
            GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, String title) {
        if (right <= left || bottom <= top) {
            return;
        }
        graphics.fill(left, top, right, bottom, PANEL_BACKGROUND);
        int headerHeight = Math.min(bottom - top, 15);
        if (headerHeight > 0) {
            graphics.fill(left, top, right, top + headerHeight, HEADER_BACKGROUND);
        }
        drawBorder(graphics, left, top, right, bottom, BORDER);
        if (bottom - top > 14) {
            graphics.text(Minecraft.getInstance().font, title, left + 4, top + 4, TEXT_COLOR);
        }
    }

    private static void drawBorder(
            GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(left, top, right, top + 1, color);
        graphics.fill(left, bottom - 1, right, bottom, color);
        graphics.fill(left, top, left + 1, bottom, color);
        graphics.fill(right - 1, top, right, bottom, color);
    }

    private static boolean insideViewport(double mouseX, double mouseY) {
        return EditorViewport.viewportRect().contains(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (insideViewport(event.x(), event.y())) {
            if (event.button() == 1) {
                EditorCameraController.beginOrbit(Minecraft.getInstance(), event.x(), event.y());
            }
            // Left click selects later; swallowing both keeps the clicks out of the world.
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 1) {
            EditorCameraController.endOrbit();
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (EditorCameraController.isOrbiting()) {
            // Keep tracking outside the viewport too: a drag must not stall at its border.
            EditorCameraController.orbit(Minecraft.getInstance(), event.x(), event.y());
            return true;
        }
        if (insideViewport(event.x(), event.y())) {
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (insideViewport(mouseX, mouseY)) {
            // Scroll up (positive) moves the camera forward, i.e. zooms in.
            EditorCameraController.dolly(scrollY * 1.5);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        EditorViewport.setActive(false);
        super.onClose();
    }
}
