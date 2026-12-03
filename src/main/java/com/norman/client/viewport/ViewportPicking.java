package com.norman.client.viewport;

import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Raycasts from GUI pointer coordinates through the off-screen viewport camera into the world,
 * supporting both solid-block picking and mid-air depth-controlled targeting.
 */
public final class ViewportPicking {

    /** Maximum block-picking reach from the free camera. */
    public static final double REACH_BLOCKS = 192.0;

    private ViewportPicking() {
    }

    /**
     * Picks the solid/outline block under GUI cursor {@code (mouseX, mouseY)}, or {@code null}
     * when outside the presented world image or missing within {@code maxDistance}.
     */
    public static BlockPos pickBlock(Minecraft client, double mouseX, double mouseY, double maxDistance) {
        BlockHitResult hit = raycastBlock(client, mouseX, mouseY, maxDistance);
        return hit == null ? null : hit.getBlockPos();
    }

    /**
     * Distance from the camera eye to the hit location along the viewport ray under
     * {@code (mouseX, mouseY)}, or {@code -1.0} if no block was hit.
     */
    public static double pickHitDistance(Minecraft client, double mouseX, double mouseY, double maxDistance) {
        BlockHitResult hit = raycastBlock(client, mouseX, mouseY, maxDistance);
        if (hit == null) {
            return -1.0;
        }
        EditorCamera camera = EditorViewport.camera();
        Vec3 from = new Vec3(camera.x(), camera.y(), camera.z());
        return from.distanceTo(hit.getLocation());
    }

    /**
     * Picks the voxel coordinate along the viewport ray at an explicit world distance
     * {@code distance} blocks from the camera (even in mid-air), or {@code null} when outside the
     * presented world image.
     */
    public static BlockPos pickAirBlock(Minecraft client, double mouseX, double mouseY, double distance) {
        if (!EditorViewport.isActive() || client.level == null) {
            return null;
        }
        EditorViewport.Presentation presentation =
                EditorViewport.presentation(client.getWindow(), EditorViewport.viewportRect());
        if (!presentation.rect().contains(mouseX, mouseY)) {
            return null;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] dir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (dir == null) {
            return null;
        }
        Vec3 target = new Vec3(
                camera.x() + dir[0] * distance,
                camera.y() + dir[1] * distance,
                camera.z() + dir[2] * distance);
        return BlockPos.containing(target);
    }

    private static BlockHitResult raycastBlock(Minecraft client, double mouseX, double mouseY, double maxDistance) {
        if (!EditorViewport.isActive() || client.level == null) {
            return null;
        }
        EditorViewport.Presentation presentation =
                EditorViewport.presentation(client.getWindow(), EditorViewport.viewportRect());
        if (!presentation.rect().contains(mouseX, mouseY)) {
            return null;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] dir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (dir == null) {
            return null;
        }
        Vec3 from = new Vec3(camera.x(), camera.y(), camera.z());
        Vec3 to = from.add(dir[0] * maxDistance, dir[1] * maxDistance, dir[2] * maxDistance);
        BlockHitResult hit = client.level.clip(new ClipContext(
                from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit == null || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        return hit;
    }
}
