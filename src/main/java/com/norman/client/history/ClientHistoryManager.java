package com.norman.client.history;

import com.norman.client.EditorClientNetwork;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTools;
import com.norman.client.viewport.EditorCameraController;
import com.norman.openworldeditor.engine.core.history.EditorHistoryTimeline;
import com.norman.openworldeditor.engine.core.history.HistoryEntryKind;
import com.norman.openworldeditor.engine.core.placement.PipePathPlanner;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.network.protocol.BlockEditResultPayload;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Client-side unified history coordinator covering block 2PC transactions, selection edits, and
 * camera moves/rotations. Supports {@code Ctrl+Z}/{@code Ctrl+Y} as well as direct timeline jumps.
 */
public final class ClientHistoryManager {

    private static final int MAX_ENTRIES = 64;
    private static final long MAX_BYTES = 64L * 1024L * 1024L;
    private static final long SERVER_BUSY_TIMEOUT_NANOS = 15_000_000_000L;

    private static final EditorHistoryTimeline<ClientHistoryEntry> TIMELINE =
            new EditorHistoryTimeline<>(MAX_ENTRIES, MAX_BYTES, ClientHistoryEntry::approxBytes);

    private static int version;
    private static boolean serverBusy;
    private static long serverBusySinceNanos;
    private static boolean suppressRecording;

    private static BlockBox lastRecordedBox;
    private static boolean expectSelectionBoxNext;

    private static boolean pendingPipeEdit;
    private static BlockPos pendingPipePrevNode;
    private static final Map<Long, Long> PIPE_UNDO_ANCHORS = new HashMap<>();

    private ClientHistoryManager() {
    }

    /** Monotonic change counter used by {@code CameraView} to avoid unnecessary UI rebuilds. */
    public static int version() {
        return version;
    }

    public static boolean isServerBusy() {
        if (serverBusy && System.nanoTime() - serverBusySinceNanos >= SERVER_BUSY_TIMEOUT_NANOS) {
            serverBusy = false;
        }
        return serverBusy;
    }

    public static void markServerRequestStarted() {
        serverBusy = true;
        serverBusySinceNanos = System.nanoTime();
        version++;
    }

    public static boolean canUndo() {
        if (ClientBlueprintPreview.canRevertToCoarse()) {
            return true;
        }
        if (ClientBlueprintPreview.isCoarseStage()) {
            return false;
        }
        return !isServerBusy() && TIMELINE.canUndo();
    }

    public static boolean canRedo() {
        if (ClientBlueprintPreview.isPreviewActive()) {
            return false;
        }
        return !isServerBusy() && TIMELINE.canRedo();
    }

    public static int currentIndex() {
        return TIMELINE.currentIndex();
    }

    public static int size() {
        return TIMELINE.size();
    }

    public static long totalBytes() {
        return TIMELINE.totalBytes();
    }

    public static List<ClientHistoryEntry> entries() {
        return TIMELINE.entries();
    }

    /** Flags that the next box update came from a corner gizmo drag (so 1x1x1 shrink still records). */
    public static void markNextSelectionFromGizmo() {
        expectSelectionBoxNext = true;
    }

    /** Records the anchor node to revert to if the upcoming pipe-route transaction is undone. */
    public static void markNextBlockEditPipeNode(BlockPos previousNode) {
        pendingPipeEdit = true;
        pendingPipePrevNode = previousNode;
    }

