package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.EditorClientNetwork;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionGizmoMath;
import com.norman.openworldeditor.engine.core.selection.SelectionLimits;
import com.norman.openworldeditor.engine.core.selection.TransformGizmoMath;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;

/**
 * Box selection tool:
 * <ul>
 *   <li>Left-click places corner 1 / corner 2 (cancelled via {@code Esc} / {@code Del}, never a
 *       3rd click), either snapped to solid blocks or in floating air-block mode ({@code Ctrl + Scroll}
 *       or {@code X}).</li>
 *   <li>Once a selection box is active, left-drag on empty space pans the camera (same as Camera
 *       Move), and the white block hover wireframe is hidden.</li>
 *   <li>All 8 corners can be dragged directly in 3D or clicked to expose 3-axis resize arrows, and
 *       the box center exposes a coarse-drag cube, 3-axis translation arrows, and a 90° rotation ring.</li>
 * </ul>
 */
public final class BoxSelectTool implements EditorTool {

    public enum ActiveHandle {
        CORNER,
        CENTER
    }

    private static final double AIR_MIN_DISTANCE = 2.0;
    private static final double AIR_MAX_DISTANCE = ViewportPicking.REACH_BLOCKS;
    private static final double AIR_DEFAULT_DISTANCE = 14.0;
    private static final double GIZMO_PICK_RATIO = 0.14;
    private static final long PENDING_BOX_TIMEOUT_NANOS = 1_500_000_000L;

    private BlockPos hoveredBlock;
    private boolean airTargetMode;
    private double airTargetDistance = AIR_DEFAULT_DISTANCE;

    private ActiveHandle activeHandle = ActiveHandle.CORNER;
    private SelectionGizmoMath.Corner activeCorner = SelectionGizmoMath.Corner.MAX;
    private SelectionGizmoMath.Axis hoveredAxis;
    private SelectionGizmoMath.Corner hoveredHandleCorner;
    private boolean hoveredCenter;
    private boolean hoveredRotateRing;

    private boolean draggingGizmo;
    private boolean draggingCenter;
    private boolean draggingCorner;
    private boolean draggingRotateRing;
    private ActiveHandle dragHandleKind = ActiveHandle.CORNER;
    private SelectionGizmoMath.Axis dragAxis;
    private SelectionGizmoMath.Corner dragCorner;
    private BlockBox dragInitialBox;
    private BlockBox dragPreviewBox;
    private double dragStartT;
    private double[] dragOrigin;
    private double[] dragDir;
    private double[] dragPlaneNormal;
    private double[] dragStartHit;
    private double dragStartAngle;

    private BlockBox pendingSubmittedBox;
    private SelectionStatePayload submittedBaselineState;
    private long pendingSubmittedAtNanos;

    private boolean selectionLocked;
    private boolean awaitingSecondCorner;

    @Override
    public String id() {
        return "box_select";
    }

    @Override
    public String titleKey() {
        return "tool.openworldeditor.box_select.name";
    }

    @Override
    public String statusHintKey() {
        return "status.openworldeditor.tool.box_select";
    }

    /** Latest block hovered by the cursor inside the viewport, or {@code null}. */
    public BlockPos hoveredBlock() {
        return hoveredBlock;
    }

    /** Whether targeting is currently detached from solid geometry along the camera ray. */
    public boolean isAirTargetMode() {
        return airTargetMode;
    }

    /** Current distance (in blocks) of the floating air target from the camera. */
    public double airTargetDistance() {
        return airTargetDistance;
    }

    /** Explicitly enables or disables floating air-block targeting. */
    public void setAirTargetMode(boolean enabled) {
        if (airTargetMode == enabled) {
            return;
        }
        airTargetMode = enabled;
        hoveredBlock = null;
    }

    /** Toggles between floating air-block targeting and solid-block snapping. */
    public void toggleAirTargetMode() {
        setAirTargetMode(!airTargetMode);
    }

