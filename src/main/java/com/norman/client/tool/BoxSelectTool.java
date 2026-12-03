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
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;

/**
 * Box selection tool:
 * <ul>
 *   <li>Left-click places corner 1 / corner 2 (3rd click restarts), either snapped to solid blocks
 *       or in floating air-block mode (engaged via {@code Ctrl + Scroll} or {@code X}).</li>
 *   <li>Active selection boxes render Axiom-style 3-axis arrows on an adjustable corner; dragging
 *       any arrow resizes the box smoothly along that axis, and clicking the opposite corner cube
 *       switches the active corner.</li>
 * </ul>
 */
public final class BoxSelectTool implements EditorTool {

    private static final double AIR_MIN_DISTANCE = 2.0;
    private static final double AIR_MAX_DISTANCE = ViewportPicking.REACH_BLOCKS;
    private static final double AIR_DEFAULT_DISTANCE = 14.0;
    private static final double GIZMO_PICK_RATIO = 0.14;
    private static final long PENDING_BOX_TIMEOUT_NANOS = 1_500_000_000L;

    private BlockPos hoveredBlock;
    private boolean airTargetMode;
    private double airTargetDistance = AIR_DEFAULT_DISTANCE;

    private SelectionGizmoMath.Corner activeCorner = SelectionGizmoMath.Corner.MAX;
    private SelectionGizmoMath.Axis hoveredAxis;
    private SelectionGizmoMath.Corner hoveredHandleCorner;

    private boolean draggingGizmo;
    private SelectionGizmoMath.Axis dragAxis;
    private SelectionGizmoMath.Corner dragCorner;
    private BlockBox dragInitialBox;
    private BlockBox dragPreviewBox;
    private double dragStartT;
    private double[] dragOrigin;
    private double[] dragDir;

    private BlockBox pendingSubmittedBox;
    private SelectionStatePayload submittedBaselineState;
    private long pendingSubmittedAtNanos;

    private boolean selectionLocked;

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

    /** Corner currently displaying the Red/Green/Blue adjustment arrows. */
    public SelectionGizmoMath.Corner activeCorner() {
        return activeCorner;
    }

    /** Currently hovered axis arrow on {@link #activeCorner()}, or {@code null}. */
    public SelectionGizmoMath.Axis hoveredAxis() {
        return hoveredAxis;
    }

    /** Opposite corner handle currently hovered by the cursor, or {@code null}. */
    public SelectionGizmoMath.Corner hoveredHandleCorner() {
        return hoveredHandleCorner;
    }

    /** True while dragging a corner axis arrow. */
    public boolean isDraggingGizmo() {
        return draggingGizmo;
    }

    /** Axis currently being dragged, or {@code null}. */
    public SelectionGizmoMath.Axis dragAxis() {
        return dragAxis;
    }

