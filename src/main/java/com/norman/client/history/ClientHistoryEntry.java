package com.norman.client.history;

import com.norman.client.viewport.EditorCameraController;
import com.norman.openworldeditor.engine.core.history.HistoryEntryKind;
import com.norman.openworldeditor.engine.core.placement.PipePathPlanner;
import com.norman.openworldeditor.engine.core.selection.BlockBox;

import java.util.Objects;

/**
 * Immutable entry in the unified client history timeline covering block transactions, selection
 * box changes, camera pose transitions, and pipe-route axis priority swaps.
 */
public record ClientHistoryEntry(
        HistoryEntryKind kind,
        String label,
        long approxBytes,
        long serverTxId,
        BlockBox beforeBox,
        BlockBox afterBox,
        CameraPose beforePose,
        CameraPose afterPose,
        PipePathPlanner.BendOrder beforeBendOrder,
        PipePathPlanner.BendOrder afterBendOrder) {

    public ClientHistoryEntry {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(label, "label");
    }

    /** Snapshot of the free editor camera position, angles, and view-cube mode. */
    public record CameraPose(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            EditorCameraController.ViewMode viewMode) {

        public double distanceTo(CameraPose other) {
            double dx = other.x - x;
            double dy = other.y - y;
            double dz = other.z - z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        public double angleDiffTo(CameraPose other) {
            double dyaw = Math.abs((((other.yaw - yaw) % 360.0) + 540.0) % 360.0 - 180.0);
            double dpitch = Math.abs(other.pitch - pitch);
            return Math.max(dyaw, dpitch);
        }
    }

    public static ClientHistoryEntry blockEdit(long txId, String label, long approxBytes) {
        return new ClientHistoryEntry(HistoryEntryKind.BLOCK, label, approxBytes, txId, null, null, null, null, null, null);
    }

    public static ClientHistoryEntry selectionChange(String label, BlockBox beforeBox, BlockBox afterBox) {
        return new ClientHistoryEntry(HistoryEntryKind.SELECTION, label, 64L, 0L, beforeBox, afterBox, null, null, null, null);
    }

    public static ClientHistoryEntry cameraMove(String label, CameraPose beforePose, CameraPose afterPose) {
        return new ClientHistoryEntry(HistoryEntryKind.CAMERA, label, 96L, 0L, null, null, beforePose, afterPose, null, null);
    }

    public static ClientHistoryEntry pipeOrderChange(
            String label, PipePathPlanner.BendOrder beforeOrder, PipePathPlanner.BendOrder afterOrder) {
        return new ClientHistoryEntry(HistoryEntryKind.PIPE_ORDER, label, 64L, 0L, null, null, null, null, beforeOrder, afterOrder);
    }
}