    /** Active handle mode: corner resize arrows or center move/rotate gizmo. */
    public ActiveHandle activeHandle() {
        return activeHandle;
    }

    /** Corner currently displaying resize arrows when {@link #activeHandle()} is {@link ActiveHandle#CORNER}. */
    public SelectionGizmoMath.Corner activeCorner() {
        return activeCorner;
    }

    /** Currently hovered translation/resize axis arrow, or {@code null}. */
    public SelectionGizmoMath.Axis hoveredAxis() {
        return hoveredAxis;
    }

    /** Any of the 8 corners currently hovered by the cursor, or {@code null}. */
    public SelectionGizmoMath.Corner hoveredHandleCorner() {
        return hoveredHandleCorner;
    }

    public boolean isHoveredCenter() {
        return hoveredCenter;
    }

    public boolean isHoveredRotateRing() {
        return hoveredRotateRing;
    }

    /** True while corner 1 is placed and waiting for corner 2. */
    public boolean isAwaitingSecondCorner() {
        return awaitingSecondCorner;
    }

    /** True once a two-corner (or UI/gizmo-edited) selection box is complete. */
    public boolean hasCompletedSelection() {
        return liveDisplayBox() != null && !awaitingSecondCorner;
    }

    /** Synchronizes local two-corner tracking with authoritative server selection updates. */
    public void onServerSelectionState(SelectionStatePayload payload) {
        if (payload == null || !payload.present()) {
            awaitingSecondCorner = false;
            hoveredAxis = null;
            hoveredHandleCorner = null;
            hoveredCenter = false;
            hoveredRotateRing = false;
        } else if (payload.volume() > 1L) {
            awaitingSecondCorner = false;
        }
    }

    /** Called when another tool (e.g. FoundationTool) places a selection corner. */
    public void noteExternalCornerClick() {
        awaitingSecondCorner = (liveDisplayBox() == null || !awaitingSecondCorner);
        if (!awaitingSecondCorner) {
            hoveredBlock = null;
        }
    }

    /** True while dragging any selection gizmo (corner cube, corner arrow, center cube, center arrow, or ring). */
    public boolean isDraggingGizmo() {
        return draggingGizmo || draggingCenter || draggingCorner || draggingRotateRing;
    }

    public boolean isDraggingCenter() {
        return draggingCenter;
    }

    public boolean isDraggingCorner() {
        return draggingCorner;
    }

    public SelectionGizmoMath.Corner dragCorner() {
        return dragCorner;
    }

    public boolean isDraggingRotateRing() {
        return draggingRotateRing;
    }

    /** Axis currently being dragged, or {@code null}. */
    public SelectionGizmoMath.Axis dragAxis() {
        return dragAxis;
    }

    /** Box to render and inspect right now (live drag preview or awaiting server ack, else server state). */
    public BlockBox liveDisplayBox() {
        if (isDraggingGizmo() && dragPreviewBox != null) {
            return dragPreviewBox;
        }
        clearStalePendingSubmission();
        if (pendingSubmittedBox != null) {
            return pendingSubmittedBox;
        }
        return currentServerBox();
    }

    /** True while showing an optimistic local box (dragging or waiting 1-2 ticks for server ack). */
    public boolean hasPendingLocalBox() {
        clearStalePendingSubmission();
        return isDraggingGizmo() || pendingSubmittedBox != null;
    }

    /** True while the selection is locked against accidental clicks and corner arrow drags. */
    public boolean isSelectionLocked() {
        if (selectionLocked && !hasPendingLocalBox() && !ClientSelectionState.current().present()) {
            selectionLocked = false;
        }
        return selectionLocked;
    }

