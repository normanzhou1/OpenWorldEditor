package com.norman.client.viewport;

import com.norman.client.tool.BoxSelectTool;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientIrregularSelection;
import com.norman.client.tool.EditorTools;
import com.norman.client.tool.FoundationTool;
import com.norman.client.tool.InspectSelectTool;
import com.norman.client.tool.PipeRouteTool;
import com.norman.client.tool.PlacementTool;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionGizmoMath;
import com.norman.openworldeditor.engine.core.selection.TransformGizmoMath;
import com.norman.openworldeditor.engine.core.world.FoundationFillMode;
import com.norman.openworldeditor.network.protocol.ClientEditorState;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoPrimitives;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Util;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Emits Axiom-style shimmering sky-blue selection boxes, corner handle cubes, 3-axis fine-tune
 * arrows, and hovered/floating-air target block wireframes into Minecraft 26.2's {@link Gizmos}
 * collector during the off-screen viewport extract pass.
 */
public final class EditorSelectionRenderer {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");

    private static final long PULSE_PERIOD_MS = 1800L;
    private static final int BOX_RGB = 0x7CC8FF;
    private static final int STROKE_RGB = 0xA8E4FF;
    private static final int LOCKED_FILL_COLOR = 0x387CC8FF;
    private static final int LOCKED_STROKE_COLOR = 0xFFFFD54F;
    private static final float STROKE_WIDTH = 2.5f;

    private static final int AXIS_X_COLOR = 0xFFFF3B3B;
    private static final int AXIS_X_ACTIVE_COLOR = 0xFFFF9696;
    private static final int AXIS_Y_COLOR = 0xFF39D353;
    private static final int AXIS_Y_ACTIVE_COLOR = 0xFF98FFA6;
    private static final int AXIS_Z_COLOR = 0xFF3B82F6;
    private static final int AXIS_Z_ACTIVE_COLOR = 0xFF96C4FF;

    private static final int HOVER_SOLID_COLOR = 0xEEFFFFFF;
    private static final int HOVER_AIR_STROKE = 0xFFFFFFFF;
    private static final int HOVER_AIR_FILL = 0x2AFFFFFF;

    // Dyson Sphere Program build-mode inspired green datum grid colors.
    private static final int DSP_GRID_UNIT_COLOR = 0x5522E588;
    private static final int DSP_GRID_SUB_COLOR = 0x9934F59C;
    private static final int DSP_GRID_MAJOR_COLOR = 0xEE5CFFAE;
    private static final int DSP_GRID_BORDER_COLOR = 0x8838F59A;
    private static final int DSP_FOOTPRINT_STROKE = 0xFF4DFF9B;
    private static final int DSP_FOOTPRINT_FILL = 0x3822E588;
    private static final int DSP_HOVER_STROKE = 0xFF7CFFB2;
    private static final int DSP_HOVER_FILL = 0x5534F59C;
    private static final int DSP_PILLAR_COLOR = 0xCC2EE8B5;
    private static final int MAX_PILLAR_PREVIEWS = 128;

    private static boolean collectorMissingLogged;

    private EditorSelectionRenderer() {
    }

    /** Event listener registered on {@code NeoForge.EVENT_BUS}. */
    public static void onExtractLevelRenderState(ExtractLevelRenderStateEvent event) {
        if (!ViewportRenderer.isRendering()
                || !EditorViewport.isActive()
                || !ClientEditorState.isActive()) {
            return;
        }
        try {
            boolean previewActive = ClientBlueprintPreview.isPreviewActive();
            if (previewActive) {
                emitBlueprintPreviewGizmo();
            }
            boolean locked = EditorTools.BOX_SELECT.isSelectionLocked();
            BoxSelectTool boxTool = EditorTools.active() instanceof BoxSelectTool tool ? tool : null;
            FoundationTool foundationTool = EditorTools.FOUNDATION;
            BlockBox box = resolveDisplayBox(EditorTools.BOX_SELECT);
            if (foundationTool.isDatumInitialized() && foundationTool.isGridVisible()) {
                emitDatumPlaneGrid(previewActive ? null : box, foundationTool,
                        !previewActive && EditorTools.active() == foundationTool);
            }
            if (!previewActive && box != null) {
                emitSelectionBox(box, locked);
                if (boxTool != null && !locked && boxTool.hasCompletedSelection()) {
                    emitSelectionGizmos(box, boxTool);
                }
            } else if (!previewActive && ClientIrregularSelection.isPresent()) {
                emitIrregularSelection();
            }
            if (!previewActive && boxTool != null && !locked
                    && !boxTool.isDraggingGizmo() && !boxTool.hasCompletedSelection()) {
                BlockPos hovered = boxTool.hoveredBlock();
                if (hovered != null) {
                    emitHoverTarget(hovered, boxTool.isAirTargetMode());
                }
            }
            if (!previewActive && EditorTools.active() == EditorTools.PLACEMENT) {
                emitPlacementToolOverlay(EditorTools.PLACEMENT);
            } else if (!previewActive && EditorTools.active() == EditorTools.PIPE_ROUTE) {
                emitPipeRouteOverlay(EditorTools.PIPE_ROUTE);
            } else if (!previewActive && EditorTools.active() == EditorTools.INSPECT_SELECT) {
                emitInspectSelectOverlay(EditorTools.INSPECT_SELECT);
            }
        } catch (IllegalStateException noCollector) {
            if (!collectorMissingLogged) {
                collectorMissingLogged = true;
                LOGGER.warn("No gizmo collector active during off-screen viewport extract; selection overlay disabled",
                        noCollector);
            }
        }
    }

