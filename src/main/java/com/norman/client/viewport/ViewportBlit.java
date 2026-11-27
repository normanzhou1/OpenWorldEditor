package com.norman.client.viewport;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.BlendFactor;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.BindGroupLayouts;

/**
 * Presents the viewport target with an <em>opaque</em> pipeline instead of the alpha-blended
 * {@code GUI_TEXTURED} one.
 *
 * <p>Why the alpha must be ignored: the second world render only produces meaningful colour. The
 * main render target is presented opaque, so vanilla never has to care about alpha — it clears the
 * target with the fog colour at <b>alpha 0</b> ({@code LevelRenderer.render}'s "clear" pass), and
 * several sky passes store the texture's alpha, which is 0 outside their shape. A blended GUI blit
 * multiplies the colour by that alpha, so every pixel that only the clear wrote became transparent
 * and showed the blurred main screen through it: the "semi-transparent band" at the horizon.
 *
 * <p>Blitting without blending writes the rendered colour as-is, which is what the window shows for
 * the main view. Geometry and blending of the view itself are untouched.
 */
public final class ViewportBlit {

    private static RenderPipeline pipeline;
    private static boolean logged;
    /** True only while our own {@link GuiGraphicsExtractor#blit} call is on the stack. */
    private static boolean presenting;
    /**
     * The view camera's fog colour, drawn under the viewport texture.
     *
     * <p>The second render clears its target with the fog colour at <b>alpha 0</b> (vanilla does the
     * same and does not care because the window target is presented opaque). Everything else writes
     * alpha 1 (terrain, the sky disc, the sun/moon quads through the OVERLAY blend), so the only
     * transparent pixels are the unrendered chunks the clear covers. The GUI blit blends with the
     * texture's alpha, so without a backdrop those chunks let the blurred main screen through. Painting
     * this colour first makes them show the current time-of-day fog, which is exactly what vanilla
     * looks like there.
     */
    private static int backdropColor = 0xFF000000;

    private ViewportBlit() {
    }

    /** Sets the colour drawn behind the viewport texture (the view's fog colour, opaque). */
    public static void setBackdrop(float red, float green, float blue) {
        backdropColor = 0xFF000000
                | (Math.clamp((int) (red * 255.0F), 0, 255) << 16)
                | (Math.clamp((int) (green * 255.0F), 0, 255) << 8)
                | Math.clamp((int) (blue * 255.0F), 0, 255);
    }

    /** The colour drawn behind the viewport texture. */
    public static int backdropColor() {
        return backdropColor;
    }

    /** The GUI pipeline with the same shader, bind groups and vertex format as {@code GUI_TEXTURED}, minus the blend. */
    private static RenderPipeline pipeline() {
        if (pipeline == null) {
            // An explicit "replace" blend, not an empty one: with no blend function the GL backend keeps
            // whatever blend state the previous GUI element left behind (typically TRANSLUCENT), which is
            // why the viewport kept blending even after this pipeline was installed. ONE/ZERO overwrites.
            ColorTargetState opaque = new ColorTargetState(
                    Optional.of(new BlendFunction(BlendFactor.ONE, BlendFactor.ZERO)),
                    GpuFormat.RGBA8_UNORM,
                    ColorTargetState.WRITE_ALL);
            pipeline = RenderPipeline.builder()
                    .withLocation("pipeline/openworldeditor_viewport")
                    .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                    .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                    .withVertexShader("core/position_tex_color")
                    .withFragmentShader("core/position_tex_color")
                    .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                    .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                    .withPrimitiveTopology(PrimitiveTopology.QUADS)
                    .withColorTargetState(opaque)
                    .build();
        }
        return pipeline;
    }

    /** The pipeline the mixin should use instead of {@code GUI_TEXTURED}, or null outside our blit. */
    public static RenderPipeline pipelineForViewportBlit() {
        return presenting ? pipeline() : null;
    }

    /**
     * Draws the target into the GUI, ignoring its alpha channel.
     *
     * @param x0 left, in GUI-scaled pixels
     * @param y0 top, in GUI-scaled pixels
     * @param x1 right
     * @param y1 bottom
     * @param u0 left texture coordinate
     * @param u1 right texture coordinate
     * @param v0 texture coordinate for {@code y0}
     * @param v1 texture coordinate for {@code y1}
     */
    public static void blit(
            GuiGraphicsExtractor graphics,
            GpuTextureView texture,
            GpuSampler sampler,
            int x0,
            int y0,
            int x1,
            int y1,
            float u0,
            float u1,
            float v0,
            float v1) {
        boolean previous = presenting;
        presenting = true;
        try {
            graphics.blit(texture, sampler, x0, y0, x1, y1, u0, u1, v0, v1);
        } finally {
            presenting = previous;
        }
        if (!logged) {
            logged = true;
            RenderPipeline used = pipeline();
            ViewportLog.verbose(
                    "blit: pipeline {} blend={}",
                    used.getLocation(),
                    used.getColorTargetState() == null ? "<none>" : used.getColorTargetState().blendFunction());
        }
    }
}
