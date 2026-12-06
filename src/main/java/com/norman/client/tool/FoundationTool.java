package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.EditorClientNetwork;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionLimits;
import com.norman.openworldeditor.engine.core.world.FoundationFillMode;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.DatumStatePayload;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;

/**
 * Datum-plane foundation planarizer tool (Dyson Sphere Program-style green grid):
 * <ul>
 *   <li>Renders a live horizontal green alignment grid at {@code datumY + 1}.</li>
 *   <li>Left-click picks selection corners directly on the datum grid (or samples {@code datumY}
 *       from any solid world block when datum-pick mode is armed).</li>
 *   <li>{@code Shift+Scroll} (or panel buttons / {@code PageUp}/{@code PageDown}) adjusts {@code datumY}.</li>
 *   <li>Executes server-side 2PC terrain planarizing + foundation infill inside the horizontal selection.</li>
 * </ul>
 */
public final class FoundationTool implements EditorTool {

    private static final int[] CLEAR_HEIGHT_PRESETS = {16, 32, 64, 128};
    private static final int[] FILL_DEPTH_PRESETS = {8, 16, 32, 64};
    private static final int[] PILLAR_SPACING_PRESETS = {4, 8, 16};

    private int datumY = 63;
    private boolean datumInitialized;
    private boolean gridVisible;
    private FoundationFillMode fillMode = FoundationFillMode.SOLID;
    private int pillarSpacing = 8;
    private boolean clearAbove = true;
    private boolean fillBelow = true;
    private boolean protectStructures = true;
    private int clearAboveHeight = 32;
    private int fillBelowDepth = 16;

    private boolean pickingDatumY;
    private BlockPos hoveredGridCell;
    private BlockPos hoveredPickBlock;

    @Override
    public String id() {
        return "foundation";
    }

    @Override
    public String titleKey() {
        return "tool.openworldeditor.foundation.name";
    }

    @Override
    public String statusHintKey() {
        return "status.openworldeditor.tool.foundation";
    }

    public int datumY() {
        return datumY;
    }

    public boolean isDatumInitialized() {
        return datumInitialized;
    }

    public boolean isGridVisible() {
        return gridVisible;
    }

    public void setGridVisible(Minecraft client, boolean visible) {
        if (visible) {
            ensureDatumInitialized(client);
        }
        if (gridVisible != visible) {
            gridVisible = visible;
            if (datumInitialized) {
                EditorClientNetwork.sendUpdateDatum(datumY, gridVisible);
            }
        }
    }

    public void toggleGridVisible(Minecraft client) {
        setGridVisible(client, !gridVisible);
    }

    public FoundationFillMode fillMode() {
        return fillMode;
    }

    public void toggleFillMode() {
        fillMode = fillMode == FoundationFillMode.SOLID
                ? FoundationFillMode.DECK_AND_PILLARS
                : FoundationFillMode.SOLID;
    }

    public int pillarSpacing() {
        return pillarSpacing;
    }

    public void cyclePillarSpacing() {
        pillarSpacing = nextPreset(PILLAR_SPACING_PRESETS, pillarSpacing);
    }

    public boolean isClearAbove() {
        return clearAbove;
    }

    public void toggleClearAbove() {
        clearAbove = !clearAbove;
    }

    public boolean isFillBelow() {
        return fillBelow;
    }

    public void toggleFillBelow() {
        fillBelow = !fillBelow;
    }

    public boolean isProtectStructures() {
        return protectStructures;
    }

    public void toggleProtectStructures() {
        protectStructures = !protectStructures;
    }

    public int clearAboveHeight() {
        return clearAboveHeight;
    }

    public void cycleClearAboveHeight() {
        clearAboveHeight = nextPreset(CLEAR_HEIGHT_PRESETS, clearAboveHeight);
    }

    public int fillBelowDepth() {
        return fillBelowDepth;
    }

    public void cycleFillBelowDepth() {
        fillBelowDepth = nextPreset(FILL_DEPTH_PRESETS, fillBelowDepth);
    }

    public boolean isPickingDatumY() {
        return pickingDatumY;
    }

    public void togglePickingDatumY() {
        pickingDatumY = !pickingDatumY;
        hoveredGridCell = null;
        hoveredPickBlock = null;
    }

    public BlockPos hoveredGridCell() {
        return hoveredGridCell;
    }

