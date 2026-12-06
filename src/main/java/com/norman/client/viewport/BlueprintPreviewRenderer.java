package com.norman.client.viewport;

import com.mojang.blaze3d.vertex.PoseStack;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTools;
import com.norman.openworldeditor.network.protocol.ClientEditorState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.List;

/**
 * Renders the active 16³ baked ghost block preview via Blaze3D {@link SubmitCustomGeometryEvent}
 * during the off-screen viewport render pass (zero native OpenGL calls, fully Vulkan-safe).
 */
public final class BlueprintPreviewRenderer {

    private static final RenderType GHOST_RENDER_TYPE =
            RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS, false);

    private BlueprintPreviewRenderer() {
    }

    /** Event listener registered on {@code NeoForge.EVENT_BUS}. */
    public static void onSubmitCustomGeometry(SubmitCustomGeometryEvent event) {
        if (!ViewportRenderer.isRendering()
                || !EditorViewport.isActive()
                || !ClientEditorState.isActive()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (ClientBlueprintPreview.isPreviewActive()) {
            BlueprintPreviewMesh mesh = ClientBlueprintPreview.ensureMesh(client);
            if (mesh != null && !mesh.isEmpty()) {
                submitMeshAt(
                        event,
                        mesh,
                        ClientBlueprintPreview.originX(),
                        ClientBlueprintPreview.originY(),
                        ClientBlueprintPreview.originZ());
            }
            return;
        }
        if (EditorTools.active() == EditorTools.PLACEMENT) {
            if (EditorTools.PLACEMENT.isEraseModeActive()) {
                return;
            }
            List<BlockPos> origins = EditorTools.PLACEMENT.previewOrigins();
            if (origins.isEmpty()) {
                return;
            }
            BlueprintPreviewMesh mesh = EditorTools.PLACEMENT.ensureMesh(client);
            if (mesh == null || mesh.isEmpty()) {
                return;
            }
            for (BlockPos origin : origins) {
                submitMeshAt(event, mesh, origin.getX(), origin.getY(), origin.getZ());
            }
        }
    }

    private static void submitMeshAt(
            SubmitCustomGeometryEvent event,
            BlueprintPreviewMesh mesh,
            int originX,
            int originY,
            int originZ) {
        PoseStack poseStack = event.getPoseStack();
        Vec3 camPos = event.getLevelRenderState().cameraRenderState.pos;
        poseStack.pushPose();
        poseStack.translate(originX - camPos.x, originY - camPos.y, originZ - camPos.z);
        // Subtle 1.0005 scale eliminates coplanar Z-fighting against existing terrain blocks.
        poseStack.scale(1.0005f, 1.0005f, 1.0005f);

        for (BlueprintPreviewMesh.BakedChunk chunk : mesh.chunks()) {
            event.getSubmitNodeCollector().submitCustomGeometry(poseStack, GHOST_RENDER_TYPE, (pose, consumer) -> {
                Matrix4fc matrix = pose.pose();
                Vector3f posOut = new Vector3f();
                Vector3f normOut = new Vector3f();
                float[] positions = chunk.positions();
                float[] uvs = chunk.uvs();
                float[] normals = chunk.normals();
                int[] colors = chunk.colors();
                int count = chunk.vertexCount();

                for (int i = 0; i < count; i++) {
                    int idx3 = i * 3;
                    int idx2 = i * 2;
                    matrix.transformPosition(positions[idx3], positions[idx3 + 1], positions[idx3 + 2], posOut);
                    pose.transformNormal(normals[idx3], normals[idx3 + 1], normals[idx3 + 2], normOut);
                    consumer.addVertex(
                            posOut.x(), posOut.y(), posOut.z(),
                            colors[i],
                            uvs[idx2], uvs[idx2 + 1],
                            OverlayTexture.NO_OVERLAY,
                            LightCoordsUtil.FULL_BRIGHT,
                            normOut.x(), normOut.y(), normOut.z());
                }
            });
        }
        poseStack.popPose();
    }
}