    private static BlockBox resolveDisplayBox(BoxSelectTool boxTool) {
        if (boxTool != null && boxTool.hasPendingLocalBox() && boxTool.liveDisplayBox() != null) {
            return boxTool.liveDisplayBox();
        }
        SelectionStatePayload sel = ClientSelectionState.current();
        if (!sel.present()) {
            return null;
        }
        return new BlockBox(sel.minX(), sel.minY(), sel.minZ(), sel.maxX(), sel.maxY(), sel.maxZ());
    }

    private static void emitIrregularSelection() {
        BlockBox bounds = ClientIrregularSelection.bounds();
        if (bounds != null) {
            AABB boundsAabb = new AABB(
                    bounds.minX(), bounds.minY(), bounds.minZ(),
                    bounds.maxX() + 1.0, bounds.maxY() + 1.0, bounds.maxZ() + 1.0)
                    .inflate(0.006);
            Gizmos.cuboid(boundsAabb, GizmoStyle.stroke(0x667CC8FF, 1.5f));
        }
        var exposed = ClientIrregularSelection.exposedBlocks();
        int maxRender = 1024;
        int step = exposed.size() > maxRender ? Math.max(1, exposed.size() / maxRender) : 1;
        for (int i = 0; i < exposed.size(); i += step) {
            BlockPos p = exposed.get(i);
            AABB cell = new AABB(p.getX(), p.getY(), p.getZ(), p.getX() + 1.0, p.getY() + 1.0, p.getZ() + 1.0)
                    .inflate(0.003);
            Gizmos.cuboid(cell, GizmoStyle.strokeAndFill(0xDD6CE5FF, 1.8f, 0x2E5BC8FF));
        }
    }

    private static void emitSelectionBox(BlockBox box, boolean locked) {
        int fillColor;
        int strokeColor;
        if (locked) {
            fillColor = LOCKED_FILL_COLOR;
            strokeColor = LOCKED_STROKE_COLOR;
        } else {
            double phase = (Util.getMillis() % PULSE_PERIOD_MS) / (double) PULSE_PERIOD_MS * (Math.PI * 2.0);
            float pulse = 0.5f + 0.5f * (float) Math.sin(phase);

            int fillAlpha = Math.round(0x30 + pulse * (0x54 - 0x30));
            int strokeAlpha = Math.round(0xC8 + pulse * (0xFF - 0xC8));
            fillColor = (fillAlpha << 24) | BOX_RGB;
            strokeColor = (strokeAlpha << 24) | STROKE_RGB;
        }

        AABB aabb = new AABB(
                box.minX(), box.minY(), box.minZ(),
                box.maxX() + 1.0, box.maxY() + 1.0, box.maxZ() + 1.0)
                .inflate(0.004);
        Gizmos.cuboid(aabb, GizmoStyle.strokeAndFill(strokeColor, STROKE_WIDTH, fillColor));
    }

