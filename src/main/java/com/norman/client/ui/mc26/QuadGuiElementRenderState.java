package com.norman.client.ui.mc26;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2fc;

/**
 * Arbitrary 4-vertex solid colored quad (or degenerate triangle) render state for MC 26.2 GUI.
 */
public final class QuadGuiElementRenderState implements GuiElementRenderState {

    private final RenderPipeline pipeline;
    private final TextureSetup textureSetup;
    private final Matrix3x2fc pose;
    private final float x0, y0, x1, y1, x2, y2, x3, y3;
    private final int color;
    private final ScreenRectangle scissorArea;
    private final ScreenRectangle bounds;

    public QuadGuiElementRenderState(
            Matrix3x2fc pose,
            float ax, float ay,
            float bx, float by,
            float cx, float cy,
            float dx, float dy,
            int color,
            ScreenRectangle scissorArea) {
        this.pipeline = RenderPipelines.GUI;
        this.textureSetup = TextureSetup.noTexture();
        this.pose = pose;
        this.color = color;
        this.scissorArea = scissorArea;

        // Match ColoredRectangleRenderState winding: (x1-x0)*(y2-y0) - (y1-y0)*(x2-x0) <= 0
        float cross = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        if (Math.abs(cross) < 1e-4f) {
            cross = (cx - ax) * (dy - ay) - (cy - ay) * (dx - ax);
        }
        if (cross > 0.0f) {
            this.x0 = ax; this.y0 = ay;
            this.x1 = dx; this.y1 = dy;
            this.x2 = cx; this.y2 = cy;
            this.x3 = bx; this.y3 = by;
        } else {
            this.x0 = ax; this.y0 = ay;
            this.x1 = bx; this.y1 = by;
            this.x2 = cx; this.y2 = cy;
            this.x3 = dx; this.y3 = dy;
        }

        int minX = (int) Math.floor(Math.min(Math.min(ax, bx), Math.min(cx, dx)));
        int minY = (int) Math.floor(Math.min(Math.min(ay, by), Math.min(cy, dy)));
        int maxX = (int) Math.ceil(Math.max(Math.max(ax, bx), Math.max(cx, dx)));
        int maxY = (int) Math.ceil(Math.max(Math.max(ay, by), Math.max(cy, dy)));
        ScreenRectangle raw = new ScreenRectangle(minX, minY, Math.max(1, maxX - minX), Math.max(1, maxY - minY))
                .transformMaxBounds(pose);
        this.bounds = scissorArea != null ? scissorArea.intersection(raw) : raw;
    }

    @Override
    public void buildVertices(VertexConsumer vc) {
        vc.addVertexWith2DPose(pose, x0, y0).setColor(color);
        vc.addVertexWith2DPose(pose, x1, y1).setColor(color);
        vc.addVertexWith2DPose(pose, x2, y2).setColor(color);
        vc.addVertexWith2DPose(pose, x3, y3).setColor(color);
    }

    @Override
    public RenderPipeline pipeline() {
        return pipeline;
    }

    @Override
    public TextureSetup textureSetup() {
        return textureSetup;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return scissorArea;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}
