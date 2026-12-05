package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.EditorClientNetwork;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.viewport.BlueprintPreviewMesh;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.placement.PlacementStrokePlanner;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.world.BlockStateTransformHelper;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Placement tool (hotkey {@code 4}): DSP-inspired brush placement for single blocks and (in Phase 3)
 * integrated blueprints with 6-neighbor / datum-plane snapping, {@code Ctrl+Scroll} mid-air mode,
 * drag-to-tile + reverse-drag-to-erase, red conflict highlighting, and single-transaction 2PC history.
 */
public final class PlacementTool implements EditorTool {

    public enum Mode {
        BLOCK,
        BLUEPRINT
    }

    private static final double AIR_MIN_DISTANCE = 2.0;
    private static final double AIR_MAX_DISTANCE = ViewportPicking.REACH_BLOCKS;
    private static final double AIR_DEFAULT_DISTANCE = 12.0;

    private final PlacementStrokePlanner strokePlanner = new PlacementStrokePlanner();

    private Mode mode = Mode.BLOCK;
    private boolean airTargetMode;
    private double airTargetDistance = AIR_DEFAULT_DISTANCE;
    private double lastSnapDistance = AIR_DEFAULT_DISTANCE;

    private boolean forcePlace;
    private boolean protectBlueprintAir;
    private boolean smartCopy;
    private int tilingSpacing;
    private HorizontalTransform transform = HorizontalTransform.IDENTITY;

    private BlockPos hoveredOrigin;
    private boolean stroking;
    private final List<BlockPos> previewOrigins = new ArrayList<>();
    private final List<BlockPos> conflictCells = new ArrayList<>();
    private int totalConflictCount;

    private BlockState cachedBlockState;
    private HorizontalTransform cachedBlockTransform;
    private BlueprintPreviewMesh cachedBlockMesh;
    private int uiVersion;

    @Override
    public String id() {
        return "placement";
    }

    @Override
    public String titleKey() {
        return "tool.openworldeditor.placement.name";
    }

    @Override
    public String statusHintKey() {
        return "status.openworldeditor.tool.placement";
    }

    public int uiVersion() {
        return uiVersion;
    }

    public Mode mode() {
        return mode;
    }

    public boolean isAirTargetMode() {
        return airTargetMode;
    }

    public double airTargetDistance() {
        return airTargetDistance;
    }

    public void setAirTargetMode(boolean enabled) {
        if (airTargetMode != enabled) {
            airTargetMode = enabled;
            uiVersion++;
        }
    }

    public void toggleAirTargetMode() {
        setAirTargetMode(!airTargetMode);
    }

    public boolean isForcePlace() {
        return forcePlace;
    }

    public void toggleForcePlace() {
        forcePlace = !forcePlace;
        refreshConflicts(Minecraft.getInstance());
        uiVersion++;
    }

    public boolean isProtectBlueprintAir() {
        return protectBlueprintAir;
    }

    public void toggleProtectBlueprintAir() {
        protectBlueprintAir = !protectBlueprintAir;
        refreshConflicts(Minecraft.getInstance());
        uiVersion++;
    }

    public boolean isSmartCopy() {
        return smartCopy;
    }

    public void toggleSmartCopy() {
        smartCopy = !smartCopy;
        uiVersion++;
    }

    public int tilingSpacing() {
        return tilingSpacing;
    }

    public void setTilingSpacing(int spacing) {
        int clamped = Math.max(0, Math.min(32, spacing));
        if (clamped != tilingSpacing) {
            tilingSpacing = clamped;
            uiVersion++;
        }
    }

    public HorizontalTransform transform() {
        return transform;
    }

    public void rotateCw90() {
        transform = transform.rotateCw90();
        cachedBlockMesh = null;
        uiVersion++;
    }

    public void rotateCcw90() {
        transform = transform.rotateCcw90();
        cachedBlockMesh = null;
        uiVersion++;
    }

    public void mirrorX() {
        transform = transform.mirrorWorldX();
        cachedBlockMesh = null;
        uiVersion++;
    }

    public void mirrorZ() {
        transform = transform.mirrorWorldZ();
        cachedBlockMesh = null;
        uiVersion++;
    }

    public boolean isStroking() {
        return stroking;
    }

    public List<BlockPos> previewOrigins() {
        return previewOrigins;
    }

    public List<BlockPos> conflictCells() {
        return conflictCells;
    }

    public int totalConflictCount() {
        return totalConflictCount;
    }

    public BlockState effectiveBlockState() {
        return BlockStateTransformHelper.transformState(ClientBlockPalette.selected(), transform);
    }