    private static void emitSelectionGizmos(BlockBox box, BoxSelectTool boxTool) {
        EditorCamera camera = EditorViewport.camera();
        boolean centerMode = boxTool.activeHandle() == BoxSelectTool.ActiveHandle.CENTER;
        SelectionGizmoMath.Axis highlighted = boxTool.isDraggingGizmo()
                ? boxTool.dragAxis()
                : boxTool.hoveredAxis();

        // Draw all 8 corner cubes; active corner carries 3 outward RGB arrows when in CORNER mode.
        for (SelectionGizmoMath.Corner corner : SelectionGizmoMath.Corner.values()) {
            double[] p = SelectionGizmoMath.cornerWorldPos(box, corner);
            double camDist = distance(camera, p);
            double arrowLen = SelectionGizmoMath.arrowLength(camDist);
            boolean isActiveCorner = !centerMode && corner == boxTool.activeCorner();
            if (isActiveCorner) {
                double cubeHalf = Math.max(0.12, Math.min(0.45, arrowLen * 0.07));
                boolean activeCornerHot = (boxTool.isDraggingCorner() && boxTool.dragCorner() == corner)
                        || boxTool.hoveredHandleCorner() == corner;
                int activeFill = activeCornerHot ? 0xEEFFE066 : 0xEEFFFFFF;
                int activeStroke = activeCornerHot ? 0xFFFFE066 : 0xFFFFFFFF;
                AABB activeCube = new AABB(
                        p[0] - cubeHalf, p[1] - cubeHalf, p[2] - cubeHalf,
                        p[0] + cubeHalf, p[1] + cubeHalf, p[2] + cubeHalf);
                Gizmos.cuboid(activeCube, GizmoStyle.strokeAndFill(activeStroke, 1.5f, activeFill)).setAlwaysOnTop();

                Vec3 start = new Vec3(p[0], p[1], p[2]);
                for (SelectionGizmoMath.Axis axis : SelectionGizmoMath.Axis.values()) {
                    double[] dir = SelectionGizmoMath.axisDirection(corner, axis);
                    boolean hot = axis == highlighted;
                    int color = axisColor(axis, hot);
                    emitThickArrow(start, dir[0], dir[1], dir[2], arrowLen, color, hot);
                }
            } else {
                double half = Math.max(0.10, Math.min(0.38, arrowLen * 0.06));
                boolean hot = boxTool.hoveredHandleCorner() == corner;
                AABB cube = new AABB(
                        p[0] - half, p[1] - half, p[2] - half,
                        p[0] + half, p[1] + half, p[2] + half);
                int fill = hot ? 0xEEFFE066 : 0xAAFFFFFF;
                int stroke = hot ? 0xFFFFE066 : 0xCCFFFFFF;
                Gizmos.cuboid(cube, GizmoStyle.strokeAndFill(stroke, 1.5f, fill)).setAlwaysOnTop();
            }
        }

        // Selection center cube (always shown; switches to move/rotate center gizmo on click/drag).
        double[] center = SelectionGizmoMath.boxCenter(box);
        double centerDist = distance(camera, center);
        double centerArrowLen = TransformGizmoMath.arrowLength(centerDist);
        double ringRadius = TransformGizmoMath.ringRadius(centerDist);
        double centerHalf = Math.max(0.14, Math.min(0.45, centerArrowLen * 0.075));
        boolean centerHot = boxTool.isDraggingCenter() || boxTool.isHoveredCenter();
        int centerFill = centerHot ? 0xEEFFE066 : (centerMode ? 0xEE7CC8FF : 0xBBFFFFFF);
        int centerStroke = centerHot ? 0xFFFFE066 : 0xFFFFFFFF;
        AABB centerCube = new AABB(
                center[0] - centerHalf, center[1] - centerHalf, center[2] - centerHalf,
                center[0] + centerHalf, center[1] + centerHalf, center[2] + centerHalf);
        Gizmos.cuboid(centerCube, GizmoStyle.strokeAndFill(centerStroke, 1.6f, centerFill)).setAlwaysOnTop();

        if (centerMode) {
            Vec3 c = new Vec3(center[0], center[1], center[2]);
            boolean ringHot = boxTool.isDraggingRotateRing() || boxTool.isHoveredRotateRing();
            int greenRingColor = ringHot ? 0xFF98FFA6 : 0xEE39E65B;
            emitThickRing(c, ringRadius, greenRingColor, ringHot);
            for (SelectionGizmoMath.Axis axis : SelectionGizmoMath.Axis.values()) {
                double[] dir = TransformGizmoMath.axisUnit(axis);
                boolean hot = axis == highlighted;
                int color = axisColor(axis, hot);
                emitThickArrow(c, dir[0], dir[1], dir[2], centerArrowLen, color, hot);
            }
        }
    }

