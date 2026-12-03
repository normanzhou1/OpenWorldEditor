package com.norman.client.viewport;

import com.norman.client.tool.BoxSelectTool;
import com.norman.client.tool.EditorTools;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionGizmoMath;
import com.norman.openworldeditor.network.protocol.ClientEditorState;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.core.BlockPos;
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
            boolean locked = EditorTools.BOX_SELECT.isSelectionLocked();
            BoxSelectTool boxTool = EditorTools.active() instanceof BoxSelectTool tool ? tool : null;
            BlockBox box = resolveDisplayBox(EditorTools.BOX_SELECT);
            if (box != null) {
                emitSelectionBox(box, locked);
                if (boxTool != null && !locked) {
                    emitCornerGizmos(box, boxTool);
                }
            }
            if (boxTool != null && !locked && !boxTool.isDraggingGizmo()) {
                BlockPos hovered = boxTool.hoveredBlock();
                if (hovered != null) {
                    emitHoverTarget(hovered, boxTool.isAirTargetMode());
                }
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

    private static void emitCornerGizmos(BlockBox box, BoxSelectTool boxTool) {
        EditorCamera camera = EditorViewport.camera();
        SelectionGizmoMath.Corner active = boxTool.activeCorner();
        double[] p0 = SelectionGizmoMath.cornerWorldPos(box, active);
        double camDist = distance(camera, p0);
        double arrowLen = SelectionGizmoMath.arrowLength(camDist);
        double cubeHalf = Math.max(0.12, Math.min(0.45, arrowLen * 0.07));

        AABB activeCube = new AABB(
                p0[0] - cubeHalf, p0[1] - cubeHalf, p0[2] - cubeHalf,
                p0[0] + cubeHalf, p0[1] + cubeHalf, p0[2] + cubeHalf);
        Gizmos.cuboid(activeCube, GizmoStyle.strokeAndFill(0xFFFFFFFF, 1.5f, 0xEEFFFFFF)).setAlwaysOnTop();

        SelectionGizmoMath.Axis highlighted = boxTool.isDraggingGizmo()
                ? boxTool.dragAxis()
                : boxTool.hoveredAxis();

        Vec3 start = new Vec3(p0[0], p0[1], p0[2]);
        for (SelectionGizmoMath.Axis axis : SelectionGizmoMath.Axis.values()) {
            double[] dir = SelectionGizmoMath.axisDirection(active, axis);
            Vec3 end = start.add(dir[0] * arrowLen, dir[1] * arrowLen, dir[2] * arrowLen);
            boolean hot = axis == highlighted;
            int color = axisColor(axis, hot);
            float width = hot ? 5.0f : 3.5f;
            Gizmos.arrow(start, end, color, width).setAlwaysOnTop();
        }

        SelectionGizmoMath.Corner opp = active.opposite();
        double[] q = SelectionGizmoMath.cornerWorldPos(box, opp);
        double oppLen = SelectionGizmoMath.arrowLength(distance(camera, q));
        double oppHalf = Math.max(0.11, Math.min(0.42, oppLen * 0.065));
        boolean oppHot = boxTool.hoveredHandleCorner() == opp;
        AABB oppCube = new AABB(
                q[0] - oppHalf, q[1] - oppHalf, q[2] - oppHalf,
                q[0] + oppHalf, q[1] + oppHalf, q[2] + oppHalf);
        int oppFill = oppHot ? 0xEEFFE066 : 0xAAFFFFFF;
        int oppStroke = oppHot ? 0xFFFFE066 : 0xCCFFFFFF;
        Gizmos.cuboid(oppCube, GizmoStyle.strokeAndFill(oppStroke, 1.5f, oppFill)).setAlwaysOnTop();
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
}
