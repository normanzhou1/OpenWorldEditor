package com.norman.client.viewport;

import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

    /** Result of a surface raycast carrying block position, placement surface Y, and camera distance. */
    public record SurfacePick(BlockPos pos, int surfaceY, double distance) {
    }

    /** Result of an adjacent-face raycast placing into one of the 6 neighboring cells around {@code hitBlock}. */
    public record AdjacentPick(BlockPos hitBlock, Direction hitFace, BlockPos adjacentPos, double distance) {
    }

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
     * Picks a solid block surface for coarse placement: {@code surfaceY = hit.getY() + 1},
     * carrying the exact Euclidean distance from the camera eye.
     */
    public static SurfacePick pickSolidSurface(Minecraft client, double mouseX, double mouseY, double maxDistance) {
        BlockHitResult hit = raycastBlock(client, mouseX, mouseY, maxDistance);
        if (hit == null) {
            return null;
        }
        EditorCamera camera = EditorViewport.camera();
        Vec3 from = new Vec3(camera.x(), camera.y(), camera.z());
        BlockPos pos = hit.getBlockPos();
        return new SurfacePick(pos, pos.getY() + 1, from.distanceTo(hit.getLocation()));
    }

    /**
     * Picks the adjacent empty-side neighbor cell ({@code hitBlock.relative(hitFace)}) among the 6
     * faces of the targeted block, along with Euclidean distance from the camera eye.
     */
    public static AdjacentPick pickAdjacentSurface(Minecraft client, double mouseX, double mouseY, double maxDistance) {
        BlockHitResult hit = raycastBlock(client, mouseX, mouseY, maxDistance);
        if (hit == null) {
            return null;
        }
        EditorCamera camera = EditorViewport.camera();
        Vec3 from = new Vec3(camera.x(), camera.y(), camera.z());
        BlockPos pos = hit.getBlockPos();
        Direction face = hit.getDirection();
        return new AdjacentPick(pos, face, pos.relative(face), from.distanceTo(hit.getLocation()));
    }

    /**
     * Intersects the viewport ray with horizontal plane {@code y = planeY} and returns a
     * {@link SurfacePick} at {@code surfaceY} with the ray distance {@code t}, or {@code null}.
     */
    public static SurfacePick pickHorizontalPlaneSurface(
            Minecraft client, double mouseX, double mouseY, double planeY, int surfaceY, double maxDistance) {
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
        if (dir == null || Math.abs(dir[1]) <= 1e-5) {
            return null;
        }
        double t = (planeY - camera.y()) / dir[1];
        if (t <= 0.5 || t > maxDistance) {
            return null;
        }
        double hitX = camera.x() + dir[0] * t;
        double hitZ = camera.z() + dir[2] * t;
        BlockPos pos = new BlockPos(
                (int) Math.floor(hitX),
                surfaceY - 1,
                (int) Math.floor(hitZ));
        return new SurfacePick(pos, surfaceY, t);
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

    /**
     * Intersects the viewport camera ray with horizontal plane {@code y = planeY} and returns the
     * voxel column directly beneath the plane (i.e. at {@code floor(planeY - 0.5)}), or {@code null}
     * if nearly parallel, behind the camera, or beyond {@code maxDistance}.
     */
    public static BlockPos pickHorizontalPlane(
            Minecraft client, double mouseX, double mouseY, double planeY, double maxDistance) {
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
        if (dir == null || Math.abs(dir[1]) <= 1e-5) {
            return null;
        }
        double t = (planeY - camera.y()) / dir[1];
        if (t <= 0.5 || t > maxDistance) {
            return null;
        }
        double hitX = camera.x() + dir[0] * t;
        double hitZ = camera.z() + dir[2] * t;
        return new BlockPos(
                (int) Math.floor(hitX),
                (int) Math.floor(planeY - 0.5),
                (int) Math.floor(hitZ));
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