    /** Returns the baked 1×1×1 mesh for the active palette block under current horizontal transform. */
    public BlueprintPreviewMesh ensureMesh(Minecraft client) {
        BlockState effective = effectiveBlockState();
        if (effective.isAir()) {
            return null;
        }
        if (cachedBlockMesh != null
                && effective.equals(cachedBlockState)
                && transform.equals(cachedBlockTransform)) {
            return cachedBlockMesh;
        }
        PalettedVolume<BlockState, CompoundTag> single =
                PalettedVolume.empty(1, 1, 1, Blocks.AIR.defaultBlockState());
        single.set(0, 0, 0, effective);
        cachedBlockMesh = BlueprintPreviewMesh.bake(client, single);
        cachedBlockState = effective;
        cachedBlockTransform = transform;
        return cachedBlockMesh;
    }

    public void cancelStroke() {
        if (!stroking) {
            return;
        }
        stroking = false;
        strokePlanner.clear();
        rebuildPreviewOrigins(Minecraft.getInstance());
        uiVersion++;
    }

    public void resetSessionState() {
        onDeactivate();
        mode = Mode.BLOCK;
        forcePlace = false;
        protectBlueprintAir = false;
        smartCopy = false;
        tilingSpacing = 0;
        transform = HorizontalTransform.IDENTITY;
        cachedBlockMesh = null;
        cachedBlockState = null;
        uiVersion++;
    }

