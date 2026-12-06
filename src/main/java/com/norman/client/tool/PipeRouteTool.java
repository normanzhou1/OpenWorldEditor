package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.EditorClientNetwork;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import com.norman.openworldeditor.engine.core.placement.PipePathPlanner;
import com.norman.openworldeditor.engine.core.placement.PlacementStrokePlanner;
import com.norman.openworldeditor.engine.world.BlockStateCodecHelper;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pipe / cable routing tool (hotkey {@code 5}):
 * <ul>
 *   <li>Follows the cursor with a white block wireframe (6-neighbor / datum plane, or mid-air via
 *       {@code Ctrl+Scroll} and {@code X} to re-snap).</li>
 *   <li>Left-clicking sets nodes; moving the cursor renders white dots + orthogonal polyline
 *       preview from the last node to the cursor ({@code R} cycles bend order).</li>
 *   <li>Each placed node commits a single 2PC transaction (1 history entry), and {@code Ctrl+Z}
 *       steps the active anchor node back to the previous node seamlessly.</li>
 * </ul>
 */
public final class PipeRouteTool implements EditorTool {

    private static final double AIR_MIN_DISTANCE = 2.0;
    private static final double AIR_MAX_DISTANCE = ViewportPicking.REACH_BLOCKS;
    private static final double AIR_DEFAULT_DISTANCE = 12.0;

    private final Deque<BlockPos> nodeStack = new ArrayDeque<>();

    private BlockPos hoveredBlock;
    private boolean airTargetMode;
    private double airTargetDistance = AIR_DEFAULT_DISTANCE;
    private double lastSnapDistance = AIR_DEFAULT_DISTANCE;

    private PipePathPlanner.BendOrder bendOrder = PipePathPlanner.BendOrder.X_Z_Y;
    private boolean forcePlace;

    private PipePathPlanner.PipePlan previewPlan;
    private final List<BlockPos> previewConflicts = new ArrayList<>();
    private PipePathPlanner.HorizontalDir lastIncomingDir;
    private int uiVersion;

    @Override
    public String id() {
        return "pipe_route";
    }

    @Override
    public String titleKey() {
        return "tool.openworldeditor.pipe_route.name";
    }

    @Override
    public String statusHintKey() {
        return "status.openworldeditor.tool.pipe_route";
    }

    public int uiVersion() {
        return uiVersion;
    }

    public BlockPos hoveredBlock() {
        return hoveredBlock;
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

    public PipePathPlanner.BendOrder bendOrder() {
        return bendOrder;
    }

    public void cycleBendOrder() {
        bendOrder = bendOrder.next();
        rebuildPreview(Minecraft.getInstance());
        uiVersion++;
    }

    public void toggleHorizontalPriority() {
        swapFirstPriority();
    }

    /** Swaps the 1st and 2nd axis priority ({@code G}) and records an entry in history. */
    public void swapFirstPriority() {
        PipePathPlanner.BendOrder before = bendOrder;
        PipePathPlanner.BendOrder after = before.swapFirstPriority();
        applySwappedOrder(before, after, "铺线交换第一优先：" + after.displayName());
    }

    /** Swaps the 2nd and 3rd axis priority ({@code Ctrl+G}) and records an entry in history. */
    public void swapSecondPriority() {
        PipePathPlanner.BendOrder before = bendOrder;
        PipePathPlanner.BendOrder after = before.swapSecondPriority();
        applySwappedOrder(before, after, "铺线交换第二优先：" + after.displayName());
    }

    /** Applies a bend order during history undo/redo replay without recording a new history entry. */
    public void applyBendOrderForReplay(PipePathPlanner.BendOrder order) {
        if (order == null || order == bendOrder) {
            return;
        }
        bendOrder = order;
        rebuildPreview(Minecraft.getInstance());
        uiVersion++;
    }

    private void applySwappedOrder(
            PipePathPlanner.BendOrder before,
            PipePathPlanner.BendOrder after,
            String message) {
        bendOrder = after;
        ClientHistoryManager.recordPipeOrderChange(before, after, message);
        rebuildPreview(Minecraft.getInstance());
        uiVersion++;
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.player != null) {
            client.player.sendOverlayMessage(Component.literal(message));
        }
    }

    public boolean isForcePlace() {
        return forcePlace;
    }

    public void toggleForcePlace() {
        forcePlace = !forcePlace;
        rebuildPreview(Minecraft.getInstance());
        uiVersion++;
    }

    public boolean hasActiveChain() {
        return !nodeStack.isEmpty();
    }

    public int nodeCount() {
        return nodeStack.size();
    }

    public BlockPos lastNode() {
        return nodeStack.peekFirst();
    }

    public List<BlockPos> nodesNewestFirst() {
        return Collections.unmodifiableList(new ArrayList<>(nodeStack));
    }

    public PipePathPlanner.PipePlan previewPlan() {
        return previewPlan;
    }

    public List<BlockPos> previewConflicts() {
        return previewConflicts;
    }