    /** Records a block edit result sent back from the server 2PC engine. */
    public static void onBlockEditResult(Minecraft client, BlockEditResultPayload payload) {
        serverBusy = false;
        boolean wasPipeEdit = pendingPipeEdit;
        BlockPos pipePrev = pendingPipePrevNode;
        pendingPipeEdit = false;
        pendingPipePrevNode = null;
        if (!payload.success()) {
            if (client.player != null && !payload.message().isEmpty()) {
                client.player.sendOverlayMessage(Component.literal(payload.message()));
            }
            version++;
            return;
        }
        if (!payload.isReplay() && payload.txId() > 0L) {
            if (wasPipeEdit) {
                PIPE_UNDO_ANCHORS.put(payload.txId(), pipePrev == null ? Long.MIN_VALUE : pipePrev.asLong());
            }
            TIMELINE.record(ClientHistoryEntry.blockEdit(
                    payload.txId(), payload.message(), payload.approxBytes()));
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal(
                        payload.message() + "（已修改 " + payload.affectedBlocks() + " 格）"));
            }
        }
        version++;
    }

    /** Records completed selection box changes & clears pushed by the server. */
    public static void onSelectionStatePacket(SelectionStatePayload payload) {
        BlockBox incoming = payload.present()
                ? new BlockBox(
                        payload.minX(), payload.minY(), payload.minZ(),
                        payload.maxX(), payload.maxY(), payload.maxZ())
                : null;
        if (suppressRecording) {
            lastRecordedBox = incoming;
            expectSelectionBoxNext = false;
            return;
        }
        if (incoming == null) {
            expectSelectionBoxNext = false;
            if (lastRecordedBox != null && payload.note().isEmpty()) {
                TIMELINE.record(ClientHistoryEntry.selectionChange("取消选区", lastRecordedBox, null));
                lastRecordedBox = null;
                version++;
            } else if (!payload.note().isEmpty()) {
                lastRecordedBox = null;
            }
            return;
        }
        if (incoming.volume() == 1L && !expectSelectionBoxNext) {
            // Single pending corner click: wait until the opposite corner completes the box.
            return;
        }
        expectSelectionBoxNext = false;
        if (!Objects.equals(incoming, lastRecordedBox)) {
            String label = String.format("选区 %d×%d×%d",
                    incoming.sizeX(), incoming.sizeY(), incoming.sizeZ());
            TIMELINE.record(ClientHistoryEntry.selectionChange(label, lastRecordedBox, incoming));
            lastRecordedBox = incoming;
            version++;
        }
    }

    /** Records a camera transition when distance or viewing direction changed noticeably. */
    public static void recordCameraChange(
            ClientHistoryEntry.CameraPose beforePose,
            ClientHistoryEntry.CameraPose afterPose,
            String label) {
        if (suppressRecording || beforePose == null || afterPose == null) {
            return;
        }
        boolean meaningful = beforePose.viewMode() != afterPose.viewMode()
                || beforePose.distanceTo(afterPose) >= 1.0
                || beforePose.angleDiffTo(afterPose) >= 3.0;
        if (!meaningful) {
            return;
        }
        TIMELINE.record(ClientHistoryEntry.cameraMove(label, beforePose, afterPose));
        version++;
    }

    /** Records a pipe-route axis priority swap so {@code Ctrl+Z}/{@code Ctrl+Y} can replay it. */
    public static void recordPipeOrderChange(
            PipePathPlanner.BendOrder beforeOrder,
            PipePathPlanner.BendOrder afterOrder,
            String label) {
        if (suppressRecording || beforeOrder == null || afterOrder == null || beforeOrder == afterOrder) {
            return;
        }
        TIMELINE.record(ClientHistoryEntry.pipeOrderChange(label, beforeOrder, afterOrder));
        version++;
    }

    /** Steps one entry backward (`Ctrl+Z`), or reverts fine-tune placement back to coarse mode. */
    public static void undo(Minecraft client) {
        if (ClientBlueprintPreview.canRevertToCoarse()) {
            ClientBlueprintPreview.revertToCoarse(client);
            return;
        }
        if (ClientBlueprintPreview.isCoarseStage() || !canUndo()) {
            return;
        }
        jumpTo(client, TIMELINE.currentIndex() - 1);
    }

    /** Steps one entry forward (`Ctrl+Y` / `Ctrl+Shift+Z`). */
    public static void redo(Minecraft client) {
        if (ClientBlueprintPreview.isPreviewActive() || !canRedo()) {
            return;
        }
        jumpTo(client, TIMELINE.currentIndex() + 1);
    }

    /** Jumps directly to any timeline index (or {@code -1} for initial state). */
    public static void jumpTo(Minecraft client, int targetIndex) {
        if (isServerBusy()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            }
            return;
        }
        if (targetIndex < -1 || targetIndex >= TIMELINE.size()) {
            return;
        }
        var plan = TIMELINE.planJumpTo(targetIndex);
        if (plan.isEmpty()) {
            return;
        }

        List<Long> blockTxIds = new ArrayList<>();
        ClientHistoryEntry.CameraPose targetPose = null;
        boolean hasSelectionChange = false;
        BlockBox targetBox = null;
        PipePathPlanner.BendOrder targetBendOrder = null;

        for (ClientHistoryEntry step : plan.steps()) {
            switch (step.kind()) {
                case BLOCK -> {
                    if (step.serverTxId() > 0L) {
                        blockTxIds.add(step.serverTxId());
                    }
                }
                case CAMERA -> targetPose = plan.undo() ? step.beforePose() : step.afterPose();
                case SELECTION -> {
                    hasSelectionChange = true;
                    targetBox = plan.undo() ? step.beforeBox() : step.afterBox();
                }
                case PIPE_ORDER -> targetBendOrder = plan.undo() ? step.beforeBendOrder() : step.afterBendOrder();
            }
        }

        suppressRecording = true;
        try {
            if (targetPose != null) {
                EditorCameraController.restorePose(targetPose);
            }
            if (hasSelectionChange) {
                applySelectionReplay(targetBox);
            }
            if (targetBendOrder != null) {
                EditorTools.PIPE_ROUTE.applyBendOrderForReplay(targetBendOrder);
            }
        } finally {
            suppressRecording = false;
        }

        TIMELINE.commitCursor(plan.targetIndex());
        version++;

        if (!blockTxIds.isEmpty()) {
            if (plan.undo()) {
                for (long id : blockTxIds) {
                    Long revertPacked = PIPE_UNDO_ANCHORS.get(id);
                    if (revertPacked != null) {
                        EditorTools.PIPE_ROUTE.onSegmentUndone(
                                revertPacked == Long.MIN_VALUE ? null : BlockPos.of(revertPacked));
                    }
                }
            }
            long[] ids = new long[blockTxIds.size()];
            for (int i = 0; i < blockTxIds.size(); i++) {
                ids[i] = blockTxIds.get(i);
            }
            markServerRequestStarted();
            EditorClientNetwork.sendHistoryReplay(plan.undo(), ids);
        }
    }

    private static void applySelectionReplay(BlockBox targetBox) {
        lastRecordedBox = targetBox;
        EditorTools.BOX_SELECT.cancelTransientForReplay();
        if (targetBox == null) {
            ClientSelectionState.reset();
            EditorClientNetwork.clearSelection();
        } else {
            ClientSelectionState.apply(SelectionStatePayload.of(
                    targetBox.minX(), targetBox.minY(), targetBox.minZ(),
                    targetBox.maxX(), targetBox.maxY(), targetBox.maxZ()));
            EditorClientNetwork.sendSelectionBox(targetBox);
        }
    }

    /** Clears client history state when opening/closing the editor or disconnecting. */
    public static void reset() {
        TIMELINE.clear();
        serverBusy = false;
        serverBusySinceNanos = 0L;
        suppressRecording = false;
        lastRecordedBox = null;
        expectSelectionBoxNext = false;
        pendingPipeEdit = false;
        pendingPipePrevNode = null;
        PIPE_UNDO_ANCHORS.clear();
        version++;
    }
}
