package com.norman.client.viewport;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.fog.FogRenderer;

/**
 * Implemented by the {@code GameRenderer} mixin: the handles a second, off-screen world render needs and
 * that vanilla keeps private or final.
 */
public interface GameRendererAccess {

    Camera owe$mainCamera();

    void owe$setMainCamera(Camera camera);

    /** While not {@code null}, {@code mainRenderTarget()} returns this target instead. */
    void owe$setRenderTargetOverride(RenderTarget target);

    RenderTarget owe$renderTargetOverride();

    GlobalSettingsUniform owe$globalSettings();

    Lightmap owe$lightmap();

    void owe$setLightmap(Lightmap lightmap);

    LightmapRenderStateExtractor owe$lightmapExtractor();

    FogRenderer owe$fogRenderer();

    void owe$setFogRenderer(FogRenderer fogRenderer);

    /** The private {@code extractCamera(DeltaTracker, float, float)}, for the view camera. */
    void owe$extractCamera(DeltaTracker deltaTracker, float worldPartialTicks, float cameraEntityPartialTicks);
}
