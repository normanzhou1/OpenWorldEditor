package com.norman.client.viewport;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.world.phys.Vec3;

/**
 * Renders the editor world a second time, from the free camera, into an off-screen {@link TextureTarget}
 * that the editor UI (the LDLib2 viewport element) blits into the viewport rectangle.
 *
 * <p>Called at the head of {@code GameRenderer.extract}: the main view has not been extracted yet, so
 * everything written here ({@code gameRenderState.levelRenderState} in particular) is overwritten by the
 * main view's own extract before it is rendered.
 *
 * <p>The sequence is the one Immersive Portals uses for its portal views (verified in-game on 26.2 by
 * the {@code immersively-vibed-portals-26.2} backport): place a first-class {@link Camera} at the editor
 * pose with the viewport's aspect ratio, run the real {@code GameRenderer.extractCamera} and
 * {@code levelExtractor.extract} for that camera, update {@code GlobalSettingsUniform} with the target's
 * size, then override {@code mainRenderTarget()} around one complete {@code renderLevel}, restoring
 * everything afterwards.
 */
public final class ViewportRenderer {

    private static boolean rendering;
    private static Camera viewCamera;
    private static FogRenderer viewFogRenderer;
    private static int lastTargetWidth = -1;
    private static int lastTargetHeight = -1;

    private ViewportRenderer() {
    }

    /** True while the extra world render is in progress (hand must be suppressed then). */
    public static boolean isRendering() {
        return rendering;
    }