    private static void emitPlacementToolOverlay(PlacementTool placement) {
        if (placement.isEraseModeActive()) {
            var eraseCells = placement.erasePreviewCells();
            int count = Math.min(eraseCells.size(), 4096);
            for (int i = 0; i < count; i++) {
                Gizmos.cuboid(eraseCells.get(i), 0.012f,
                        GizmoStyle.strokeAndFill(0xFFFF3B3B, 2.4f, 0x48FF3B3B));
            }
            return;
        }
        var origins = placement.previewOrigins();
        var conflicts = placement.conflictCells();
        int ghostStroke = placement.isAirTargetMode() ? 0xEE7CC8FF : 0xDDFFFFFF;
        if (placement.mode() == PlacementTool.Mode.BLUEPRINT && placement.hasBlueprint()) {
            int sx = placement.currentSizeX();
            int sy = placement.currentSizeY();
            int sz = placement.currentSizeZ();
            var conflictingOrigins = placement.conflictingStampOrigins();
            for (BlockPos origin : origins) {
                boolean hasConflict = conflictingOrigins.contains(origin.asLong());
                AABB box = new AABB(
                        origin.getX(), origin.getY(), origin.getZ(),
                        origin.getX() + sx, origin.getY() + sy, origin.getZ() + sz).inflate(0.01);
                Gizmos.cuboid(box, GizmoStyle.stroke(hasConflict ? 0xFFFF3B3B : ghostStroke,
                        hasConflict ? 2.6f : 2.0f));
            }
        } else {
            java.util.Set<Long> conflictSet = new java.util.HashSet<>(conflicts.size());
            for (BlockPos c : conflicts) {
                conflictSet.add(c.asLong());
            }
            for (BlockPos origin : origins) {
                if (!conflictSet.contains(origin.asLong())) {
                    Gizmos.cuboid(origin, 0.008f, GizmoStyle.stroke(ghostStroke, 2.0f));
                }
            }
        }
        for (BlockPos c : conflicts) {
            Gizmos.cuboid(c, 0.012f, GizmoStyle.strokeAndFill(0xFFFF3B3B, 2.6f, 0x78FF2B2B));
        }
    }

    private static void emitInspectSelectOverlay(InspectSelectTool inspectTool) {
        var footprint = inspectTool.hoveredFootprint();
        if (footprint != null && !footprint.isEmpty()) {
            for (BlockPos p : footprint) {
                Gizmos.cuboid(p, 0.01f, GizmoStyle.strokeAndFill(0xFF3FD8FF, 2.0f, 0x383FD8FF));
            }
            return;
        }
        BlockPos hovered = inspectTool.hoveredBlock();
        if (hovered != null) {
            Gizmos.cuboid(hovered, 0.01f, GizmoStyle.strokeAndFill(0xFF3FD8FF, 2.0f, 0x383FD8FF));
        }
    }

    private static void emitPipeRouteOverlay(PipeRouteTool pipeTool) {
        BlockPos hovered = pipeTool.hoveredBlock();
        if (hovered != null) {
            emitHoverTarget(hovered, pipeTool.isAirTargetMode());
        }

        var nodes = pipeTool.nodesNewestFirst();
        // Draw established nodes as solid white markers and subtle white links between consecutive nodes.
        for (int i = 0; i < nodes.size(); i++) {
            BlockPos n = nodes.get(i);
            Vec3 c = Vec3.atCenterOf(n);
            double half = (i == 0) ? 0.18 : 0.13;
            AABB marker = new AABB(
                    c.x - half, c.y - half, c.z - half,
                    c.x + half, c.y + half, c.z + half);
            Gizmos.cuboid(marker, GizmoStyle.strokeAndFill(0xFFFFFFFF, 1.5f, 0xEEFFFFFF)).setAlwaysOnTop();
            if (i + 1 < nodes.size()) {
                Gizmos.line(c, Vec3.atCenterOf(nodes.get(i + 1)), 0xAAFFFFFF, 2.0f).setAlwaysOnTop();
            }
        }

        // Draw live white dot + polyline preview from last established node to hovered cursor block.
        var plan = pipeTool.previewPlan();
        if (plan != null) {
            var waypoints = plan.waypoints();
            for (int i = 0; i < waypoints.size() - 1; i++) {
                var a = waypoints.get(i);
                var b = waypoints.get(i + 1);
                Gizmos.line(
                        new Vec3(a.x() + 0.5, a.y() + 0.5, a.z() + 0.5),
                        new Vec3(b.x() + 0.5, b.y() + 0.5, b.z() + 0.5),
                        0xFFFFFFFF, 3.2f).setAlwaysOnTop();
            }
            for (int i = 1; i < waypoints.size() - 1; i++) {
                var w = waypoints.get(i);
                Vec3 wc = new Vec3(w.x() + 0.5, w.y() + 0.5, w.z() + 0.5);
                AABB bendBox = new AABB(
                        wc.x - 0.14, wc.y - 0.14, wc.z - 0.14,
                        wc.x + 0.14, wc.y + 0.14, wc.z + 0.14);
                Gizmos.cuboid(bendBox, GizmoStyle.strokeAndFill(0xFFFFFFFF, 1.4f, 0xEEFFFFFF)).setAlwaysOnTop();
            }
            for (var cell : plan.cells()) {
                Vec3 cc = new Vec3(cell.x() + 0.5, cell.y() + 0.5, cell.z() + 0.5);
                Gizmos.point(cc, 0xFFFFFFFF, 5.0f).setAlwaysOnTop();
            }
        }

        for (BlockPos c : pipeTool.previewConflicts()) {
            Gizmos.cuboid(c, 0.012f, GizmoStyle.strokeAndFill(0xFFFF3B3B, 2.6f, 0x78FF2B2B));
        }
    }

