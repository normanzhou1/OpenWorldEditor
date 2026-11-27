package com.norman.client.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.norman.client.viewport.ViewportBlit;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Swaps the pipeline of the vanilla texture-view blit for the viewport's opaque one.
 *
 * <p>The GUI blit is always {@code RenderPipelines.GUI_TEXTURED}, which blends with the texture's
 * alpha. The second world render only writes meaningful colour, not alpha, so the void under the
 * horizon is alpha 0 and would show the blurred main screen through the viewport (see
 * {@link ViewportBlit}). Rather than re-implementing the blit, this keeps the vanilla path and only
 * replaces the pipeline while the viewport is being presented.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {

    @Redirect(
            method = "blit(Lcom/mojang/blaze3d/textures/GpuTextureView;Lcom/mojang/blaze3d/textures/GpuSampler;IIIIFFFF)V",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/RenderPipelines;GUI_TEXTURED:Lcom/mojang/blaze3d/pipeline/RenderPipeline;",
                    opcode = Opcodes.GETSTATIC))
    private static RenderPipeline owe$opaqueViewportPipeline() {
        RenderPipeline opaque = ViewportBlit.pipelineForViewportBlit();
        return opaque != null ? opaque : RenderPipelines.GUI_TEXTURED;
    }
}
