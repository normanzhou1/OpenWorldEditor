package com.norman.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.norman.client.viewport.GameRendererAccess;
import com.norman.client.viewport.ViewportRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hosts the second, off-screen world render used by the editor viewport.
 *
 * <p>The viewport view is rendered at the head of {@code GameRenderer.extract}: the main view's own
 * camera extraction and {@code levelExtractor.extract} still run afterwards and overwrite everything
 * this render writes, and the render itself is a normal, complete {@code renderLevel}.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin implements GameRendererAccess {

    @Shadow
    @Final
    @Mutable
    private Camera mainCamera;

    @Shadow
    @Final
    @Mutable
    private Lightmap lightmap;

    @Shadow
    @Final
    @Mutable
    private FogRenderer fogRenderer;

    @Shadow
    @Final
    private GlobalSettingsUniform globalSettingsUniform;

    @Shadow
    @Final
    private LightmapRenderStateExtractor lightmapRenderStateExtractor;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Unique
    private RenderTarget owe$renderTargetOverride;

    @Invoker("extractCamera")
    protected abstract void owe$invokeExtractCamera(
            DeltaTracker deltaTracker, float worldPartialTicks, float cameraEntityPartialTicks);

    @Inject(method = "extract", at = @At("HEAD"))
    private void owe$renderViewport(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
        if (!advanceGameTime || !minecraft.isGameLoadFinished()) {
            return;
        }
        ViewportRenderer.render(this, deltaTracker);
    }

    @Inject(method = "mainRenderTarget", at = @At("HEAD"), cancellable = true)
    private void owe$overrideMainRenderTarget(CallbackInfoReturnable<RenderTarget> cir) {
        if (owe$renderTargetOverride != null) {
            cir.setReturnValue(owe$renderTargetOverride);
        }
    }

    /** The viewport view must not draw the player's hand (26.2 draws it inside renderLevel). */
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void owe$skipHandInViewport(CallbackInfo ci) {
        if (ViewportRenderer.isRendering()) {
            ci.cancel();
        }
    }

    @Override
    public Camera owe$mainCamera() {
        return mainCamera;
    }

    @Override
    public void owe$setMainCamera(Camera camera) {
        this.mainCamera = camera;
    }

    @Override
    public void owe$setRenderTargetOverride(RenderTarget target) {
        this.owe$renderTargetOverride = target;
    }

    @Override
    public RenderTarget owe$renderTargetOverride() {
        return owe$renderTargetOverride;
    }

    @Override
    public GlobalSettingsUniform owe$globalSettings() {
        return globalSettingsUniform;
    }

    @Override
    public Lightmap owe$lightmap() {
        return lightmap;
    }

    @Override
    public void owe$setLightmap(Lightmap lightmap) {
        this.lightmap = lightmap;
    }

    @Override
    public LightmapRenderStateExtractor owe$lightmapExtractor() {
        return lightmapRenderStateExtractor;
    }

    @Override
    public FogRenderer owe$fogRenderer() {
        return fogRenderer;
    }

    @Override
    public void owe$setFogRenderer(FogRenderer fogRenderer) {
        this.fogRenderer = fogRenderer;
    }

    @Override
    public void owe$extractCamera(DeltaTracker deltaTracker, float worldPartialTicks, float cameraEntityPartialTicks) {
        owe$invokeExtractCamera(deltaTracker, worldPartialTicks, cameraEntityPartialTicks);
    }
}