    private static void emitHoverTarget(BlockPos hovered, boolean airMode) {
        if (airMode) {
            Gizmos.cuboid(hovered, 0.008f, GizmoStyle.strokeAndFill(HOVER_AIR_STROKE, 2.5f, HOVER_AIR_FILL));
            Gizmos.point(Vec3.atCenterOf(hovered), 0xFFFFFFFF, 6.0f);
        } else {
            Gizmos.cuboid(hovered, 0.006f, GizmoStyle.stroke(HOVER_SOLID_COLOR, 2.0f));
        }
    }

    private static int axisColor(SelectionGizmoMath.Axis axis, boolean hot) {
        return switch (axis) {
            case X -> hot ? AXIS_X_ACTIVE_COLOR : AXIS_X_COLOR;
            case Y -> hot ? AXIS_Y_ACTIVE_COLOR : AXIS_Y_COLOR;
            case Z -> hot ? AXIS_Z_ACTIVE_COLOR : AXIS_Z_COLOR;
        };
    }

    private static double distance(EditorCamera camera, double[] p) {
        double dx = p[0] - camera.x();
        double dy = p[1] - camera.y();
        double dz = p[2] - camera.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static void emitBlueprintPreviewGizmo() {
        int ox = ClientBlueprintPreview.originX();
        int oy = ClientBlueprintPreview.originY();
        int oz = ClientBlueprintPreview.originZ();
        int sx = ClientBlueprintPreview.currentSizeX();
        int sy = ClientBlueprintPreview.currentSizeY();
        int sz = ClientBlueprintPreview.currentSizeZ();

        AABB previewBox = new AABB(ox, oy, oz, ox + sx, oy + sy, oz + sz).inflate(0.01);
        int boxStroke = ClientBlueprintPreview.isCoarseStage() && ClientBlueprintPreview.isCoarseAirMode()
                ? 0xEE7CC8FF
                : 0xEEFFFFFF;
        Gizmos.cuboid(previewBox, GizmoStyle.stroke(boxStroke, 2.2f));
        if (!ClientBlueprintPreview.isFineTuneStage()) {
            return;
        }

        double[] center = ClientBlueprintPreview.gizmoCenter();
        double dist = distance(EditorViewport.camera(), center);
        double arrowLen = TransformGizmoMath.arrowLength(dist);
        double ringRadius = TransformGizmoMath.ringRadius(dist);
        double cubeHalf = Math.max(0.16, Math.min(0.48, arrowLen * 0.08));

        Vec3 c = new Vec3(center[0], center[1], center[2]);

        // Long world-axis alignment guides matching Axiom's move preview aesthetic.
        Gizmos.line(c.add(-64.0, 0.0, 0.0), c.add(64.0, 0.0, 0.0), 0x66FF4040, 1.2f);
        Gizmos.line(c.add(0.0, -64.0, 0.0), c.add(0.0, 64.0, 0.0), 0x6639D353, 1.2f);
        Gizmos.line(c.add(0.0, 0.0, -64.0), c.add(0.0, 0.0, 64.0), 0x663B82F6, 1.2f);

        // Decorative meridian rings (X & Z planes) + interactive green horizontal Y-rotation ring.
        boolean ringHot = ClientBlueprintPreview.isDraggingRotateRing()
                || ClientBlueprintPreview.isHoveredRotateRing();
        int greenRingColor = ringHot ? 0xFF98FFA6 : 0xEE39E65B;
        emitThickRing(c, ringRadius, greenRingColor, ringHot);

        final int segments = 36;
        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2.0 * i) / segments;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segments;
            double c0 = Math.cos(a0) * ringRadius;
            double s0 = Math.sin(a0) * ringRadius;
            double c1 = Math.cos(a1) * ringRadius;
            double s1 = Math.sin(a1) * ringRadius;

            // Subtle Red YZ & Blue XY reference rings like Axiom Figure 1 & 2
            Gizmos.line(c.add(0.0, c0, s0), c.add(0.0, c1, s1), 0x88E53935, 1.6f);
            Gizmos.line(c.add(c0, s0, 0.0), c.add(c1, s1, 0.0), 0x883B82F6, 1.6f);
        }

        // Center handle cube + Red X / Green Y / Blue Z thick 3D translation arrows
        boolean centerHot = ClientBlueprintPreview.isDraggingCenter() || ClientBlueprintPreview.isHoveredCenter();
        int centerFill = centerHot ? 0xEEFFE066 : 0xEEFFFFFF;
        int centerStroke = centerHot ? 0xFFFFE066 : 0xFFFFFFFF;
        AABB centerCube = new AABB(
                center[0] - cubeHalf, center[1] - cubeHalf, center[2] - cubeHalf,
                center[0] + cubeHalf, center[1] + cubeHalf, center[2] + cubeHalf);
        Gizmos.cuboid(centerCube, GizmoStyle.strokeAndFill(centerStroke, 1.6f, centerFill)).setAlwaysOnTop();