    /** Box to render and inspect right now (live drag preview or awaiting server ack, else server state). */
    public BlockBox liveDisplayBox() {
        if (draggingGizmo && dragPreviewBox != null) {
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
        return draggingGizmo || pendingSubmittedBox != null;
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
        if (draggingGizmo) {
            commitGizmoDrag();
        }
        if (isSelectionLocked()) {
            selectionLocked = false;
            return;
        }
        if (liveDisplayBox() != null) {
            selectionLocked = true;
            hoveredAxis = null;
            hoveredHandleCorner = null;
            hoveredBlock = null;
        }
    }

    /** Cancels any active selection on both client and server (hotkey: Delete/Backspace). */
    public void clearSelection() {
        cancelGizmoDrag();
        clearPendingSubmission();
        selectionLocked = false;
        hoveredAxis = null;
        hoveredHandleCorner = null;
        hoveredBlock = null;
        ClientSelectionState.reset();
        EditorClientNetwork.clearSelection();
    }

    /** Cancels transient drag/lock states when an authoritative history replay overrides the box. */
    public void cancelTransientForReplay() {
        cancelGizmoDrag();
        clearPendingSubmission();
        selectionLocked = false;
        hoveredAxis = null;
        hoveredHandleCorner = null;
    }

    /** Full cleanup when closing the editor session or disconnecting. */
    public void resetSessionState() {
        onDeactivate();
        clearPendingSubmission();
        selectionLocked = false;
    }

    @Override
    public boolean onMouseWheel(Minecraft client, double mouseX, double mouseY, double deltaY) {
        var window = client.getWindow();
        boolean ctrlDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
        if (!ctrlDown) {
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
        if (draggingGizmo) {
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
            return true;
        }
        updateGizmoHover(client, mouseX, mouseY);
        if (hoveredAxis != null) {
            if (tryBeginGizmoDrag(client, mouseX, mouseY, hoveredAxis)) {
                return true;
            }
        }
        if (hoveredHandleCorner != null) {
            activeCorner = hoveredHandleCorner;
            hoveredHandleCorner = null;
            hoveredBlock = null;
            return true;
        }
        BlockPos hit = pickTarget(client, mouseX, mouseY);
        hoveredBlock = hit;
        if (hit != null) {
            clearPendingSubmission();
            EditorClientNetwork.sendSelectionCorner(hit);
        }
        return true;
    }

    @Override
    public boolean onLeftUp(Minecraft client, double mouseX, double mouseY) {
        if (draggingGizmo) {
            commitGizmoDrag();
        }
        return true;
    }

    @Override
    public void onFrameUpdate(Minecraft client, double mouseX, double mouseY, boolean leftButtonDown) {
        if (draggingGizmo) {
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
        cancelGizmoDrag();
        hoveredBlock = null;
        hoveredAxis = null;
        hoveredHandleCorner = null;
        airTargetMode = false;
    }

    private void updateHover(Minecraft client, double mouseX, double mouseY) {
        if (isSelectionLocked()) {
            hoveredAxis = null;
            hoveredHandleCorner = null;
            hoveredBlock = null;
            return;
        }
        updateGizmoHover(client, mouseX, mouseY);
        if (hoveredAxis != null || hoveredHandleCorner != null) {
            hoveredBlock = null;
        } else {
            hoveredBlock = pickTarget(client, mouseX, mouseY);
        }
    }

    private BlockPos pickTarget(Minecraft client, double mouseX, double mouseY) {
        return airTargetMode
                ? ViewportPicking.pickAirBlock(client, mouseX, mouseY, airTargetDistance)
                : ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
    }

    private void updateGizmoHover(Minecraft client, double mouseX, double mouseY) {
        hoveredAxis = null;
        hoveredHandleCorner = null;
        BlockBox box = liveDisplayBox();
        if (box == null || !isInsideImage(client, mouseX, mouseY)) {
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] dir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (dir == null) {
            return;
        }
        double[] p0 = SelectionGizmoMath.cornerWorldPos(box, activeCorner);
        double camDist = distance(camera.x(), camera.y(), camera.z(), p0[0], p0[1], p0[2]);
        double arrowLen = SelectionGizmoMath.arrowLength(camDist);
        double threshold = arrowLen * GIZMO_PICK_RATIO;

        double bestDist = threshold;
        for (SelectionGizmoMath.Axis axis : SelectionGizmoMath.Axis.values()) {
            double[] u = SelectionGizmoMath.axisDirection(activeCorner, axis);
            double dist = SelectionGizmoMath.raySegmentDistance(
                    camera.x(), camera.y(), camera.z(),
                    dir[0], dir[1], dir[2],
                    p0[0], p0[1], p0[2],
                    p0[0] + u[0] * arrowLen, p0[1] + u[1] * arrowLen, p0[2] + u[2] * arrowLen);
            if (dist <= bestDist) {
                bestDist = dist;
                hoveredAxis = axis;
            }
        }
        if (hoveredAxis != null) {
            return;
        }

        SelectionGizmoMath.Corner opp = activeCorner.opposite();
        double[] q = SelectionGizmoMath.cornerWorldPos(box, opp);
        double oppDist = distance(camera.x(), camera.y(), camera.z(), q[0], q[1], q[2]);
        double oppThreshold = SelectionGizmoMath.arrowLength(oppDist) * GIZMO_PICK_RATIO;
        double rayDist = SelectionGizmoMath.rayPointDistance(
                camera.x(), camera.y(), camera.z(),
                dir[0], dir[1], dir[2],
                q[0], q[1], q[2]);
        if (rayDist <= oppThreshold) {
            hoveredHandleCorner = opp;
        }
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
        if (!draggingGizmo || dragInitialBox == null || dragOrigin == null || dragDir == null) {
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] ray = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (ray == null) {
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
        BlockBox candidate = SelectionGizmoMath.resizeCorner(dragInitialBox, dragCorner, dragAxis, deltaBlocks);
        if (SelectionLimits.DEFAULT.accepts(candidate)) {
            dragPreviewBox = candidate;
        }
    }

    private void commitGizmoDrag() {
        BlockBox finalBox = dragPreviewBox;
        BlockBox initial = dragInitialBox;
        cancelGizmoDrag();
        if (finalBox != null && !finalBox.equals(initial)) {
            pendingSubmittedBox = finalBox;
            submittedBaselineState = ClientSelectionState.current();
            pendingSubmittedAtNanos = System.nanoTime();
            ClientHistoryManager.markNextSelectionFromGizmo();
            EditorClientNetwork.sendSelectionBox(finalBox);
        }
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
        dragAxis = null;
        dragCorner = null;
        dragInitialBox = null;
        dragPreviewBox = null;
        dragOrigin = null;
        dragDir = null;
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
