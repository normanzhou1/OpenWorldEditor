package com.norman.client.ui.mc26;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportBlit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * MC 26.2 implementation of {@link UiCanvas} backed by {@link GuiGraphicsExtractor}.
 */
public final class Mc26UiCanvas implements UiCanvas {

    private final Minecraft minecraft;
    private final Font font;
    private GuiGraphicsExtractor graphics;
    private final Deque<UiRect> scissorStack = new ArrayDeque<>();

    public Mc26UiCanvas(Minecraft minecraft) {
        this.minecraft = minecraft;
        this.font = minecraft.font;
    }

    public void bind(GuiGraphicsExtractor graphics) {
        this.graphics = graphics;
        this.scissorStack.clear();
    }

    @Override
    public void fillRect(float x0, float y0, float x1, float y1, int argb) {
        if (graphics == null || (argb & 0xFF000000) == 0) {
            return;
        }
        int ix0 = Math.round(x0);
        int iy0 = Math.round(y0);
        int ix1 = Math.round(x1);
        int iy1 = Math.round(y1);
        if (ix1 <= ix0 || iy1 <= iy0) {
            return;
        }
        graphics.fill(ix0, iy0, ix1, iy1, argb);
    }

    @Override
    public void drawOutline(float x, float y, float w, float h, int argb) {
        if (graphics == null || (argb & 0xFF000000) == 0) {
            return;
        }
        int ix = Math.round(x);
        int iy = Math.round(y);
        int iw = Math.round(w);
        int ih = Math.round(h);
        if (iw <= 0 || ih <= 0) {
            return;
        }
        graphics.outline(ix, iy, iw, ih, argb);
    }

    @Override
    public void fillQuad(
            float x0, float y0,
            float x1, float y1,
            float x2, float y2,
            float x3, float y3,
            int argb) {
        if (graphics == null || (argb & 0xFF000000) == 0) {
            return;
        }
        graphics.submitGuiElementRenderState(new QuadGuiElementRenderState(
                new Matrix3x2f(graphics.pose()),
                x0, y0, x1, y1, x2, y2, x3, y3,
                argb,
                graphics.peekScissorStack()));
    }

    @Override
    public void drawText(String text, float x, float y, int argb, boolean shadow) {
        if (graphics == null || text == null || text.isEmpty()) {
            return;
        }
        graphics.text(font, text, Math.round(x), Math.round(y), argb, shadow);
    }

    @Override
    public void drawTextScaled(String text, float x, float y, float scale, int argb, boolean shadow) {
        if (graphics == null || text == null || text.isEmpty()) {
            return;
        }
        if (Math.abs(scale - 1.0f) < 0.01f) {
            drawText(text, x, y, argb, shadow);
            return;
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        graphics.text(font, text, 0, 0, argb, shadow);
        pose.popMatrix();
    }

    @Override
    public void drawTextRotated(String text, float cx, float cy, float radians, int argb, boolean shadow) {
        if (graphics == null || text == null || text.isEmpty()) {
            return;
        }
        int w = font.width(text);
        int h = font.lineHeight;
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        if (radians != 0.0f) {
            pose.rotate(radians);
        }
        graphics.text(font, text, Math.round(-w * 0.5f), Math.round(-h * 0.5f), argb, shadow);
        pose.popMatrix();
    }

    @Override
    public float measureTextWidth(String text) {
        if (text == null || text.isEmpty()) {
            return 0.0f;
        }
        return font.width(text);
    }

    @Override
    public float lineHeight() {
        return font.lineHeight;
    }

    @Override
    public List<String> wrapText(String text, float maxWidth) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        int maxW = Math.max(12, Math.round(maxWidth));
        List<FormattedCharSequence> split = font.split(Component.literal(text), maxW);
        List<String> lines = new ArrayList<>(split.size());
        for (FormattedCharSequence seq : split) {
            StringBuilder sb = new StringBuilder();
            seq.accept((idx, style, codePoint) -> {
                sb.appendCodePoint(codePoint);
                return true;
            });
            lines.add(sb.toString());
        }
        return lines;
    }