        SelectionGizmoMath.Axis hotAxis = ClientBlueprintPreview.draggingAxis() != null
                ? ClientBlueprintPreview.draggingAxis()
                : ClientBlueprintPreview.hoveredAxis();
        for (SelectionGizmoMath.Axis axis : SelectionGizmoMath.Axis.values()) {
            double[] dir = TransformGizmoMath.axisUnit(axis);
            boolean hot = axis == hotAxis;
            int color = axisColor(axis, hot);
            emitThickArrow(c, dir[0], dir[1], dir[2], arrowLen, color, hot);
        }
    }

    /**
     * Emits a solid 3D octagonal shaft + conical arrowhead via Blaze3D {@link GizmoPrimitives}
     * so 3-axis move/resize handles remain thick and crisp at any camera distance.
     */
    private static void emitThickArrow(
            Vec3 start, double dx, double dy, double dz, double length, int color, boolean hot) {
        double shaftEndLen = length * 0.76;
        double coneBaseLen = length * 0.72;
        double shaftRadius = Math.max(0.055, Math.min(0.45, length * (hot ? 0.048 : 0.036)));
        double coneRadius = Math.max(0.14, Math.min(1.15, length * (hot ? 0.13 : 0.105)));

        // Orthonormal basis (u, v) perpendicular to unit axis d = (dx, dy, dz).
        double ax = Math.abs(dy) < 0.9 ? 0.0 : 1.0;
        double ay = Math.abs(dy) < 0.9 ? 1.0 : 0.0;
        double ux = ay * dz - 0.0 * dy;
        double uy = 0.0 * dx - ax * dz;
        double uz = ax * dy - ay * dx;
        double uLen = Math.sqrt(ux * ux + uy * uy + uz * uz);
        if (uLen < 1.0e-8) {
            return;
        }
        ux /= uLen;
        uy /= uLen;
        uz /= uLen;
        double vx = dy * uz - dz * uy;
        double vy = dz * ux - dx * uz;
        double vz = dx * uy - dy * ux;

        final int sides = 8;
        Vec3[] shaftStartRing = new Vec3[sides];
        Vec3[] shaftEndRing = new Vec3[sides];
        Vec3[] coneBaseRing = new Vec3[sides];
        Vec3 shaftEnd = start.add(dx * shaftEndLen, dy * shaftEndLen, dz * shaftEndLen);
        Vec3 coneBase = start.add(dx * coneBaseLen, dy * coneBaseLen, dz * coneBaseLen);
        Vec3 tip = start.add(dx * length, dy * length, dz * length);

        for (int i = 0; i < sides; i++) {
            double ang = (Math.PI * 2.0 * i) / sides;
            double cos = Math.cos(ang);
            double sin = Math.sin(ang);
            double rx = ux * cos + vx * sin;
            double ry = uy * cos + vy * sin;
            double rz = uz * cos + vz * sin;
            shaftStartRing[i] = start.add(rx * shaftRadius, ry * shaftRadius, rz * shaftRadius);
            shaftEndRing[i] = shaftEnd.add(rx * shaftRadius, ry * shaftRadius, rz * shaftRadius);
            coneBaseRing[i] = coneBase.add(rx * coneRadius, ry * coneRadius, rz * coneRadius);
        }

        final double fUx = ux, fUy = uy, fUz = uz;
        Gizmos.addGizmo((GizmoPrimitives primitives, float alphaMultiplier) -> {
            for (int i = 0; i < sides; i++) {
                int next = (i + 1) % sides;
                float shade = 0.84f + 0.16f * (float) (0.5 + 0.5 * Math.sin((Math.PI * 2.0 * i) / sides));
                int sideColor = shadeColor(color, shade, alphaMultiplier);
                primitives.addQuad(
                        shaftStartRing[i], shaftStartRing[next],
                        shaftEndRing[next], shaftEndRing[i],
                        sideColor);
            }
            // Cone lateral surface as a triangle fan from tip around the base ring.
            Vec3[] coneFan = new Vec3[sides + 2];
            coneFan[0] = tip;
            for (int i = 0; i <= sides; i++) {
                coneFan[i + 1] = coneBaseRing[i % sides];
            }
            primitives.addTriangleFan(coneFan, shadeColor(color, 1.0f, alphaMultiplier));

            // Cone underside base cap so looking from behind still shows a solid head.
            Vec3[] capFan = new Vec3[sides + 2];
            capFan[0] = coneBase;
            for (int i = 0; i <= sides; i++) {
                capFan[i + 1] = coneBaseRing[(sides - (i % sides)) % sides];
            }
            primitives.addTriangleFan(capFan, shadeColor(color, 0.78f, alphaMultiplier));
        }).setAlwaysOnTop();
    }

    /** Emits a flat horizontal 3D ribbon ring for the interactive Y-rotation handle. */
    private static void emitThickRing(Vec3 center, double radius, int color, boolean hot) {
        double halfW = Math.max(0.035, Math.min(0.28, radius * (hot ? 0.035 : 0.022)));
        double rInner = Math.max(0.1, radius - halfW);
        double rOuter = radius + halfW;
        final int segments = 36;
        Gizmos.addGizmo((GizmoPrimitives primitives, float alphaMultiplier) -> {
            int argb = shadeColor(color, 1.0f, alphaMultiplier);
            for (int i = 0; i < segments; i++) {
                double a0 = (Math.PI * 2.0 * i) / segments;
                double a1 = (Math.PI * 2.0 * (i + 1)) / segments;
                double c0 = Math.cos(a0);
                double s0 = Math.sin(a0);
                double c1 = Math.cos(a1);
                double s1 = Math.sin(a1);
                primitives.addQuad(
                        center.add(c0 * rInner, 0.0, s0 * rInner),
                        center.add(c0 * rOuter, 0.0, s0 * rOuter),
                        center.add(c1 * rOuter, 0.0, s1 * rOuter),
                        center.add(c1 * rInner, 0.0, s1 * rInner),
                        argb);
            }
        }).setAlwaysOnTop();
    }

    private static int shadeColor(int argb, float factor, float alphaMultiplier) {
        int a = Math.max(0, Math.min(255, Math.round(((argb >>> 24) & 0xFF) * alphaMultiplier)));
        int r = Math.max(0, Math.min(255, Math.round(((argb >>> 16) & 0xFF) * factor)));
        int g = Math.max(0, Math.min(255, Math.round(((argb >>> 8) & 0xFF) * factor)));
        int b = Math.max(0, Math.min(255, Math.round((argb & 0xFF) * factor)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void emitDatumPlaneGrid(
            BlockBox activeBox, FoundationTool foundation, boolean foundationActive) {
        EditorCamera camera = EditorViewport.camera();
        double planeY = foundation.datumY() + 1.006;
        double heightDiff = Math.abs(camera.y() - planeY);

        BlockBox gridBox = foundation.computeVisibleGridBox(Minecraft.getInstance());
        int minX = gridBox.minX();
        int maxX = gridBox.maxX() + 1;
        int minZ = gridBox.minZ();
        int maxZ = gridBox.maxZ() + 1;

        // Tier 1: 16-block chunk major grid lines across the entire visible grid window.
        for (int x = minX; x <= maxX; x++) {
            if (Math.floorMod(x, 16) == 0) {
                Gizmos.line(new Vec3(x, planeY, minZ), new Vec3(x, planeY, maxZ), DSP_GRID_MAJOR_COLOR, 2.6f);
            }
        }
        for (int z = minZ; z <= maxZ; z++) {
            if (Math.floorMod(z, 16) == 0) {
                Gizmos.line(new Vec3(minX, planeY, z), new Vec3(maxX, planeY, z), DSP_GRID_MAJOR_COLOR, 2.6f);
            }
        }

        // Tier 2: 4-block sub-grid lines across the visible window (clamped ±96 when very high up).
        int centerX = (minX + maxX) / 2;
        int centerZ = (minZ + maxZ) / 2;
        int subMinX = heightDiff <= 110.0 ? minX : Math.max(minX, centerX - 96);
        int subMaxX = heightDiff <= 110.0 ? maxX : Math.min(maxX, centerX + 96);
        int subMinZ = heightDiff <= 110.0 ? minZ : Math.max(minZ, centerZ - 96);
        int subMaxZ = heightDiff <= 110.0 ? maxZ : Math.min(maxZ, centerZ + 96);
        for (int x = subMinX; x <= subMaxX; x++) {
            if (Math.floorMod(x, 4) == 0 && Math.floorMod(x, 16) != 0) {
                Gizmos.line(new Vec3(x, planeY, subMinZ), new Vec3(x, planeY, subMaxZ), DSP_GRID_SUB_COLOR, 1.6f);
            }
        }
        for (int z = subMinZ; z <= subMaxZ; z++) {
            if (Math.floorMod(z, 4) == 0 && Math.floorMod(z, 16) != 0) {
                Gizmos.line(new Vec3(subMinX, planeY, z), new Vec3(subMaxX, planeY, z), DSP_GRID_SUB_COLOR, 1.6f);
            }
        }

        // Tier 3: 1-block unit lines around the focus region at low/medium camera altitude.
        if (heightDiff <= 60.0) {
            BlockPos focus = foundation.hoveredGridCell();
            int focusX = focus != null ? focus.getX() : (int) Math.floor(camera.x());
            int focusZ = focus != null ? focus.getZ() : (int) Math.floor(camera.z());
            int unitRadius = Math.min(64, Math.max(32, (int) Math.ceil(Math.max(32.0, heightDiff * 1.1))));
            int uMinX = Math.max(minX, focusX - unitRadius);
            int uMaxX = Math.min(maxX, focusX + unitRadius);
            int uMinZ = Math.max(minZ, focusZ - unitRadius);
            int uMaxZ = Math.min(maxZ, focusZ + unitRadius);

            int unitAlpha;
            if (heightDiff <= 36.0) {
                unitAlpha = 0x55;
            } else {
                double t = (heightDiff - 36.0) / 24.0;
                unitAlpha = Math.round((float) (0x55 + t * (0x1C - 0x55)));
            }
            int unitColor = (unitAlpha << 24) | (DSP_GRID_UNIT_COLOR & 0x00FFFFFF);
            for (int x = uMinX; x <= uMaxX; x++) {
                if (Math.floorMod(x, 4) != 0) {
                    Gizmos.line(new Vec3(x, planeY, uMinZ), new Vec3(x, planeY, uMaxZ), unitColor, 1.1f);
                }
            }
            for (int z = uMinZ; z <= uMaxZ; z++) {
                if (Math.floorMod(z, 4) != 0) {
                    Gizmos.line(new Vec3(uMinX, planeY, z), new Vec3(uMaxX, planeY, z), unitColor, 1.1f);
                }
            }
        }

        // Outer border of the floating grid window.
        Gizmos.rect(
                new Vec3(minX, planeY, minZ),
                new Vec3(maxX, planeY, minZ),
                new Vec3(maxX, planeY, maxZ),
                new Vec3(minX, planeY, maxZ),
                GizmoStyle.stroke(0xAA4DFF9B, 2.0f));

        if (activeBox != null) {
            double bx0 = activeBox.minX();
            double bx1 = activeBox.maxX() + 1.0;
            double bz0 = activeBox.minZ();
            double bz1 = activeBox.maxZ() + 1.0;
            Gizmos.rect(
                    new Vec3(bx0, planeY + 0.004, bz0),
                    new Vec3(bx1, planeY + 0.004, bz0),
                    new Vec3(bx1, planeY + 0.004, bz1),
                    new Vec3(bx0, planeY + 0.004, bz1),
                    GizmoStyle.strokeAndFill(DSP_FOOTPRINT_STROKE, 2.8f, DSP_FOOTPRINT_FILL));

            if (foundationActive
                    && foundation.fillMode() == FoundationFillMode.DECK_AND_PILLARS
                    && foundation.isFillBelow()) {
                int spacing = foundation.pillarSpacing();
                double bottomY = planeY - Math.min(foundation.fillBelowDepth(), 12);
                int count = 0;
                for (int z = activeBox.minZ(); z <= activeBox.maxZ() && count < MAX_PILLAR_PREVIEWS; z++) {
                    if (Math.floorMod(z, spacing) != 0) {
                        continue;
                    }
                    for (int x = activeBox.minX(); x <= activeBox.maxX() && count < MAX_PILLAR_PREVIEWS; x++) {
                        if (Math.floorMod(x, spacing) != 0) {
                            continue;
                        }
                        Gizmos.line(
                                new Vec3(x + 0.5, bottomY, z + 0.5),
                                new Vec3(x + 0.5, planeY, z + 0.5),
                                DSP_PILLAR_COLOR,
                                2.4f);
                        count++;
                    }
                }
            }
        }

        if (foundationActive) {
            if (foundation.isPickingDatumY()) {
                BlockPos pickPos = foundation.hoveredPickBlock();
                if (pickPos != null) {
                    Gizmos.cuboid(pickPos, 0.01f, GizmoStyle.strokeAndFill(
                            DSP_GRID_MAJOR_COLOR, 2.6f, 0x4434F59C));
                }
            } else {
                BlockPos cell = foundation.hoveredGridCell();
                if (cell != null) {
                    double cx = cell.getX();
                    double cz = cell.getZ();
                    Gizmos.rect(
                            new Vec3(cx, planeY + 0.008, cz),
                            new Vec3(cx + 1.0, planeY + 0.008, cz),
                            new Vec3(cx + 1.0, planeY + 0.008, cz + 1.0),
                            new Vec3(cx, planeY + 0.008, cz + 1.0),
                            GizmoStyle.strokeAndFill(DSP_HOVER_STROKE, 2.5f, DSP_HOVER_FILL));
                }
            }
        }
    }
}
