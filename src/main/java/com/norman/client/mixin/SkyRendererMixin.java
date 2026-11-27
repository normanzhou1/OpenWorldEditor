package com.norman.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * {@code SkyRenderer} keeps the render target it was constructed with. Use whatever
 * {@code GameRenderer.mainRenderTarget()} currently is instead, so the sky also lands in the
 * viewport's off-screen target. For the main view both are the same object, so this is a no-op there.
 *
 * <p>26.2 splits the sky into several passes (unlike 26.3's single {@code render}), each of which opens
 * its own render pass on the cached target, so the redirect is applied to all of them.
 */
@Mixin(SkyRenderer.class)
public class SkyRendererMixin {

    @Redirect(
            method = {
                    "renderSkyDisc",
                    "renderDarkDisc",
                    "renderSun",
                    "renderMoon",
                    "renderStars",
                    "renderSunriseAndSunset",
                    "renderEndSky",
                    "renderEndFlash"
            },
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/renderer/SkyRenderer;renderTarget:Lcom/mojang/blaze3d/pipeline/RenderTarget;"
            )
    )
    private RenderTarget owe$redirectRenderTarget(SkyRenderer instance) {
        return Minecraft.getInstance().gameRenderer.mainRenderTarget();
    }
}