    @Override
    public void pushScissor(float x, float y, float w, float h) {
        if (graphics == null) {
            return;
        }
        UiRect next = new UiRect(x, y, Math.max(0.0f, w), Math.max(0.0f, h));
        if (!scissorStack.isEmpty()) {
            next = scissorStack.peek().intersect(next);
        }
        scissorStack.push(next);
        int x0 = Math.round(next.x());
        int y0 = Math.round(next.y());
        int x1 = Math.max(x0, Math.round(next.right()));
        int y1 = Math.max(y0, Math.round(next.bottom()));
        graphics.enableScissor(x0, y0, x1, y1);
    }

    @Override
    public void popScissor() {
        if (graphics == null) {
            return;
        }
        if (!scissorStack.isEmpty()) {
            scissorStack.pop();
        }
        graphics.disableScissor();
    }

    @Override
    public void drawItemIcon(Object itemPayload, float x, float y, float size) {
        if (graphics == null || !(itemPayload instanceof ItemStack stack) || stack.isEmpty()) {
            return;
        }
        float scale = size / 16.0f;
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        graphics.item(stack, 0, 0);
        pose.popMatrix();
    }

    @Override
    public void setTooltip(List<String> lines, float mouseX, float mouseY) {
        if (graphics == null || lines == null || lines.isEmpty()) {
            return;
        }
        List<Component> comps = new ArrayList<>(lines.size());
        for (String line : lines) {
            comps.add(Component.literal(line));
        }
        graphics.setComponentTooltipForNextFrame(font, comps, Math.round(mouseX), Math.round(mouseY));
    }

    @Override
    public void drawViewport(float x, float y, float w, float h) {
        if (graphics == null) {
            return;
        }
        int ix = Math.round(x);
        int iy = Math.round(y);
        int right = Math.round(x + w);
        int bottom = Math.round(y + h);
        if (right - ix < 8 || bottom - iy < 8) {
            return;
        }
        EditorViewport.Rect viewportRect = new EditorViewport.Rect(ix, iy, right - ix, bottom - iy);
        EditorViewport.setPresentationRect(viewportRect);
        EditorViewport.Presentation presentation =
                EditorViewport.presentation(minecraft.getWindow(), viewportRect);
        EditorViewport.Rect image = presentation.rect();
        graphics.fill(ix, iy, right, bottom, AxiomPalette.PANEL_DARK);
        var target = EditorViewport.targetOrNull();
        if (target == null) {
            graphics.fill(image.x(), image.y(), image.right(), image.bottom(), 0xFF14181F);
            return;
        }
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        graphics.fill(image.x(), image.y(), image.right(), image.bottom(), ViewportBlit.backdropColor());
        ViewportBlit.blit(graphics, target.getColorTextureView(), sampler,
                image.x(), image.y(), image.right(), image.bottom(), 0.0f, 1.0f, 1.0f, 0.0f);
        if (EditorCameraController.isLooking()) {
            drawCrosshair(image.x(), image.y(), image.right(), image.bottom());
        }
    }

    private void drawCrosshair(int x, int y, int right, int bottom) {
        int centreX = (x + right) / 2;
        int centreY = (y + bottom) / 2;
        int shadow = 0x66000000;
        int white = 0xFFFFFFFF;
        graphics.fill(centreX - 5 + 1, centreY + 1, centreX + 6 + 1, centreY + 2, shadow);
        graphics.fill(centreX + 1, centreY - 5 + 1, centreX + 2, centreY + 6 + 1, shadow);
        graphics.fill(centreX - 5, centreY, centreX + 6, centreY + 1, white);
        graphics.fill(centreX, centreY - 5, centreX + 1, centreY + 6, white);
    }
}