    public BlockPos hoveredPickBlock() {
        return hoveredPickBlock;
    }

    /** Applies the authoritative save-global datum plane state received from the server. */
    public void applyServerDatumState(Minecraft client, DatumStatePayload payload) {
        if (payload == null) {
            return;
        }
        if (payload.initialized()) {
            datumY = clampY(client, payload.datumY());
            gridVisible = payload.gridVisible();
            datumInitialized = true;
        } else {
            datumInitialized = false;
            gridVisible = false;
        }
    }

    /** Lazily seeds {@code datumY} from the active selection floor or below the viewport camera. */
    public void ensureDatumInitialized(Minecraft client) {
        if (datumInitialized || client == null || client.level == null) {
            return;
        }
        SelectionStatePayload sel = ClientSelectionState.current();
        if (sel.present()) {
            datumY = clampY(client, sel.minY());
        } else {
            datumY = clampY(client, (int) Math.floor(EditorViewport.camera().y()) - 4);
        }
        datumInitialized = true;
        gridVisible = true;
        EditorClientNetwork.sendUpdateDatum(datumY, gridVisible);
    }

    public void setDatumY(Minecraft client, int y) {
        int clamped = clampY(client, y);
        boolean changed = !datumInitialized || datumY != clamped;
        datumY = clamped;
        datumInitialized = true;
        if (changed) {
            EditorClientNetwork.sendUpdateDatum(datumY, gridVisible);
        }
    }

    public void nudgeDatumY(Minecraft client, int delta) {
        ensureDatumInitialized(client);
        setDatumY(client, datumY + delta);
    }

    @Override
    public void onFrameUpdate(Minecraft client, double mouseX, double mouseY, boolean leftButtonDown) {
        ensureDatumInitialized(client);
        if (pickingDatumY) {
            hoveredPickBlock = ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
            hoveredGridCell = null;
        } else {
            hoveredGridCell = ViewportPicking.pickHorizontalPlane(
                    client, mouseX, mouseY, datumY + 1.0, ViewportPicking.REACH_BLOCKS);
            hoveredPickBlock = null;
        }
    }