    /** Toggles lock/pin state on the current selection box (hotkey: Enter). */
    public void toggleSelectionLock() {
        if (isDraggingGizmo()) {
            commitGizmoDrag();
        }
        if (isSelectionLocked()) {
            selectionLocked = false;
            return;
        }
        if (hasCompletedSelection()) {
            selectionLocked = true;
            hoveredAxis = null;
            hoveredHandleCorner = null;
            hoveredCenter = false;
            hoveredRotateRing = false;
            hoveredBlock = null;
        }
    }

    /** Applies a validated box edit from the left-pane numeric inputs or hotkeys. */
    public boolean applyBoxFromUi(Minecraft client, BlockBox targetBox) {
        if (targetBox == null) {
            return false;
        }
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(targetBox);
        if (refusal.isPresent()) {
            if (client != null && client.player != null) {
                client.player.sendOverlayMessage(Component.literal("选区超限：" + refusal.get()));
            }
            return false;
        }
        ClientIrregularSelection.clear();
        submitUpdatedBox(targetBox);
        return true;
    }

    /** Swaps the selection box's X/Z dimensions 90° around its block center. */
    public void rotateSelectionBox90(Minecraft client) {
        BlockBox current = liveDisplayBox();
        if (current == null) {
            return;
        }
        applyBoxFromUi(client, SelectionGizmoMath.rotateBox90(current));
    }

    /** Cancels any active selection on both client and server (hotkey: Esc / Delete / Backspace). */
    public void clearSelection() {
        cancelGizmoDrag();
        clearPendingSubmission();
        selectionLocked = false;
        awaitingSecondCorner = false;
        hoveredAxis = null;
        hoveredHandleCorner = null;
        hoveredCenter = false;
        hoveredRotateRing = false;
        hoveredBlock = null;
        ClientSelectionState.reset();
        EditorClientNetwork.clearSelection();
    }

    /** Cancels transient drag/lock states when an authoritative history replay overrides the box. */
    public void cancelTransientForReplay() {
        cancelGizmoDrag();
        clearPendingSubmission();
        selectionLocked = false;
        awaitingSecondCorner = false;
        hoveredAxis = null;
        hoveredHandleCorner = null;
        hoveredCenter = false;
        hoveredRotateRing = false;
    }

    /** Full cleanup when closing the editor session or disconnecting. */
    public void resetSessionState() {
        onDeactivate();
        clearPendingSubmission();
        selectionLocked = false;
        awaitingSecondCorner = false;
    }

    @Override
    public boolean onMouseWheel(Minecraft client, double mouseX, double mouseY, double deltaY) {
        var window = client.getWindow();
        boolean ctrlDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
        if (!ctrlDown || hasCompletedSelection() || isSelectionLocked()) {
            return false;
        }
        if (!airTargetMode) {
            double hitDist = ViewportPicking.pickHitDistance(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
            airTargetDistance = hitDist > 0.0
                    ? clampAirDistance(Math.round(hitDist))
                    : AIR_DEFAULT_DISTANCE;
            airTargetMode = true;
        }
        boolean shiftDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT);
        double step = shiftDown ? 4.0 : 1.0;
        airTargetDistance = clampAirDistance(airTargetDistance + Math.signum(deltaY) * step);
        hoveredBlock = ViewportPicking.pickAirBlock(client, mouseX, mouseY, airTargetDistance);
        return true;
    }

    @Override
    public boolean onMouseMove(Minecraft client, double mouseX, double mouseY) {
        if (EditorCameraController.isPanning()) {
            EditorCameraController.pan(client, mouseX, mouseY);
            return true;
        }
        if (isDraggingGizmo()) {
            updateGizmoDrag(client, mouseX, mouseY);
            return true;
        }
        if (!EditorCameraController.isLooking() && !EditorCameraController.isOrbiting()) {
            updateHover(client, mouseX, mouseY);
        }
        return false;
    }