    @Override
    public boolean onMouseWheel(Minecraft client, double mouseX, double mouseY, double deltaY) {
        if (client == null || client.getWindow() == null || deltaY == 0.0) {
            return false;
        }
        var window = client.getWindow();
        boolean ctrlDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
        if (!ctrlDown) {
            return false;
        }
        if (!airTargetMode) {
            double hitDist = pickSnapDistance(client, mouseX, mouseY);
            airTargetDistance = clampAirDistance(Math.round(hitDist > 0.0 ? hitDist : lastSnapDistance));
            airTargetMode = true;
        }
        boolean shiftDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT);
        double step = shiftDown ? 4.0 : 1.0;
        airTargetDistance = clampAirDistance(airTargetDistance + Math.signum(deltaY) * step);
        updateTargetFromCursor(client, mouseX, mouseY);
        uiVersion++;
        return true;
    }

    @Override
    public boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        if (client == null || client.level == null) {
            return false;
        }
        if (ClientHistoryManager.isServerBusy()) {
            client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            return true;
        }
        BlockPos target = resolveTargetBlockPos(client, mouseX, mouseY);
        if (target == null) {
            return true;
        }
        hoveredOrigin = target;
        stroking = true;
        strokePlanner.beginBlockStroke(target.getX(), target.getY(), target.getZ());
        rebuildPreviewOrigins(client);
        uiVersion++;
        return true;
    }

    @Override
    public boolean onMouseMove(Minecraft client, double mouseX, double mouseY) {
        if (stroking) {
            updateStrokeFromCursor(client, mouseX, mouseY);
            return true;
        }
        if (!EditorCameraController.isLooking()
                && !EditorCameraController.isOrbiting()
                && !EditorCameraController.isPanning()) {
            updateTargetFromCursor(client, mouseX, mouseY);
        }
        return false;
    }

    @Override
    public boolean onLeftUp(Minecraft client, double mouseX, double mouseY) {
        if (stroking) {
            commitStroke(client);
            return true;
        }
        return false;
    }

    @Override
    public void onFrameUpdate(Minecraft client, double mouseX, double mouseY, boolean leftButtonDown) {
        if (stroking) {
            if (!leftButtonDown) {
                commitStroke(client);
                return;
            }
            updateStrokeFromCursor(client, mouseX, mouseY);
            return;
        }
        if (!EditorCameraController.isLooking()
                && !EditorCameraController.isOrbiting()
                && !EditorCameraController.isPanning()) {
            updateTargetFromCursor(client, mouseX, mouseY);
        }
    }

    @Override
    public void onDeactivate() {
        stroking = false;
        strokePlanner.clear();
        hoveredOrigin = null;
        previewOrigins.clear();
        conflictCells.clear();
        totalConflictCount = 0;
        airTargetMode = false;
    }

    private void updateTargetFromCursor(Minecraft client, double mouseX, double mouseY) {
        BlockPos target = resolveTargetBlockPos(client, mouseX, mouseY);
        if ((target == null && hoveredOrigin == null) || (target != null && target.equals(hoveredOrigin))) {
            return;
        }
        hoveredOrigin = target;
        rebuildPreviewOrigins(client);
    }

    private void updateStrokeFromCursor(Minecraft client, double mouseX, double mouseY) {
        BlockPos target = resolveTargetBlockPos(client, mouseX, mouseY);
        if (target == null) {
            return;
        }
        hoveredOrigin = target;
        strokePlanner.advanceBlockStroke(target.getX(), target.getY(), target.getZ());
        rebuildPreviewOrigins(client);
        uiVersion++;
    }

    private void commitStroke(Minecraft client) {
        stroking = false;
        List<PlacementStrokePlanner.GridPoint> pts = List.copyOf(strokePlanner.blockPoints());
        strokePlanner.clear();
        if (pts.isEmpty() || client == null || client.level == null) {
            rebuildPreviewOrigins(client);
            uiVersion++;
            return;
        }
        if (ClientHistoryManager.isServerBusy()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            }
            rebuildPreviewOrigins(client);
            uiVersion++;
            return;
        }
        long[] packed = new long[pts.size()];
        for (int i = 0; i < pts.size(); i++) {
            var p = pts.get(i);
            packed[i] = BlockPos.asLong(p.x(), p.y(), p.z());
        }
        BlockState effective = effectiveBlockState();
        var stateId = com.norman.openworldeditor.engine.world.BlockStateCodecHelper.toBlockStateId(effective);
        byte[] compatBytes = ClientBlockPalette.selectedCompatBytes();
        String blockName = ModCompatRegistry.formatPaletteLabel(
                effective, ClientBlockPalette.selectedEntry().compatTag()).getString();
        String summary = String.format("放置 %d 格 %s", packed.length, blockName);

        ClientHistoryManager.markServerRequestStarted();
        EditorClientNetwork.sendPlaceBlocks(stateId, compatBytes, packed, forcePlace, summary);
        rebuildPreviewOrigins(client);
        uiVersion++;
    }

    private void rebuildPreviewOrigins(Minecraft client) {
        previewOrigins.clear();
        if (stroking) {
            for (var p : strokePlanner.blockPoints()) {
                previewOrigins.add(new BlockPos(p.x(), p.y(), p.z()));
            }
        } else if (hoveredOrigin != null) {
            previewOrigins.add(hoveredOrigin);
        }
        refreshConflicts(client);
    }

    private void refreshConflicts(Minecraft client) {
        conflictCells.clear();
        totalConflictCount = 0;
        if (client == null || client.level == null) {
            return;
        }
        for (BlockPos pos : previewOrigins) {
            if (!client.level.getBlockState(pos).isAir()) {
                totalConflictCount++;
                if (conflictCells.size() < 4096) {
                    conflictCells.add(pos);
                }
            }
        }
    }

    private BlockPos resolveTargetBlockPos(Minecraft client, double mouseX, double mouseY) {
        if (client == null || client.level == null) {
            return null;
        }
        if (airTargetMode) {
            return ViewportPicking.pickAirBlock(client, mouseX, mouseY, airTargetDistance);
        }
        ViewportPicking.AdjacentPick adj =
                ViewportPicking.pickAdjacentSurface(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
        ViewportPicking.SurfacePick datum = null;
        if (EditorTools.FOUNDATION.isDatumInitialized() && EditorTools.FOUNDATION.isGridVisible()) {
            int datumY = EditorTools.FOUNDATION.datumY();
            datum = ViewportPicking.pickHorizontalPlaneSurface(
                    client, mouseX, mouseY, datumY + 1.0, datumY + 1, ViewportPicking.REACH_BLOCKS);
        }
        if (adj == null && datum == null) {
            return null;
        }
        if (datum != null && (adj == null || datum.distance() < adj.distance())) {
            lastSnapDistance = datum.distance();
            return new BlockPos(datum.pos().getX(), datum.surfaceY(), datum.pos().getZ());
        }
        lastSnapDistance = adj.distance();
        return adj.adjacentPos();
    }

    private double pickSnapDistance(Minecraft client, double mouseX, double mouseY) {
        ViewportPicking.AdjacentPick adj =
                ViewportPicking.pickAdjacentSurface(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
        ViewportPicking.SurfacePick datum = null;
        if (EditorTools.FOUNDATION.isDatumInitialized() && EditorTools.FOUNDATION.isGridVisible()) {
            int datumY = EditorTools.FOUNDATION.datumY();
            datum = ViewportPicking.pickHorizontalPlaneSurface(
                    client, mouseX, mouseY, datumY + 1.0, datumY + 1, ViewportPicking.REACH_BLOCKS);
        }
        if (adj == null && datum == null) {
            return -1.0;
        }
        if (datum != null && (adj == null || datum.distance() < adj.distance())) {
            return datum.distance();
        }
        return adj.distance();
    }

    private static double clampAirDistance(double d) {
        return Math.max(AIR_MIN_DISTANCE, Math.min(AIR_MAX_DISTANCE, d));
    }
}