    public static void render(GameRendererAccess gameRenderer, DeltaTracker deltaTracker) {
        Minecraft client = Minecraft.getInstance();
        if (rendering || !EditorViewport.isActive()) {
            return;
        }
        if (client.level == null || client.player == null || !client.isGameLoadFinished()) {
            return;
        }
        Camera mainCamera = gameRenderer.owe$mainCamera();
        if (mainCamera == null || !mainCamera.isInitialized()) {
            return;
        }
        EditorViewport.Rect rect = EditorViewport.viewportRect();
        if (rect.width() < 16 || rect.height() < 16) {
            return;
        }
        var window = client.getWindow();
        // The presentation picks both the rectangle and the vertical field of view (see
        // EditorViewport#presentation), so the world is rendered for the shape it is shown in.
        EditorViewport.setMainFov(mainCamera.getFov());
        EditorCameraController.updatePointerDrags(client);
        EditorViewport.Presentation presentation = EditorViewport.presentation(window, rect);
        int[] size = EditorViewport.targetSize(presentation.rect());
        if (size == null) {
            return;
        }
        int targetWidth = size[0];
        int targetHeight = size[1];
        TextureTarget target = EditorViewport.target(targetWidth, targetHeight);
        float viewFov = presentation.fov();

        if (viewCamera == null) {
            viewCamera = new Camera();
        }
        if (viewFogRenderer == null) {
            viewFogRenderer = new FogRenderer();
        }
        if (targetWidth != lastTargetWidth || targetHeight != lastTargetHeight) {
            lastTargetWidth = targetWidth;
            lastTargetHeight = targetHeight;
            ViewportLog.verbose("viewport target {}x{}", targetWidth, targetHeight);
        }

        long startNanos = System.nanoTime();
        GameRenderState gameRenderState = client.gameRenderer.gameRenderState();

        Camera viewCamera = prepareCamera(client, viewFov, targetWidth, targetHeight);

        // save everything the view switches, and restore it afterwards
        Camera oldMainCamera = gameRenderer.owe$mainCamera();
        Lightmap oldLightmap = gameRenderer.owe$lightmap();
        FogRenderer oldFogRenderer = gameRenderer.owe$fogRenderer();
        RenderTarget oldRenderTargetOverride = gameRenderer.owe$renderTargetOverride();
        boolean oldSmartCull = client.smartCull;

        rendering = true;
        gameRenderer.owe$setMainCamera(viewCamera);
        gameRenderer.owe$setFogRenderer(viewFogRenderer);
        gameRenderer.owe$setRenderTargetOverride(target);
        // cave culling starts at the camera; the editor camera is not the player
        client.smartCull = false;

        long extractCameraNanos = 0;
        long levelExtractNanos = 0;
        try {
            float worldPartialTicks = deltaTracker.getGameTimeDeltaPartialTick(false);
            float cameraEntityPartialTicks = viewCamera.getCameraEntityPartialTicks(deltaTracker);

            long stepNanos = System.nanoTime();
            gameRenderer.owe$extractCamera(deltaTracker, worldPartialTicks, cameraEntityPartialTicks);
            extractCameraNanos = System.nanoTime() - stepNanos;

            stepNanos = System.nanoTime();
            client.levelExtractor.extract(deltaTracker, viewCamera, worldPartialTicks);
            levelExtractNanos = System.nanoTime() - stepNanos;

            // The fog colour is what vanilla paints the unrendered chunks with; use the same colour as
            // the backdrop under the presented texture (see ViewportBlit / ViewportElement).
            var viewFog = gameRenderState.levelRenderState.cameraRenderState.fogData.color;
            ViewportBlit.setBackdrop(viewFog.x(), viewFog.y(), viewFog.z());

            // No clear here: LevelRenderer.render clears the target itself (the "clear" pass) with the
            // view camera's fog colour — the same colour vanilla uses for the main view. The clear's
            // alpha is 0, which does not matter because the presentation forces an opaque write (see
            // ViewportBlit), so unrendered chunks show the fog colour exactly like the main view.

            // The screen-sized uniforms must describe the target, not the window.
            gameRenderer.owe$globalSettings().update(
                    targetWidth,
                    targetHeight,
                    gameRenderState.optionsRenderState.glintStrength,
                    gameRenderState.levelRenderState.gameTime,
                    deltaTracker,
                    gameRenderState.optionsRenderState.menuBackgroundBlurriness,
                    gameRenderState.levelRenderState.cameraRenderState.pos,
                    gameRenderState.optionsRenderState.textureFiltering == TextureFilteringMethod.RGSS);

            client.gameRenderer.renderLevel(deltaTracker);
        }
        finally {
            gameRenderer.owe$setRenderTargetOverride(oldRenderTargetOverride);
            gameRenderer.owe$setMainCamera(oldMainCamera);
            gameRenderer.owe$setFogRenderer(oldFogRenderer);
            gameRenderer.owe$setLightmap(oldLightmap);
            client.smartCull = oldSmartCull;
            // its buffer holds one value per frame; vanilla only advances the main fog renderer's
            if (viewFogRenderer != null) {
                viewFogRenderer.endFrame();
            }
            rendering = false;
        }

        long totalNanos = System.nanoTime() - startNanos;
        var fog = gameRenderState.levelRenderState.cameraRenderState.fogData.color;
        var sky = gameRenderState.levelRenderState.skyRenderState;
        ViewportLog.summary(
                "frame: mode={} fov={}, target {}x{}, camera {} yaw={} pitch={}, {} ms, visibleSections={}, entities={}, fog=({},{},{},{}) sky=#{} darkDisc={}",
                EditorViewport.frameMode().label(),
                String.format("%.1f", viewFov),
                targetWidth, targetHeight,
                ViewportLog.pos(EditorViewport.camera().x(), EditorViewport.camera().y(), EditorViewport.camera().z()),
                String.format("%.1f", EditorViewport.camera().yaw()),
                String.format("%.1f", EditorViewport.camera().pitch()),
                totalNanos / 1_000_000.0,
                client.levelRenderer.visibleSections().size(),
                gameRenderState.levelRenderState.entityRenderStates.size(),
                String.format("%.3f", fog.x()),
                String.format("%.3f", fog.y()),
                String.format("%.3f", fog.z()),
                String.format("%.3f", fog.w()),
                String.format("%06X", sky.skyColor & 0xFFFFFF),
                sky.shouldRenderDarkDisc);
        ViewportLog.verbose(
                "render: extractCamera {} us, levelExtract {} us, whole view {} us",
                extractCameraNanos / 1000, levelExtractNanos / 1000, totalNanos / 1000);
    }

    private static Camera prepareCamera(Minecraft client, float fov, int targetWidth, int targetHeight) {
        var editorCamera = EditorViewport.camera();
        float depthFar = Math.max(
                client.options.getEffectiveRenderDistance() * 16.0f * 4.0f,
                client.options.cloudRange().get() * 16.0f);
        ((CameraAccess) viewCamera).owe$prepare(
                client.level,
                client.player,
                new Vec3(editorCamera.x(), editorCamera.y(), editorCamera.z()),
                editorCamera.yaw(),
                editorCamera.pitch(),
                fov,
                depthFar,
                targetWidth,
                targetHeight);
        return viewCamera;
    }
}