    @Override
    public boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        if (isSelectionLocked()) {
            EditorCameraController.beginPan(client, mouseX, mouseY);
            return true;
        }
        if (hasCompletedSelection()) {
            updateGizmoHover(client, mouseX, mouseY);
            if (hoveredCenter && tryBeginCenterDrag(client, mouseX, mouseY)) {
                return true;
            }
            if (hoveredAxis != null) {
                if (activeHandle == ActiveHandle.CENTER
                        ? tryBeginCenterAxisDrag(client, mouseX, mouseY, hoveredAxis)
                        : tryBeginGizmoDrag(client, mouseX, mouseY, hoveredAxis)) {
                    return true;
                }
            }
            if (hoveredRotateRing && tryBeginRotateRingDrag(client, mouseX, mouseY)) {
                return true;
            }
            if (hoveredHandleCorner != null && tryBeginCornerDrag(client, mouseX, mouseY, hoveredHandleCorner)) {
                return true;
            }
            // Selection already exists: left-drag on empty space pans the camera (cancel via Esc/Del).
            EditorCameraController.beginPan(client, mouseX, mouseY);
            return true;
        }
        BlockPos hit = pickTarget(client, mouseX, mouseY);
        hoveredBlock = hit;
        if (hit != null) {
            awaitingSecondCorner = !awaitingSecondCorner;
            clearPendingSubmission();
            ClientIrregularSelection.clear();
            EditorClientNetwork.sendSelectionCorner(hit);
            if (!awaitingSecondCorner) {
                hoveredBlock = null;
            }
        }
        return true;
    }

    @Override
    public boolean onLeftUp(Minecraft client, double mouseX, double mouseY) {
        if (EditorCameraController.isPanning()) {
            EditorCameraController.endPan();
        }
        if (isDraggingGizmo()) {
            commitGizmoDrag();
        }
        return true;
    }

    @Override
    public void onFrameUpdate(Minecraft client, double mouseX, double mouseY, boolean leftButtonDown) {
        if (isDraggingGizmo()) {
            if (!leftButtonDown) {
                commitGizmoDrag();
                return;
            }
            updateGizmoDrag(client, mouseX, mouseY);
            return;
        }
        if (!EditorCameraController.isLooking()
                && !EditorCameraController.isOrbiting()
                && !EditorCameraController.isPanning()) {
            updateHover(client, mouseX, mouseY);
        }
    }

    @Override
    public void onDeactivate() {
        EditorCameraController.endPan();
        cancelGizmoDrag();
        hoveredBlock = null;
        hoveredAxis = null;
        hoveredHandleCorner = null;
        hoveredCenter = false;
        hoveredRotateRing = false;
        airTargetMode = false;
    }

    private void updateHover(Minecraft client, double mouseX, double mouseY) {
        if (isSelectionLocked()) {
            hoveredAxis = null;
            hoveredHandleCorner = null;
            hoveredCenter = false;
            hoveredRotateRing = false;
            hoveredBlock = null;
            return;
        }
        if (hasCompletedSelection()) {
            updateGizmoHover(client, mouseX, mouseY);
            hoveredBlock = null;
            return;
        }
        hoveredAxis = null;
        hoveredHandleCorner = null;
        hoveredCenter = false;
        hoveredRotateRing = false;
        hoveredBlock = pickTarget(client, mouseX, mouseY);
    }

    private BlockPos pickTarget(Minecraft client, double mouseX, double mouseY) {
        return airTargetMode
                ? ViewportPicking.pickAirBlock(client, mouseX, mouseY, airTargetDistance)
                : ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
    }

    private void updateGizmoHover(Minecraft client, double mouseX, double mouseY) {
        hoveredAxis = null;
        hoveredHandleCorner = null;
        hoveredCenter = false;
        hoveredRotateRing = false;
        BlockBox box = liveDisplayBox();
        if (box == null || awaitingSecondCorner || !isInsideImage(client, mouseX, mouseY)) {
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] rayOrigin = {camera.x(), camera.y(), camera.z()};
        double[] rayDir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (rayDir == null) {
            return;
        }

        double[] center = SelectionGizmoMath.boxCenter(box);
        double centerDist = distance(camera.x(), camera.y(), camera.z(), center[0], center[1], center[2]);
        double centerArrowLen = TransformGizmoMath.arrowLength(centerDist);
        double centerRingRadius = TransformGizmoMath.ringRadius(centerDist);
        double centerCubeHalf = Math.max(0.14, Math.min(0.45, centerArrowLen * 0.075));
        if (TransformGizmoMath.pickCenterHandle(rayOrigin, rayDir, center, centerCubeHalf)) {
            hoveredCenter = true;
            return;
        }

        if (activeHandle == ActiveHandle.CORNER) {
            double[] p0 = SelectionGizmoMath.cornerWorldPos(box, activeCorner);
            double camDist = distance(camera.x(), camera.y(), camera.z(), p0[0], p0[1], p0[2]);
            double arrowLen = SelectionGizmoMath.arrowLength(camDist);
            double activeCubeHalf = Math.max(0.12, Math.min(0.45, arrowLen * 0.07));
            if (TransformGizmoMath.pickCenterHandle(rayOrigin, rayDir, p0, activeCubeHalf)) {
                hoveredHandleCorner = activeCorner;
                return;
            }
            double threshold = arrowLen * GIZMO_PICK_RATIO;
            double startOffset = arrowLen * 0.20;

            double bestDist = threshold;
            for (SelectionGizmoMath.Axis axis : SelectionGizmoMath.Axis.values()) {
                double[] u = SelectionGizmoMath.axisDirection(activeCorner, axis);
                double dist = SelectionGizmoMath.raySegmentDistance(
                        camera.x(), camera.y(), camera.z(),
                        rayDir[0], rayDir[1], rayDir[2],
                        p0[0] + u[0] * startOffset, p0[1] + u[1] * startOffset, p0[2] + u[2] * startOffset,
                        p0[0] + u[0] * arrowLen, p0[1] + u[1] * arrowLen, p0[2] + u[2] * arrowLen);
                if (dist <= bestDist) {
                    bestDist = dist;
                    hoveredAxis = axis;
                }
            }
            if (hoveredAxis != null) {
                return;
            }
        } else {
            SelectionGizmoMath.Axis centerAxis =
                    TransformGizmoMath.pickArrowAxis(rayOrigin, rayDir, center, centerArrowLen);
            if (centerAxis != null) {
                hoveredAxis = centerAxis;
                return;
            }
            if (TransformGizmoMath.pickHorizontalRing(rayOrigin, rayDir, center, centerRingRadius)) {
                hoveredRotateRing = true;
                return;
            }
        }

        double bestCornerDist = Double.POSITIVE_INFINITY;
        for (SelectionGizmoMath.Corner corner : SelectionGizmoMath.Corner.values()) {
            if (activeHandle == ActiveHandle.CORNER && corner == activeCorner) {
                continue;
            }
            double[] q = SelectionGizmoMath.cornerWorldPos(box, corner);
            double cornerDist = distance(camera.x(), camera.y(), camera.z(), q[0], q[1], q[2]);
            double arrowLen = SelectionGizmoMath.arrowLength(cornerDist);
            double cornerHalf = Math.max(0.10, Math.min(0.38, arrowLen * 0.06));
            double cornerThreshold = Math.max(cornerHalf * 1.9, arrowLen * GIZMO_PICK_RATIO);
            double rayDist = SelectionGizmoMath.rayPointDistance(
                    camera.x(), camera.y(), camera.z(),
                    rayDir[0], rayDir[1], rayDir[2],
                    q[0], q[1], q[2]);
            if (rayDist <= cornerThreshold && rayDist < bestCornerDist) {
                bestCornerDist = rayDist;
                hoveredHandleCorner = corner;
            }
        }
    }

    private boolean tryBeginCornerDrag(
            Minecraft client, double mouseX, double mouseY, SelectionGizmoMath.Corner corner) {
        BlockBox box = liveDisplayBox();
        if (box == null) {
            return false;
        }
        activeHandle = ActiveHandle.CORNER;
        activeCorner = corner;
        hoveredHandleCorner = corner;
        hoveredCenter = false;
        hoveredRotateRing = false;
        hoveredAxis = null;
        hoveredBlock = null;

        EditorCamera camera = EditorViewport.camera();
        double[] rayOrigin = {camera.x(), camera.y(), camera.z()};
        double[] rayDir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (rayDir == null) {
            return true;
        }
        double[] cornerPos = SelectionGizmoMath.cornerWorldPos(box, corner);
        double[] planeNormal = camera.viewVector();
        double[] hit = TransformGizmoMath.intersectViewPlane(rayOrigin, rayDir, cornerPos, planeNormal);
        if (hit == null) {
            return true;
        }
        draggingCorner = true;
        draggingGizmo = false;
        draggingCenter = false;
        draggingRotateRing = false;
        dragHandleKind = ActiveHandle.CORNER;
        dragCorner = corner;
        dragInitialBox = box;
        dragPreviewBox = box;
        dragOrigin = cornerPos;
        dragPlaneNormal = planeNormal;
        dragStartHit = hit;
        return true;
    }

    private boolean tryBeginCenterDrag(Minecraft client, double mouseX, double mouseY) {
        BlockBox box = liveDisplayBox();
        if (box == null) {
            return false;
        }
        activeHandle = ActiveHandle.CENTER;
        EditorCamera camera = EditorViewport.camera();
        double[] rayOrigin = {camera.x(), camera.y(), camera.z()};
        double[] rayDir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (rayDir == null) {
            return true;
        }
        double[] center = SelectionGizmoMath.boxCenter(box);
        double[] planeNormal = camera.viewVector();
        double[] hit = TransformGizmoMath.intersectViewPlane(rayOrigin, rayDir, center, planeNormal);
        if (hit == null) {
            return true;
        }
        draggingCenter = true;
        draggingGizmo = false;
        draggingRotateRing = false;
        dragHandleKind = ActiveHandle.CENTER;
        dragInitialBox = box;
        dragPreviewBox = box;
        dragOrigin = center;
        dragPlaneNormal = planeNormal;
        dragStartHit = hit;
        hoveredBlock = null;
        return true;
    }

    private boolean tryBeginCenterAxisDrag(
            Minecraft client, double mouseX, double mouseY, SelectionGizmoMath.Axis axis) {
        BlockBox box = liveDisplayBox();
        if (box == null) {
            return false;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] ray = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (ray == null) {
            return false;
        }
        double[] center = SelectionGizmoMath.boxCenter(box);
        double[] axisDir = TransformGizmoMath.axisUnit(axis);
        double startT = SelectionGizmoMath.closestAxisParameter(
                camera.x(), camera.y(), camera.z(),
                ray[0], ray[1], ray[2],
                center[0], center[1], center[2],
                axisDir[0], axisDir[1], axisDir[2]);
        if (!Double.isFinite(startT)) {
            return false;
        }
        draggingGizmo = true;
        draggingCenter = false;
        draggingRotateRing = false;
        dragHandleKind = ActiveHandle.CENTER;
        dragAxis = axis;
        dragInitialBox = box;
        dragPreviewBox = box;
        dragStartT = startT;
        dragOrigin = center;
        dragDir = axisDir;
        hoveredBlock = null;
        return true;
    }

    private boolean tryBeginRotateRingDrag(Minecraft client, double mouseX, double mouseY) {
        BlockBox box = liveDisplayBox();
        if (box == null) {
            return false;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] rayOrigin = {camera.x(), camera.y(), camera.z()};
        double[] rayDir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (rayDir == null) {
            return false;
        }
        double[] center = SelectionGizmoMath.boxCenter(box);
        double angle = TransformGizmoMath.intersectHorizontalAngle(rayOrigin, rayDir, center);
        if (!Double.isFinite(angle)) {
            return false;
        }
        draggingRotateRing = true;
        draggingCenter = false;
        draggingGizmo = false;
        dragHandleKind = ActiveHandle.CENTER;
        dragInitialBox = box;
        dragPreviewBox = box;
        dragOrigin = center;
        dragStartAngle = angle;
        hoveredBlock = null;
        return true;
    }

    private boolean tryBeginGizmoDrag(
            Minecraft client, double mouseX, double mouseY, SelectionGizmoMath.Axis axis) {
        BlockBox box = liveDisplayBox();
        if (box == null) {
            return false;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] ray = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (ray == null) {
            return false;
        }
        double[] origin = SelectionGizmoMath.cornerWorldPos(box, activeCorner);
        double[] axisDir = SelectionGizmoMath.axisDirection(activeCorner, axis);
        double startT = SelectionGizmoMath.closestAxisParameter(
                camera.x(), camera.y(), camera.z(),
                ray[0], ray[1], ray[2],
                origin[0], origin[1], origin[2],
                axisDir[0], axisDir[1], axisDir[2]);
        if (!Double.isFinite(startT)) {
            return false;
        }
        draggingGizmo = true;
        draggingCenter = false;
        draggingRotateRing = false;
        dragHandleKind = ActiveHandle.CORNER;
        dragAxis = axis;
        dragCorner = activeCorner;
        dragInitialBox = box;
        dragPreviewBox = box;
        dragStartT = startT;
        dragOrigin = origin;
        dragDir = axisDir;
        hoveredBlock = null;
        return true;
    }

    private void updateGizmoDrag(Minecraft client, double mouseX, double mouseY) {
        if (!isDraggingGizmo() || dragInitialBox == null || dragOrigin == null) {
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] rayOrigin = {camera.x(), camera.y(), camera.z()};
        double[] ray = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (ray == null) {
            return;
        }
        if (draggingCorner) {
            double[] hit = TransformGizmoMath.intersectViewPlane(
                    rayOrigin, ray, dragOrigin, dragPlaneNormal);
            if (hit != null) {
                int dx = clampCoarseDelta((int) Math.round(hit[0] - dragStartHit[0]));
                int dy = clampCoarseDelta((int) Math.round(hit[1] - dragStartHit[1]));
                int dz = clampCoarseDelta((int) Math.round(hit[2] - dragStartHit[2]));
                BlockBox candidate = SelectionGizmoMath.resizeCornerFree(
                        dragInitialBox, dragCorner, dx, dy, dz);
                if (SelectionLimits.DEFAULT.accepts(candidate)) {
                    dragPreviewBox = candidate;
                }
            }
            return;
        }
        if (draggingCenter) {
            double[] hit = TransformGizmoMath.intersectViewPlane(
                    rayOrigin, ray, dragOrigin, dragPlaneNormal);
            if (hit != null) {
                int dx = clampCoarseDelta((int) Math.round(hit[0] - dragStartHit[0]));
                int dy = clampCoarseDelta((int) Math.round(hit[1] - dragStartHit[1]));
                int dz = clampCoarseDelta((int) Math.round(hit[2] - dragStartHit[2]));
                BlockBox candidate = dragInitialBox.translate(dx, dy, dz);
                if (SelectionLimits.DEFAULT.accepts(candidate)) {
                    dragPreviewBox = candidate;
                }
            }
            return;
        }
        if (draggingRotateRing) {
            double angle = TransformGizmoMath.intersectHorizontalAngle(rayOrigin, ray, dragOrigin);
            if (Double.isFinite(angle)) {
                int turns = TransformGizmoMath.snapQuarterTurns(angle - dragStartAngle);
                BlockBox candidate = Math.floorMod(turns, 2) == 1
                        ? SelectionGizmoMath.rotateBox90(dragInitialBox)
                        : dragInitialBox;
                if (SelectionLimits.DEFAULT.accepts(candidate)) {
                    dragPreviewBox = candidate;
                }
            }
            return;
        }
        if (dragDir == null) {
            return;
        }
        double t = SelectionGizmoMath.closestAxisParameter(
                camera.x(), camera.y(), camera.z(),
                ray[0], ray[1], ray[2],
                dragOrigin[0], dragOrigin[1], dragOrigin[2],
                dragDir[0], dragDir[1], dragDir[2]);
        if (!Double.isFinite(t)) {
            return;
        }
        int deltaBlocks = (int) Math.round(t - dragStartT);
        BlockBox candidate = dragHandleKind == ActiveHandle.CENTER
                ? dragInitialBox.translate(
                        dragAxis.dx() * deltaBlocks,
                        dragAxis.dy() * deltaBlocks,
                        dragAxis.dz() * deltaBlocks)
                : SelectionGizmoMath.resizeCorner(dragInitialBox, dragCorner, dragAxis, deltaBlocks);
        if (SelectionLimits.DEFAULT.accepts(candidate)) {
            dragPreviewBox = candidate;
        }
    }

    private void commitGizmoDrag() {
        BlockBox finalBox = dragPreviewBox;
        BlockBox initial = dragInitialBox;
        cancelGizmoDrag();
        if (finalBox != null && !finalBox.equals(initial)) {
            submitUpdatedBox(finalBox);
        }
    }

    private void submitUpdatedBox(BlockBox targetBox) {
        awaitingSecondCorner = false;
        pendingSubmittedBox = targetBox;
        submittedBaselineState = ClientSelectionState.current();
        pendingSubmittedAtNanos = System.nanoTime();
        ClientHistoryManager.markNextSelectionFromGizmo();
        EditorClientNetwork.sendSelectionBox(targetBox);
    }

    private static int clampCoarseDelta(int delta) {
        return Math.max(-128, Math.min(128, delta));
    }

    private void clearStalePendingSubmission() {
        if (pendingSubmittedBox == null) {
            return;
        }
        if (ClientSelectionState.current() != submittedBaselineState
                || System.nanoTime() - pendingSubmittedAtNanos >= PENDING_BOX_TIMEOUT_NANOS) {
            clearPendingSubmission();
        }
    }

    private void clearPendingSubmission() {
        pendingSubmittedBox = null;
        submittedBaselineState = null;
        pendingSubmittedAtNanos = 0L;
    }

    private void cancelGizmoDrag() {
        draggingGizmo = false;
        draggingCenter = false;
        draggingCorner = false;
        draggingRotateRing = false;
        dragAxis = null;
        dragCorner = null;
        dragInitialBox = null;
        dragPreviewBox = null;
        dragOrigin = null;
        dragDir = null;
        dragPlaneNormal = null;
        dragStartHit = null;
    }

    private static BlockBox currentServerBox() {
        SelectionStatePayload s = ClientSelectionState.current();
        if (!s.present()) {
            return null;
        }
        return new BlockBox(s.minX(), s.minY(), s.minZ(), s.maxX(), s.maxY(), s.maxZ());
    }

    private static boolean isInsideImage(Minecraft client, double mouseX, double mouseY) {
        return EditorViewport.isActive()
                && EditorViewport.presentation(client.getWindow(), EditorViewport.viewportRect())
                        .rect()
                        .contains(mouseX, mouseY);
    }

    private static double clampAirDistance(double distance) {
        return Math.max(AIR_MIN_DISTANCE, Math.min(AIR_MAX_DISTANCE, distance));
    }

    private static double distance(double ax, double ay, double az, double bx, double by, double bz) {
        double dx = bx - ax;
        double dy = by - ay;
        double dz = bz - az;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