    public void endChain() {
        if (nodeStack.isEmpty() && previewPlan == null) {
            return;
        }
        nodeStack.clear();
        previewPlan = null;
        previewConflicts.clear();
        lastIncomingDir = null;
        uiVersion++;
    }

    /** Called by {@link ClientHistoryManager} when undoing a pipe-route transaction. */
    public void onSegmentUndone(BlockPos revertToNode) {
        if (revertToNode == null) {
            nodeStack.clear();
        } else {
            while (!nodeStack.isEmpty() && !nodeStack.peekFirst().equals(revertToNode)) {
                nodeStack.removeFirst();
            }
            if (nodeStack.isEmpty()) {
                nodeStack.addFirst(revertToNode);
            }
        }
        lastIncomingDir = null;
        rebuildPreview(Minecraft.getInstance());
        uiVersion++;
    }

    public void resetSessionState() {
        onDeactivate();
        endChain();
        bendOrder = PipePathPlanner.BendOrder.X_Z_Y;
        forcePlace = false;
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
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            }
            return true;
        }
        BlockPos target = resolveTargetPos(client, mouseX, mouseY);
        if (target == null) {
            return true;
        }
        hoveredBlock = target;

        BlockState state = ClientBlockPalette.selected();
        if (state.isAir()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请先在右侧「选择的方块」中选择非空气管道/方块"));
            }
            return true;
        }
        boolean directional = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING);
        byte[] compatBytes = ClientBlockPalette.selectedCompatBytes();
        String label = ModCompatRegistry.formatPaletteLabel(
                state, ClientBlockPalette.selectedEntry().compatTag()).getString();

        if (nodeStack.isEmpty()) {
            BlockState initialState = directional
                    ? state.setValue(BlockStateProperties.HORIZONTAL_FACING, cameraHorizontalDirection())
                    : state;
            BlockStateId stateId = BlockStateCodecHelper.toBlockStateId(initialState);
            long[] packed = {target.asLong()};
            ClientHistoryManager.markNextBlockEditPipeNode(null);
            ClientHistoryManager.markServerRequestStarted();
            EditorClientNetwork.sendPlaceBlocks(
                    stateId, compatBytes, packed, forcePlace, "铺线起点 " + label);
            lastIncomingDir = null;
            nodeStack.addFirst(target);
        } else {
            BlockPos prev = nodeStack.peekFirst();
            if (target.equals(prev)) {
                return true;
            }
            PipePathPlanner.PipePlan plan = PipePathPlanner.plan(
                    prev.getX(), prev.getY(), prev.getZ(),
                    target.getX(), target.getY(), target.getZ(),
                    bendOrder);
            List<PlacementStrokePlanner.GridPoint> cells = plan.cells();
            if (directional) {
                PipePathPlanner.HorizontalDir fallbackDir = toHorizontalDir(cameraHorizontalDirection());
                List<PipePathPlanner.OrientedCell> oriented =
                        PipePathPlanner.orientPath(cells, lastIncomingDir, fallbackDir);
                boolean includeStartWaypoint = client.level.getBlockState(prev).is(state.getBlock());
                int startIdx = includeStartWaypoint ? 0 : 1;
                if (startIdx >= oriented.size()) {
                    return true;
                }
                int count = oriented.size() - startIdx;
                long[] packed = new long[count];
                int[] stateIndices = new int[count];
                Map<BlockStateId, Integer> paletteMap = new LinkedHashMap<>();
                List<BlockStateId> palette = new ArrayList<>();
                for (int i = startIdx; i < oriented.size(); i++) {
                    var oc = oriented.get(i);
                    BlockState cellState = applyOrientation(state, oc);
                    BlockStateId id = BlockStateCodecHelper.toBlockStateId(cellState);
                    int palIdx = paletteMap.computeIfAbsent(id, k -> {
                        int nextIdx = palette.size();
                        palette.add(k);
                        return nextIdx;
                    });
                    int outIdx = i - startIdx;
                    packed[outIdx] = BlockPos.asLong(oc.x(), oc.y(), oc.z());
                    stateIndices[outIdx] = palIdx;
                }
                PipePathPlanner.HorizontalDir trailingHoriz = trailingHorizontalDir(cells);
                if (trailingHoriz != null) {
                    lastIncomingDir = trailingHoriz;
                }
                ClientHistoryManager.markNextBlockEditPipeNode(prev);
                ClientHistoryManager.markServerRequestStarted();
                EditorClientNetwork.sendPlaceRoute(
                        palette, stateIndices, compatBytes, packed, forcePlace,
                        "铺线 " + packed.length + " 格 " + label);
                nodeStack.addFirst(target);
            } else {
                BlockStateId stateId = BlockStateCodecHelper.toBlockStateId(state);
                List<Long> toPlace = new ArrayList<>(cells.size());
                for (var c : cells) {
                    if (c.x() == prev.getX() && c.y() == prev.getY() && c.z() == prev.getZ()) {
                        continue;
                    }
                    toPlace.add(BlockPos.asLong(c.x(), c.y(), c.z()));
                }
                if (toPlace.isEmpty()) {
                    return true;
                }
                long[] packed = new long[toPlace.size()];
                for (int i = 0; i < toPlace.size(); i++) {
                    packed[i] = toPlace.get(i);
                }
                ClientHistoryManager.markNextBlockEditPipeNode(prev);
                ClientHistoryManager.markServerRequestStarted();
                EditorClientNetwork.sendPlaceBlocks(
                        stateId, compatBytes, packed, forcePlace, "铺线 " + packed.length + " 格 " + label);
                nodeStack.addFirst(target);
            }
        }
        rebuildPreview(client);
        uiVersion++;
        return true;
    }

    @Override
    public boolean onMouseMove(Minecraft client, double mouseX, double mouseY) {
        if (!EditorCameraController.isLooking()
                && !EditorCameraController.isOrbiting()
                && !EditorCameraController.isPanning()) {
            updateTargetFromCursor(client, mouseX, mouseY);
        }
        return false;
    }

    @Override
    public void onFrameUpdate(Minecraft client, double mouseX, double mouseY, boolean leftButtonDown) {
        if (!EditorCameraController.isLooking()
                && !EditorCameraController.isOrbiting()
                && !EditorCameraController.isPanning()) {
            updateTargetFromCursor(client, mouseX, mouseY);
        }
    }

    @Override
    public void onDeactivate() {
        hoveredBlock = null;
        previewPlan = null;
        previewConflicts.clear();
        airTargetMode = false;
    }

    private void updateTargetFromCursor(Minecraft client, double mouseX, double mouseY) {
        BlockPos target = resolveTargetPos(client, mouseX, mouseY);
        if ((target == null && hoveredBlock == null) || (target != null && target.equals(hoveredBlock))) {
            return;
        }
        hoveredBlock = target;
        rebuildPreview(client);
    }

    private void rebuildPreview(Minecraft client) {
        previewPlan = null;
        previewConflicts.clear();
        if (client == null || client.level == null || hoveredBlock == null) {
            return;
        }
        if (nodeStack.isEmpty()) {
            if (!client.level.getBlockState(hoveredBlock).isAir()) {
                previewConflicts.add(hoveredBlock);
            }
            return;
        }
        BlockPos prev = nodeStack.peekFirst();
        if (hoveredBlock.equals(prev)) {
            return;
        }
        previewPlan = PipePathPlanner.plan(
                prev.getX(), prev.getY(), prev.getZ(),
                hoveredBlock.getX(), hoveredBlock.getY(), hoveredBlock.getZ(),
                bendOrder);
        for (var c : previewPlan.cells()) {
            if (c.x() == prev.getX() && c.y() == prev.getY() && c.z() == prev.getZ()) {
                continue;
            }
            BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
            if (!client.level.getBlockState(pos).isAir()) {
                previewConflicts.add(pos);
            }
        }
    }

    private BlockPos resolveTargetPos(Minecraft client, double mouseX, double mouseY) {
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

    private static Direction cameraHorizontalDirection() {
        Direction dir = Direction.fromYRot(EditorViewport.camera().yaw());
        return dir.getAxis().isHorizontal() ? dir : Direction.NORTH;
    }

    private static PipePathPlanner.HorizontalDir toHorizontalDir(Direction dir) {
        return switch (dir) {
            case EAST -> PipePathPlanner.HorizontalDir.EAST;
            case SOUTH -> PipePathPlanner.HorizontalDir.SOUTH;
            case WEST -> PipePathPlanner.HorizontalDir.WEST;
            default -> PipePathPlanner.HorizontalDir.NORTH;
        };
    }

    private static Direction toMcDirection(PipePathPlanner.HorizontalDir dir) {
        return switch (dir) {
            case EAST -> Direction.EAST;
            case SOUTH -> Direction.SOUTH;
            case WEST -> Direction.WEST;
            case NORTH -> Direction.NORTH;
        };
    }

    private static PipePathPlanner.HorizontalDir trailingHorizontalDir(List<PlacementStrokePlanner.GridPoint> cells) {
        for (int i = cells.size() - 1; i >= 1; i--) {
            var a = cells.get(i - 1);
            var b = cells.get(i);
            PipePathPlanner.HorizontalDir dir = PipePathPlanner.HorizontalDir.fromDelta(b.x() - a.x(), b.z() - a.z());
            if (dir != null) {
                return dir;
            }
        }
        return null;
    }

    private static BlockState applyOrientation(BlockState base, PipePathPlanner.OrientedCell oriented) {
        BlockState out = base;
        if (out.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            out = out.setValue(BlockStateProperties.HORIZONTAL_FACING, toMcDirection(oriented.facing()));
        }
        Property<?> bendProp = out.getBlock().getStateDefinition().getProperty("bend");
        if (bendProp instanceof EnumProperty<?> enumProp) {
            out = applyEnumByName(out, enumProp, oriented.bend().serializedName());
        }
        return out;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState applyEnumByName(BlockState state, EnumProperty prop, String name) {
        Optional value = prop.getValue(name);
        if (value.isPresent()) {
            return state.setValue(prop, (Comparable) value.get());
        }
        return state;
    }
}
