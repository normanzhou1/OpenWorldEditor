package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.FrustumSelectionMath;
import com.norman.openworldeditor.engine.world.BlockWriteClassifier;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Tool 7: 2D screen-rectangle frustum selector terminated at the foundation datum plane.
 * Cuts through walls to select machines, block entities, pipes, cables, and wires while ignoring
 * ordinary/foundation blocks and air.
 */
public final class FrustumSelectTool implements EditorTool {

    private static final int MAX_FRUSTUM_SCAN_RADIUS = 128;
    private static final double MAX_FRUSTUM_DISTANCE = 192.0;
    private static final int MAX_SELECTED_BLOCKS = 32768;

    private boolean draggingBox;
    private double startX;
    private double startY;
    private double currentX;
    private double currentY;

    @Override
    public String id() {
        return "frustum_select";
    }

    @Override
    public String titleKey() {
        return "tool.openworldeditor.frustum_select.name";
    }

    @Override
    public String statusHintKey() {
        return "status.openworldeditor.tool.frustum_select";
    }

    public boolean isDraggingBox() {
        return draggingBox;
    }

    public double[] dragRect() {
        double x0 = Math.min(startX, currentX);
        double y0 = Math.min(startY, currentY);
        double x1 = Math.max(startX, currentX);
        double y1 = Math.max(startY, currentY);
        return new double[]{x0, y0, x1 - x0, y1 - y0};
    }

    public void cancelDrag() {
        draggingBox = false;
    }

    @Override
    public boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        if (client == null || client.level == null) {
            return false;
        }
        if (!EditorTools.FOUNDATION.isGridVisible()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal(
                        "框选工具需要先开启基准平面（可在左侧「工具选项」或按 3 键开启）"));
            }
            return false;
        }
        draggingBox = true;
        startX = mouseX;
        startY = mouseY;
        currentX = mouseX;
        currentY = mouseY;
        return true;
    }

    @Override
    public boolean onMouseMove(Minecraft client, double mouseX, double mouseY) {
        if (!draggingBox) {
            return false;
        }
        currentX = mouseX;
        currentY = mouseY;
        return true;
    }

    @Override
    public boolean onLeftUp(Minecraft client, double mouseX, double mouseY) {
        if (!draggingBox) {
            return false;
        }
        currentX = mouseX;
        currentY = mouseY;
        draggingBox = false;
        if (client == null || client.level == null) {
            return true;
        }

        double x0 = Math.min(startX, currentX);
        double y0 = Math.min(startY, currentY);
        double x1 = Math.max(startX, currentX);
        double y1 = Math.max(startY, currentY);
        if (x1 - x0 < 4.0 || y1 - y0 < 4.0) {
            return true;
        }
        if (!EditorTools.FOUNDATION.isGridVisible()) {
            return true;
        }

        EditorCamera camera = EditorViewport.camera();
        double[] tl = EditorCameraController.worldDirection(client, camera, x0, y0);
        double[] tr = EditorCameraController.worldDirection(client, camera, x1, y0);
        double[] br = EditorCameraController.worldDirection(client, camera, x1, y1);
        double[] bl = EditorCameraController.worldDirection(client, camera, x0, y1);
        if (tl == null || tr == null || br == null || bl == null) {
            return true;
        }

        int datumY = EditorTools.FOUNDATION.datumY();
        var frustum = new FrustumSelectionMath.Frustum(
                camera.x(), camera.y(), camera.z(),
                tl, tr, br, bl,
                datumY,
                MAX_FRUSTUM_DISTANCE);

        Level level = client.level;
        BlockBox scan = frustum.computeScanBounds(level.getMinY(), level.getMaxY(), MAX_FRUSTUM_SCAN_RADIUS);

        LinkedHashSet<BlockPos> matched = new LinkedHashSet<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean truncated = false;
        outer:
        for (int y = scan.minY(); y <= scan.maxY(); y++) {
            for (int z = scan.minZ(); z <= scan.maxZ(); z++) {
                for (int x = scan.minX(); x <= scan.maxX(); x++) {
                    if (!frustum.containsBlockCenter(x, y, z)) {
                        continue;
                    }
                    pos.set(x, y, z);
                    if (!level.hasChunkAt(pos)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    if (!isIndustrialTarget(state)) {
                        continue;
                    }
                    BlockPos imm = pos.immutable();
                    if (matched.contains(imm)) {
                        continue;
                    }
                    List<BlockPos> whole = ModCompatRegistry.resolveWholeStructurePositions(level, imm, state);
                    if (whole.isEmpty()) {
                        matched.add(imm);
                    } else {
                        for (BlockPos part : whole) {
                            matched.add(part.immutable());
                        }
                    }
                    if (matched.size() >= MAX_SELECTED_BLOCKS) {
                        truncated = true;
                        break outer;
                    }
                }
            }
        }

        var window = client.getWindow();
        boolean ctrlDown = window != null && (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL));
        boolean altDown = window != null && (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT));

        if (altDown) {
            ClientIrregularSelection.removeAll(matched);
        } else if (ctrlDown) {
            ClientIrregularSelection.addAll(matched, "视锥框选");
        } else {
            ClientIrregularSelection.set(matched, "视锥框选");
        }

        if (client.player != null) {
            if (matched.isEmpty() && !ctrlDown && !altDown) {
                client.player.sendOverlayMessage(Component.literal(
                        "视锥内未找到机器 / 方块实体 / 管道 / 电线（已忽略普通与地基方块）"));
            } else {
                String suffix = truncated ? "（已达上限 " + MAX_SELECTED_BLOCKS + " 格）" : "";
                client.player.sendOverlayMessage(Component.literal(
                        "视锥框选：当前共选中 " + ClientIrregularSelection.size() + " 格工业方块" + suffix));
            }
        }
        return true;
    }

    public static boolean isIndustrialTarget(BlockState state) {
        if (state == null || state.isAir() || !state.getFluidState().isEmpty()) {
            return false;
        }
        Block block = state.getBlock();
        if (state.hasBlockEntity() || block instanceof EntityBlock) {
            return true;
        }
        if (ModCompatRegistry.owns(state) || ModCompatRegistry.isRelevant(state)) {
            return true;
        }
        if (block instanceof PipeBlock || block instanceof RedStoneWireBlock) {
            return true;
        }
        if (block instanceof CrossCollisionBlock || block instanceof WallBlock || block instanceof FenceGateBlock) {
            String path = BuiltInRegistries.BLOCK.getKey(block).getPath().toLowerCase(Locale.ROOT);
            return path.contains("pipe") || path.contains("cable") || path.contains("wire")
                    || path.contains("duct") || path.contains("conduit") || path.contains("tube")
                    || path.contains("bus");
        }
        if (BlockWriteClassifier.isModdedBlock(state) && BlockWriteClassifier.isConnectingBlock(state)) {
            return true;
        }
        return false;
    }

    @Override
    public void onDeactivate() {
        draggingBox = false;
    }
}
