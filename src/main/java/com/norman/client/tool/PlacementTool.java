package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.EditorClientNetwork;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.viewport.BlueprintPreviewMesh;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.blueprint.Blueprint;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintCodec;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintStorage;
import com.norman.openworldeditor.engine.core.blueprint.BomCalculator;
import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.placement.BlueprintTerrainFitter;
import com.norman.openworldeditor.engine.core.placement.PlacementStrokePlanner;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.world.BlockStateCodecHelper;
import com.norman.openworldeditor.engine.world.BlockStateTransformHelper;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import com.norman.openworldeditor.network.protocol.ClientEditorState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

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

    public enum BlueprintSource {
        NONE,
        FILE,
        CLIPBOARD,
        PALETTE_MULTIBLOCK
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
    private boolean hoveredSnappedToDatum;
    private boolean stroking;
    private final List<BlockPos> previewOrigins = new ArrayList<>();
    private final List<BlockPos> conflictCells = new ArrayList<>();
    private final Set<Long> conflictingStampOrigins = new HashSet<>();
    private int conflictingStampCount;
    private int totalConflictCount;

    private BlockState cachedBlockState;
    private HorizontalTransform cachedBlockTransform;
    private BlueprintPreviewMesh cachedBlockMesh;

    private Blueprint loadedBlueprint;
    private PalettedVolume<BlockState, CompoundTag> baseBlueprintVolume;
    private BomCalculator.Bom blueprintBom = new BomCalculator.Bom(List.of(), 0);
    private String blueprintName = "";
    private BlueprintSource blueprintSource = BlueprintSource.NONE;
    private boolean usePlacementSlot;
    private byte[] pendingUploadBytes;
    private boolean placementSlotUploaded;
    private ClientBlockPalette.PaletteEntry syncedPaletteEntry;
    private PalettedVolume<BlockState, CompoundTag> cachedTransformedVolume;
    private HorizontalTransform cachedTransformedTx;
    private BlueprintPreviewMesh cachedBlueprintMesh;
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

    public boolean hasBlueprint() {
        return baseBlueprintVolume != null;
    }

    public String blueprintName() {
        return blueprintName;
    }

    public BlueprintSource blueprintSource() {
        return blueprintSource;
    }

    public BomCalculator.Bom blueprintBom() {
        return blueprintBom;
    }

    public int currentSizeX() {
        return baseBlueprintVolume == null ? 1 : transform.transformedSizeX(
                baseBlueprintVolume.sizeX(), baseBlueprintVolume.sizeZ());
    }

    public int currentSizeY() {
        return baseBlueprintVolume == null ? 1 : baseBlueprintVolume.sizeY();
    }

    public int currentSizeZ() {
        return baseBlueprintVolume == null ? 1 : transform.transformedSizeZ(
                baseBlueprintVolume.sizeX(), baseBlueprintVolume.sizeZ());
    }

    public Set<Long> conflictingStampOrigins() {
        return conflictingStampOrigins;
    }

    public int conflictingStampCount() {
        return conflictingStampCount;
    }

    /** Loads a blueprint file directly into PlacementTool (Blueprint Mode) and uploads it. */
    public boolean loadBlueprintFile(Minecraft client, Path file) {
        try {
            Blueprint bp = BlueprintStorage.load(file);
            byte[] canonicalBytes = BlueprintCodec.write(bp);
            int missingBlocks = BlockStateTransformHelper.countUnknownBlocks(bp);
            PalettedVolume<BlockState, CompoundTag> live = BlockStateTransformHelper.fromBlueprint(bp);
            ClientBlueprintPreview.cancel();
            this.loadedBlueprint = bp;
            this.baseBlueprintVolume = live;
            this.blueprintBom = BomCalculator.compute(bp.volume());
            this.blueprintName = bp.metadata().name();
            this.blueprintSource = BlueprintSource.FILE;
            this.usePlacementSlot = true;
            this.pendingUploadBytes = canonicalBytes;
            this.placementSlotUploaded = false;
            this.mode = Mode.BLUEPRINT;
            this.transform = HorizontalTransform.IDENTITY;
            this.cachedTransformedVolume = null;
            this.cachedTransformedTx = null;
            this.cachedBlueprintMesh = null;
            this.stroking = false;
            this.strokePlanner.clear();
            if (ClientEditorState.isActive()) {
                EditorClientNetwork.uploadBlueprint(bp.metadata().name(), canonicalBytes, true);
                this.placementSlotUploaded = true;
            }
            EditorTools.select(EditorTools.PLACEMENT);
            rebuildPreviewOrigins(client);
            uiVersion++;
            if (client != null && client.player != null) {
                String warn = missingBlocks > 0 ? "（已跳过 " + missingBlocks + " 个未安装模组方块）" : "";
                client.player.sendOverlayMessage(Component.literal(
                        "已载入至放置工具：" + bp.metadata().name() + "（"
                                + bp.metadata().sizeX() + "×" + bp.metadata().sizeY() + "×" + bp.metadata().sizeZ()
                                + "，共 " + blueprintBom.totalNonAirBlocks() + " 格）" + warn));
            }
            return true;
        } catch (Exception e) {
            if (client != null && client.player != null) {
                client.player.sendOverlayMessage(Component.literal("读取蓝图失败: " + e.getMessage()));
            }
            return false;
        }
    }

    /** Loads the active clipboard blueprint into PlacementTool (Blueprint Mode). */
    public boolean loadFromClipboard(Minecraft client) {
        if (!ClientBlueprintPreview.hasClipboard()) {
            if (client != null && client.player != null) {
                client.player.sendOverlayMessage(Component.literal("剪贴板为空，请先 Ctrl+C 复制或导入蓝图"));
            }
            return false;
        }
        ClientBlueprintPreview.cancel();
        this.loadedBlueprint = ClientBlueprintPreview.clipboardBlueprint();
        this.baseBlueprintVolume = ClientBlueprintPreview.clipboardBaseVolume();
        this.blueprintBom = ClientBlueprintPreview.clipboardBom();
        this.blueprintName = ClientBlueprintPreview.clipboardName();
        this.blueprintSource = BlueprintSource.CLIPBOARD;
        this.usePlacementSlot = false;
        this.pendingUploadBytes = null;
        this.placementSlotUploaded = true;
        this.mode = Mode.BLUEPRINT;
        this.transform = HorizontalTransform.IDENTITY;
        this.cachedTransformedVolume = null;
        this.cachedTransformedTx = null;
        this.cachedBlueprintMesh = null;
        this.stroking = false;
        this.strokePlanner.clear();
        EditorTools.select(EditorTools.PLACEMENT);
        rebuildPreviewOrigins(client);
        uiVersion++;
        if (client != null && client.player != null) {
            client.player.sendOverlayMessage(Component.literal(
                    "已从剪贴板载入至放置工具：" + blueprintName));
        }
        return true;
    }

    public void switchToBlockMode() {
        blueprintSource = BlueprintSource.NONE;
        syncedPaletteEntry = null;
        clearBlueprintState();
        mode = Mode.BLOCK;
        stroking = false;
        strokePlanner.clear();
        syncPaletteMultiblock(Minecraft.getInstance());
        rebuildPreviewOrigins(Minecraft.getInstance());
        uiVersion++;
    }

    public void onPaletteSelectionChanged(Minecraft client) {
        syncPaletteMultiblock(client);
    }

    /**
     * Automatically switches between single-block mode and a tightly-fitted machine blueprint when
     * the active palette entry is a single-item multiblock machine (unless a file/clipboard
     * blueprint is explicitly loaded).
     */
    public void syncPaletteMultiblock(Minecraft client) {
        if (mode == Mode.BLUEPRINT
                && (blueprintSource == BlueprintSource.FILE || blueprintSource == BlueprintSource.CLIPBOARD)) {
            ensurePlacementSlotUploaded();
            return;
        }
        ClientBlockPalette.PaletteEntry current = ClientBlockPalette.selectedEntry();
        if (!Objects.equals(current, syncedPaletteEntry)) {
            syncedPaletteEntry = current;
            PalettedVolume<BlockState, CompoundTag> vol =
                    ModCompatRegistry.synthesizePlacementVolume(current.state());
            if (vol != null) {
                String name = ModCompatRegistry
                        .formatPaletteLabel(current.state(), current.compatTag())
                        .getString();
                Blueprint bp = BlockStateTransformHelper.toBlueprint(vol, name, "auto", CopyStrategy.FULL_DATA);
                byte[] bytes;
                try {
                    bytes = BlueprintCodec.write(bp);
                } catch (IOException e) {
                    warnUnsupportedTransform("编码多方块蓝图失败: " + e.getMessage());
                    return;
                }
                this.loadedBlueprint = bp;
                this.baseBlueprintVolume = vol;
                this.blueprintBom = BomCalculator.compute(bp.volume());
                this.blueprintName = name;
                this.blueprintSource = BlueprintSource.PALETTE_MULTIBLOCK;
                this.usePlacementSlot = true;
                this.pendingUploadBytes = bytes;
                this.placementSlotUploaded = false;
                this.mode = Mode.BLUEPRINT;
                this.transform = HorizontalTransform.IDENTITY;
                this.smartCopy = false;
                invalidateTransformCaches();
                this.stroking = false;
                this.strokePlanner.clear();
                rebuildPreviewOrigins(client);
                uiVersion++;
            } else if (blueprintSource == BlueprintSource.PALETTE_MULTIBLOCK) {
                clearBlueprintState();
                this.mode = Mode.BLOCK;
                this.stroking = false;
                this.strokePlanner.clear();
                rebuildPreviewOrigins(client);
                uiVersion++;
            }
        }
        ensurePlacementSlotUploaded();
    }

    private void ensurePlacementSlotUploaded() {
        if (mode == Mode.BLUEPRINT
                && usePlacementSlot
                && !placementSlotUploaded
                && pendingUploadBytes != null
                && ClientEditorState.isActive()) {
            EditorClientNetwork.uploadBlueprint(blueprintName, pendingUploadBytes, true);
            placementSlotUploaded = true;
        }
    }

    private void clearBlueprintState() {
        loadedBlueprint = null;
        baseBlueprintVolume = null;
        blueprintBom = new BomCalculator.Bom(List.of(), 0);
        blueprintName = "";
        blueprintSource = BlueprintSource.NONE;
        usePlacementSlot = false;
        pendingUploadBytes = null;
        placementSlotUploaded = false;
        invalidateTransformCaches();
    }

    public HorizontalTransform transform() {
        return transform;
    }

    public void rotateCw90() {
        tryApplyTransform(transform.rotateCw90());
    }

    public void rotateCcw90() {
        tryApplyTransform(transform.rotateCcw90());
    }

    public void mirrorX() {
        if (mode == Mode.BLUEPRINT && blueprintSource == BlueprintSource.PALETTE_MULTIBLOCK) {
            warnUnsupportedTransform("多方块机器仅支持旋转 (R)，不支持镜像");
            return;
        }
        tryApplyTransform(transform.mirrorWorldX());
    }

    public void mirrorZ() {
        if (mode == Mode.BLUEPRINT && blueprintSource == BlueprintSource.PALETTE_MULTIBLOCK) {
            warnUnsupportedTransform("多方块机器仅支持旋转 (R)，不支持镜像");
            return;
        }
        tryApplyTransform(transform.mirrorWorldZ());
    }

    private void tryApplyTransform(HorizontalTransform next) {
        HorizontalTransform previous = transform;
        transform = next;
        invalidateTransformCaches();
        try {
            if (mode == Mode.BLUEPRINT && hasBlueprint()) {
                ensureTransformedBlueprintVolume();
            }
            refreshConflicts(Minecraft.getInstance());
            uiVersion++;
        } catch (IllegalArgumentException e) {
            transform = previous;
            invalidateTransformCaches();
            warnUnsupportedTransform("当前蓝图不支持该变换: " + e.getMessage());
        }
    }

    private static void warnUnsupportedTransform(String msg) {
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.player != null) {
            client.player.sendOverlayMessage(Component.literal(msg));
        }
    }

    private void invalidateTransformCaches() {
        cachedBlockMesh = null;
        cachedTransformedVolume = null;
        cachedTransformedTx = null;
        cachedBlueprintMesh = null;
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

    /** Returns the baked ghost mesh for either the active block or the active blueprint. */
    public BlueprintPreviewMesh ensureMesh(Minecraft client) {
        if (mode == Mode.BLUEPRINT && baseBlueprintVolume != null) {
            PalettedVolume<BlockState, CompoundTag> vol = ensureTransformedBlueprintVolume();
            if (vol == null) {
                return null;
            }
            if (cachedBlueprintMesh != null && transform.equals(cachedTransformedTx)) {
                return cachedBlueprintMesh;
            }
            cachedBlueprintMesh = BlueprintPreviewMesh.bake(client, vol);
            return cachedBlueprintMesh;
        }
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

    private PalettedVolume<BlockState, CompoundTag> ensureTransformedBlueprintVolume() {
        if (baseBlueprintVolume == null) {
            return null;
        }
        if (cachedTransformedVolume == null || !transform.equals(cachedTransformedTx)) {
            cachedTransformedVolume = BlockStateTransformHelper.transformVolume(
                    baseBlueprintVolume, transform, CopyStrategy.FULL_DATA);
            cachedTransformedTx = transform;
            cachedBlueprintMesh = null;
        }
        return cachedTransformedVolume;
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
        clearBlueprintState();
        syncedPaletteEntry = null;
        forcePlace = false;
        protectBlueprintAir = false;
        smartCopy = false;
        tilingSpacing = 0;
        transform = HorizontalTransform.IDENTITY;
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
        syncPaletteMultiblock(client);
        BlockPos target = resolveTargetOrigin(client, mouseX, mouseY);
        if (target == null) {
            return true;
        }
        hoveredOrigin = target;
        stroking = true;
        if (mode == Mode.BLUEPRINT && hasBlueprint()) {
            strokePlanner.beginBlueprintStroke(
                    target.getX(), target.getY(), target.getZ(),
                    currentSizeX(), currentSizeY(), currentSizeZ(),
                    tilingSpacing);
        } else {
            strokePlanner.beginBlockStroke(target.getX(), target.getY(), target.getZ());
        }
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
        syncPaletteMultiblock(client);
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
        hoveredSnappedToDatum = false;
        previewOrigins.clear();
        conflictCells.clear();
        conflictingStampOrigins.clear();
        conflictingStampCount = 0;
        totalConflictCount = 0;
        airTargetMode = false;
    }

    private void updateTargetFromCursor(Minecraft client, double mouseX, double mouseY) {
        BlockPos target = resolveTargetOrigin(client, mouseX, mouseY);
        if ((target == null && hoveredOrigin == null) || (target != null && target.equals(hoveredOrigin))) {
            return;
        }
        hoveredOrigin = target;
        rebuildPreviewOrigins(client);
    }

    private void updateStrokeFromCursor(Minecraft client, double mouseX, double mouseY) {
        BlockPos target = resolveTargetOrigin(client, mouseX, mouseY);
        if (target == null) {
            return;
        }
        hoveredOrigin = target;
        if (mode == Mode.BLUEPRINT && hasBlueprint()) {
            final int sx = currentSizeX();
            final int sy = currentSizeY();
            final int sz = currentSizeZ();
            final boolean fitTerrain = !airTargetMode && !hoveredSnappedToDatum;
            BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
            strokePlanner.advanceBlueprintStroke(target.getX(), target.getY(), target.getZ(), (ox, hintY, oz) -> {
                if (!fitTerrain || client.level == null) {
                    return hintY;
                }
                return BlueprintTerrainFitter.fitY(ox, hintY, oz, sx, sy, sz,
                        (x, y, z) -> !client.level.getBlockState(probe.set(x, y, z)).isAir());
            });
        } else {
            strokePlanner.advanceBlockStroke(target.getX(), target.getY(), target.getZ());
        }
        rebuildPreviewOrigins(client);
        uiVersion++;
    }

    private void commitStroke(Minecraft client) {
        stroking = false;
        if (mode == Mode.BLUEPRINT && hasBlueprint()) {
            List<PlacementStrokePlanner.BlueprintStamp> stamps = List.copyOf(strokePlanner.blueprintStamps());
            strokePlanner.clear();
            if (stamps.isEmpty() || client == null || client.level == null) {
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
            long[] packedOrigins = new long[stamps.size()];
            for (int i = 0; i < stamps.size(); i++) {
                var s = stamps.get(i);
                packedOrigins[i] = BlockPos.asLong(s.ox(), s.oy(), s.oz());
            }
            ClientHistoryManager.markServerRequestStarted();
            ensurePlacementSlotUploaded();
            EditorClientNetwork.sendPlaceBlueprintStroke(
                    packedOrigins,
                    transform.mirror(),
                    transform.rotation(),
                    protectBlueprintAir,
                    forcePlace,
                    smartCopy,
                    usePlacementSlot);
            rebuildPreviewOrigins(client);
            uiVersion++;
            return;
        }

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
        var stateId = BlockStateCodecHelper.toBlockStateId(effective);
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
            if (mode == Mode.BLUEPRINT && hasBlueprint()) {
                for (var s : strokePlanner.blueprintStamps()) {
                    previewOrigins.add(new BlockPos(s.ox(), s.oy(), s.oz()));
                }
            } else {
                for (var p : strokePlanner.blockPoints()) {
                    previewOrigins.add(new BlockPos(p.x(), p.y(), p.z()));
                }
            }
        } else if (hoveredOrigin != null) {
            previewOrigins.add(hoveredOrigin);
        }
        refreshConflicts(client);
    }

    private void refreshConflicts(Minecraft client) {
        conflictCells.clear();
        conflictingStampOrigins.clear();
        conflictingStampCount = 0;
        totalConflictCount = 0;
        if (client == null || client.level == null) {
            return;
        }
        if (mode == Mode.BLUEPRINT && hasBlueprint()) {
            PalettedVolume<BlockState, CompoundTag> vol = ensureTransformedBlueprintVolume();
            if (vol == null) {
                return;
            }
            int sx = vol.sizeX();
            int sy = vol.sizeY();
            int sz = vol.sizeZ();
            BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
            for (BlockPos origin : previewOrigins) {
                boolean stampConflict = false;
                int perStampShown = 0;
                for (int ly = 0; ly < sy; ly++) {
                    int wy = origin.getY() + ly;
                    for (int lz = 0; lz < sz; lz++) {
                        int wz = origin.getZ() + lz;
                        for (int lx = 0; lx < sx; lx++) {
                            BlockState bpState = vol.get(lx, ly, lz);
                            if (!protectBlueprintAir && (bpState == null || bpState.isAir())) {
                                continue;
                            }
                            probe.set(origin.getX() + lx, wy, wz);
                            if (!client.level.getBlockState(probe).isAir()) {
                                totalConflictCount++;
                                stampConflict = true;
                                if (perStampShown < 1024 && conflictCells.size() < 4096) {
                                    conflictCells.add(probe.immutable());
                                    perStampShown++;
                                }
                            }
                        }
                    }
                }
                if (stampConflict) {
                    conflictingStampOrigins.add(origin.asLong());
                    conflictingStampCount++;
                }
            }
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

    private BlockPos resolveTargetOrigin(Minecraft client, double mouseX, double mouseY) {
        if (client == null || client.level == null) {
            return null;
        }
        if (mode == Mode.BLUEPRINT && hasBlueprint()) {
            int sx = currentSizeX();
            int sy = currentSizeY();
            int sz = currentSizeZ();
            if (airTargetMode) {
                hoveredSnappedToDatum = false;
                BlockPos air = ViewportPicking.pickAirBlock(client, mouseX, mouseY, airTargetDistance);
                return air == null ? null : new BlockPos(air.getX() - sx / 2, air.getY(), air.getZ() - sz / 2);
            }
            ViewportPicking.SurfacePick solid =
                    ViewportPicking.pickSolidSurface(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
            ViewportPicking.SurfacePick datum = null;
            if (EditorTools.FOUNDATION.isDatumInitialized() && EditorTools.FOUNDATION.isGridVisible()) {
                int datumY = EditorTools.FOUNDATION.datumY();
                datum = ViewportPicking.pickHorizontalPlaneSurface(
                        client, mouseX, mouseY, datumY + 1.0, datumY + 1, ViewportPicking.REACH_BLOCKS);
            }
            if (solid == null && datum == null) {
                return null;
            }
            if (datum != null && (solid == null || datum.distance() < solid.distance())) {
                lastSnapDistance = datum.distance();
                hoveredSnappedToDatum = true;
                return new BlockPos(
                        datum.pos().getX() - sx / 2,
                        datum.surfaceY(),
                        datum.pos().getZ() - sz / 2);
            }
            lastSnapDistance = solid.distance();
            hoveredSnappedToDatum = false;
            int ox = solid.pos().getX() - sx / 2;
            int oz = solid.pos().getZ() - sz / 2;
            BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
            int fittedY = BlueprintTerrainFitter.fitY(ox, solid.surfaceY(), oz, sx, sy, sz,
                    (x, y, z) -> !client.level.getBlockState(probe.set(x, y, z)).isAir());
            return new BlockPos(ox, fittedY, oz);
        }

        hoveredSnappedToDatum = false;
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
            hoveredSnappedToDatum = true;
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