    @Override
    public boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        ensureDatumInitialized(client);
        if (pickingDatumY) {
            BlockPos hit = ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
            if (hit != null) {
                setDatumY(client, hit.getY());
                pickingDatumY = false;
                if (client.player != null) {
                    client.player.sendOverlayMessage(Component.literal("基准平面高度已设为 Y = " + datumY));
                }
            }
            return true;
        }
        if (EditorTools.BOX_SELECT.isSelectionLocked()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("选区已锁定（按 Enter 解锁后再重新框选）"));
            }
            return true;
        }
        BlockPos cell = ViewportPicking.pickHorizontalPlane(
                client, mouseX, mouseY, datumY + 1.0, ViewportPicking.REACH_BLOCKS);
        if (cell != null) {
            EditorClientNetwork.sendSelectionCorner(cell);
            EditorTools.BOX_SELECT.noteExternalCornerClick();
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseWheel(Minecraft client, double mouseX, double mouseY, double deltaY) {
        if (client == null || deltaY == 0.0) {
            return false;
        }
        var window = client.getWindow();
        boolean ctrl = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
        boolean alt = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
        if (!ctrl && !alt) {
            return false;
        }
        int step = (deltaY > 0 ? 1 : -1) * (ctrl && alt ? 4 : 1);
        nudgeDatumY(client, step);
        return true;
    }

    @Override
    public void onDeactivate() {
        pickingDatumY = false;
        hoveredGridCell = null;
        hoveredPickBlock = null;
    }

    public void resetSessionState() {
        onDeactivate();
    }

    /** Clears save-scoped datum state when disconnecting or switching worlds/dimensions. */
    public void resetWorldState() {
        onDeactivate();
        datumInitialized = false;
        gridVisible = false;
    }

    /** Computes the horizontal chunk-aligned grid footprint covering the current viewport view. */
    public BlockBox computeVisibleGridBox(Minecraft client) {
        EditorCamera camera = EditorViewport.camera();
        double planeY = datumY + 1.0;
        double heightDiff = Math.abs(camera.y() - planeY);

        int renderDistBlocks = client != null
                ? Math.max(64, client.options.getEffectiveRenderDistance() * 16)
                : 128;
        int maxRadius = Math.min(192, renderDistBlocks);

        double yawRad = Math.toRadians(camera.yaw());
        double pitchRad = Math.toRadians(camera.pitch());
        double cosPitch = Math.cos(pitchRad);
        double vx = -Math.sin(yawRad) * cosPitch;
        double vy = -Math.sin(pitchRad);
        double vz = Math.cos(yawRad) * cosPitch;

        int centerX;
        int centerZ;
        if (Math.abs(vy) > 0.08 && (planeY - camera.y()) / vy > 0) {
            double lookT = Math.min(maxRadius * 0.65, (planeY - camera.y()) / vy);
            centerX = (int) Math.floor(camera.x() + vx * lookT);
            centerZ = (int) Math.floor(camera.z() + vz * lookT);
        } else {
            double horizOffset = Math.min(maxRadius * 0.45, Math.max(24.0, heightDiff * 1.2));
            centerX = (int) Math.floor(camera.x() - Math.sin(yawRad) * horizOffset);
            centerZ = (int) Math.floor(camera.z() + Math.cos(yawRad) * horizOffset);
        }

        double desiredRadius = Math.max(48.0, heightDiff * 3.0 + 32.0);
        if (Math.abs(camera.pitch()) < 65.0) {
            desiredRadius = Math.max(desiredRadius, heightDiff * 4.5 + 48.0);
        }
        int radius = Math.min(maxRadius, Math.max(48, ((int) Math.ceil(desiredRadius / 16.0)) * 16));

        int snappedX = Math.floorDiv(centerX, 16) * 16;
        int snappedZ = Math.floorDiv(centerZ, 16) * 16;
        return new BlockBox(
                snappedX - radius, datumY, snappedZ - radius,
                snappedX + radius - 1, datumY, snappedZ + radius - 1);
    }

    /** Validates options and dispatches a 2PC {@code PlanarizePayload} over the entire visible green grid. */
    public void executePlanarizeVisibleGrid(Minecraft client) {
        if (client == null || client.level == null) {
            return;
        }
        ensureDatumInitialized(client);
        if (ClientHistoryManager.isServerBusy()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            }
            return;
        }
        if (!clearAbove && !fillBelow) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请至少开启「清上方」或「填下方」之一"));
            }
            return;
        }
        BlockState foundationState = ClientBlockPalette.selected();
        if (fillBelow && foundationState.isAir()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("填下方地基时请在右侧栏选择非空气方块"));
            }
            return;
        }

        BlockBox gridBox = computeVisibleGridBox(client);
        int worldMinY = client.level.getMinY();
        int worldMaxY = client.level.getMaxY();
        int rawMinY = fillBelow ? datumY - fillBelowDepth : datumY;
        int rawMaxY = clearAbove ? datumY + clearAboveHeight : datumY;
        int minY = Math.max(worldMinY, Math.min(rawMinY, worldMaxY));
        int maxY = Math.max(minY, Math.min(rawMaxY, worldMaxY));

        int sizeY = maxY - minY + 1;
        long maxCellsPerLayer = SelectionLimits.DEFAULT.maxBlocks() / Math.max(1L, sizeY);
        int maxSide = Math.max(16, Math.min(
                SelectionLimits.DEFAULT.maxAxisLength(),
                (int) Math.floor(Math.sqrt(maxCellsPerLayer))));

        int regionMinX = gridBox.minX();
        int regionMaxX = gridBox.maxX();
        int regionMinZ = gridBox.minZ();
        int regionMaxZ = gridBox.maxZ();
        boolean clamped = false;
        if (gridBox.sizeX() > maxSide || gridBox.sizeZ() > maxSide) {
            int centerX = (regionMinX + regionMaxX + 1) / 2;
            int centerZ = (regionMinZ + regionMaxZ + 1) / 2;
            int half = maxSide / 2;
            regionMinX = centerX - half;
            regionMaxX = regionMinX + maxSide - 1;
            regionMinZ = centerZ - half;
            regionMaxZ = regionMinZ + maxSide - 1;
            clamped = true;
        }

        BlockBox region = new BlockBox(regionMinX, minY, regionMinZ, regionMaxX, maxY, regionMaxZ);
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(region);
        if (refusal.isPresent()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("选区超限：" + refusal.get()));
            }
            return;
        }

        final boolean wasClamped = clamped;
        Runnable dispatch = () -> {
            if (ClientHistoryManager.isServerBusy()) {
                return;
            }
            if (client.player != null) {
                String msg = wasClamped
                        ? "视野绿网体积较大，已自动钳位至 " + region.sizeX() + "×" + region.sizeZ() + " 执行平整 (Y=" + datumY + ")"
                        : "正在平整视野绿网 " + region.sizeX() + "×" + region.sizeZ() + " (Y=" + datumY + ")";
                client.player.sendOverlayMessage(Component.literal(msg));
            }
            PlanarizeOptions options = new PlanarizeOptions(
                    datumY,
                    fillMode,
                    pillarSpacing,
                    clearAbove,
                    fillBelow,
                    protectStructures,
                    true);
            ClientHistoryManager.markServerRequestStarted();
            EditorClientNetwork.sendPlanarize(region, ClientBlockPalette.selectedId(), options);
        };
        if (fillBelow) {
            ClientBlockPalette.confirmIfHighRisk("一键平整视野绿网", foundationState, dispatch);
        } else {
            dispatch.run();
        }
    }

    /** Validates options and dispatches a 2PC {@code PlanarizePayload} to the server. */
    public void executePlanarize(Minecraft client) {
        if (client == null || client.level == null) {
            return;
        }
        ensureDatumInitialized(client);
        BlockBox sel = activeBox();
        if (sel == null) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请先在绿网或世界中两点框定需要平整的区域"));
            }
            return;
        }
        if (ClientHistoryManager.isServerBusy()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            }
            return;
        }
        if (!clearAbove && !fillBelow) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请至少开启「清上方」或「填下方」之一"));
            }
            return;
        }
        BlockState foundationState = ClientBlockPalette.selected();
        if (fillBelow && foundationState.isAir()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("填下方地基时请在右侧栏选择非空气方块"));
            }
            return;
        }

        int worldMinY = client.level.getMinY();
        int worldMaxY = client.level.getMaxY();
        int rawMinY = fillBelow ? Math.min(sel.minY(), datumY - fillBelowDepth) : Math.min(sel.minY(), datumY);
        int rawMaxY = clearAbove ? Math.max(sel.maxY(), datumY + clearAboveHeight) : Math.max(sel.maxY(), datumY);
        int minY = Math.max(worldMinY, Math.min(rawMinY, worldMaxY));
        int maxY = Math.max(minY, Math.min(rawMaxY, worldMaxY));
        BlockBox region = new BlockBox(sel.minX(), minY, sel.minZ(), sel.maxX(), maxY, sel.maxZ());

        Optional<String> refusal = SelectionLimits.DEFAULT.validate(region);
        if (refusal.isPresent()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("选区超限：" + refusal.get()));
            }
            return;
        }

        Runnable dispatch = () -> {
            if (ClientHistoryManager.isServerBusy()) {
                return;
            }
            PlanarizeOptions options = new PlanarizeOptions(
                    datumY,
                    fillMode,
                    pillarSpacing,
                    clearAbove,
                    fillBelow,
                    protectStructures,
                    true);
            ClientHistoryManager.markServerRequestStarted();
            EditorClientNetwork.sendPlanarize(region, ClientBlockPalette.selectedId(), options);
        };
        if (fillBelow) {
            ClientBlockPalette.confirmIfHighRisk("平整当前选区", foundationState, dispatch);
        } else {
            dispatch.run();
        }
    }

    private static BlockBox activeBox() {
        BlockBox live = EditorTools.BOX_SELECT.liveDisplayBox();
        if (live != null) {
            return live;
        }
        SelectionStatePayload sel = ClientSelectionState.current();
        if (!sel.present()) {
            return null;
        }
        return new BlockBox(sel.minX(), sel.minY(), sel.minZ(), sel.maxX(), sel.maxY(), sel.maxZ());
    }

    private static int clampY(Minecraft client, int y) {
        if (client != null && client.level != null) {
            return Math.max(client.level.getMinY(), Math.min(client.level.getMaxY(), y));
        }
        return y;
    }

    private static int nextPreset(int[] presets, int current) {
        for (int i = 0; i < presets.length; i++) {
            if (presets[i] == current) {
                return presets[(i + 1) % presets.length];
            }
        }
        return presets[0];
    }
}
