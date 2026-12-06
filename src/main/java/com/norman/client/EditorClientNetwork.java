package com.norman.client;

import com.norman.client.history.ClientHistoryManager;
import com.norman.client.ui.mc26.EditorSession;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientTelemetryManager;
import com.norman.client.tool.EditorTools;
import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.MirrorAxis;
import com.norman.openworldeditor.engine.core.volume.Rotation90;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import com.norman.openworldeditor.network.NeoForgeNetwork;
import com.norman.openworldeditor.network.protocol.ClearSelectionPayload;
import com.norman.openworldeditor.network.protocol.ClipboardCapturePayload;
import com.norman.openworldeditor.network.protocol.ClipboardSyncPayload;
import com.norman.openworldeditor.network.protocol.EditorInventoryActionPayload;
import com.norman.openworldeditor.network.protocol.EditorProtocol;
import com.norman.openworldeditor.network.protocol.EnterEditorPayload;
import com.norman.openworldeditor.network.protocol.ExitEditorPayload;
import com.norman.openworldeditor.network.protocol.FillSelectionPayload;
import com.norman.openworldeditor.network.protocol.HistoryReplayPayload;
import com.norman.openworldeditor.network.protocol.OpenMachineGuiPayload;
import com.norman.openworldeditor.network.protocol.PasteClipboardPayload;
import com.norman.openworldeditor.network.protocol.PlaceBlueprintStrokePayload;
import com.norman.openworldeditor.network.protocol.PlaceBlocksPayload;
import com.norman.openworldeditor.network.protocol.PlaceRoutePayload;
import com.norman.openworldeditor.network.protocol.PlanarizePayload;
import com.norman.openworldeditor.network.protocol.ResumeEditorAfterGuiPayload;
import com.norman.openworldeditor.network.protocol.SelectionBoxPayload;
import com.norman.openworldeditor.network.protocol.SelectionCornerPayload;
import com.norman.openworldeditor.network.protocol.SubscribeTelemetryPayload;
import com.norman.openworldeditor.network.protocol.UpdateDatumPayload;
import com.norman.openworldeditor.network.protocol.UploadBlueprintPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client-side network bridge for editor protocol v7.
 */
public final class EditorClientNetwork {

    private static final AtomicInteger NEXT_UPLOAD_ID = new AtomicInteger(1);

    private EditorClientNetwork() {
    }

    /** Connects common network listeners to the client-side session and history subsystems. */
    public static void register() {
        NeoForgeNetwork.setClientEditorStateListener(
                payload -> EditorSession.onServerState(Minecraft.getInstance(), payload));
        NeoForgeNetwork.setClientSelectionStateListener(payload -> {
            EditorTools.BOX_SELECT.onServerSelectionState(payload);
            ClientHistoryManager.onSelectionStatePacket(payload);
        });
        NeoForgeNetwork.setClientBlockEditListener(
                payload -> ClientHistoryManager.onBlockEditResult(Minecraft.getInstance(), payload));
        NeoForgeNetwork.setClientClipboardSyncListener(
                payload -> ClientBlueprintPreview.onClipboardSyncChunk(Minecraft.getInstance(), payload));
        NeoForgeNetwork.setClientDatumStateListener(
                payload -> EditorTools.FOUNDATION.applyServerDatumState(Minecraft.getInstance(), payload));
        NeoForgeNetwork.setClientMachineTelemetryListener(
                payload -> ClientTelemetryManager.onServerTelemetry(Minecraft.getInstance(), payload));
    }

    /** Sends an enter-editor handshake carrying {@link EditorProtocol#VERSION}. */
    public static void requestEnter() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new EnterEditorPayload(EditorProtocol.VERSION));
    }

    /** Notifies the server that this client is leaving editor mode. */
    public static void sendExit() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(ExitEditorPayload.INSTANCE);
    }

    /** Offers a picked block coordinate as the next selection corner. */
    public static void sendSelectionCorner(BlockPos pos) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new SelectionCornerPayload(pos.getX(), pos.getY(), pos.getZ()));
    }

    /** Submits an updated inclusive selection box from corner gizmo adjustments or replay. */
    public static void sendSelectionBox(BlockBox box) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new SelectionBoxPayload(
                box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ()));
    }

    /** Clears the server-side selection state. */
    public static void clearSelection() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(ClearSelectionPayload.INSTANCE);
    }

    /** Requests a 2PC fill of the server-side active selection with {@code stateId}. */
    public static void sendFillSelection(BlockStateId stateId) {
        sendFillSelection(stateId, null);
    }

    /** Requests a 2PC fill of the server-side active selection with optional encoded compat NBT. */
    public static void sendFillSelection(BlockStateId stateId, byte[] compatData) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new FillSelectionPayload(stateId, compatData));
    }

    /** Requests a 2PC datum-plane foundation planarize transaction on the server. */
    public static void sendPlanarize(BlockBox region, BlockStateId foundationState, PlanarizeOptions options) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new PlanarizePayload(
                region.minX(), region.minY(), region.minZ(),
                region.maxX(), region.maxY(), region.maxZ(),
                foundationState,
                options.datumY(),
                options.fillMode(),
                options.pillarSpacing(),
                options.clearAbove(),
                options.fillBelow(),
                options.protectStructures(),
                options.stopAtSolidGround()));
    }

    /** Requests replay of committed block transactions on the server (undo or redo). */
    public static void sendHistoryReplay(boolean undo, long[] txIds) {
        if (Minecraft.getInstance().getConnection() == null || txIds.length == 0) {
            return;
        }
        ClientPacketDistributor.sendToServer(new HistoryReplayPayload(undo, txIds));
    }

    /** Requests clipboard capture (copy / cut / move) from the active server selection. */
    public static void sendClipboardCapture(ClipboardCapturePayload.Mode mode, boolean smartCopy) {
        sendClipboardCapture(mode, smartCopy, new long[0]);
    }

    /** Requests clipboard capture from either rectangular selection or sparse irregular positions. */
    public static void sendClipboardCapture(
            ClipboardCapturePayload.Mode mode, boolean smartCopy, long[] sparsePositions) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new ClipboardCapturePayload(mode, smartCopy, sparsePositions));
    }

    /** Requests a transformed 2PC paste or atomic move from the active server clipboard. */
    public static void sendPasteClipboard(
            int destX,
            int destY,
            int destZ,
            MirrorAxis mirror,
            Rotation90 rotation,
            boolean pasteAir,
            boolean keepExisting,
            boolean smartCopy,
            boolean moveFromSource,
            boolean selectAfter) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new PasteClipboardPayload(
                destX, destY, destZ, mirror, rotation,
                pasteAir, keepExisting, smartCopy, moveFromSource, selectAfter));
    }

    /** Uploads serialized {@code .indbp} bytes in chunks so the server holds the loaded blueprint. */
    public static void uploadBlueprint(String name, byte[] bytes) {
        uploadBlueprint(name, bytes, false);
    }

    /** Uploads serialized {@code .indbp} bytes to either the clipboard or placement blueprint slot. */
    public static void uploadBlueprint(String name, byte[] bytes, boolean placementSlot) {
        if (Minecraft.getInstance().getConnection() == null || bytes == null || bytes.length == 0) {
            return;
        }
        int transferId = NEXT_UPLOAD_ID.getAndIncrement();
        int maxChunk = ClipboardSyncPayload.MAX_CHUNK_BYTES;
        int chunkCount = Math.max(1, (bytes.length + maxChunk - 1) / maxChunk);
        for (int i = 0; i < chunkCount; i++) {
            int from = i * maxChunk;
            int to = Math.min(bytes.length, from + maxChunk);
            byte[] slice = Arrays.copyOfRange(bytes, from, to);
            ClientPacketDistributor.sendToServer(new UploadBlueprintPayload(
                    transferId, i, chunkCount, name, slice, placementSlot));
        }
    }

    /** Sends a sparse block placement batch (placement brush or pipe route segment). */
    public static void sendPlaceBlocks(
            BlockStateId stateId,
            byte[] compatData,
            long[] packedPositions,
            boolean forcePlace,
            String summary) {
        if (Minecraft.getInstance().getConnection() == null || packedPositions == null || packedPositions.length == 0) {
            return;
        }
        ClientPacketDistributor.sendToServer(new PlaceBlocksPayload(
                stateId, compatData, packedPositions, forcePlace, summary));
    }

    /** Sends an oriented multi-state route placement batch (directional conveyors/belts). */
    public static void sendPlaceRoute(
            java.util.List<BlockStateId> palette,
            int[] stateIndices,
            byte[] compatData,
            long[] packedPositions,
            boolean forcePlace,
            String summary) {
        if (Minecraft.getInstance().getConnection() == null
                || palette == null || palette.isEmpty()
                || packedPositions == null || packedPositions.length == 0) {
            return;
        }
        ClientPacketDistributor.sendToServer(new PlaceRoutePayload(
                palette, stateIndices, compatData, packedPositions, forcePlace, summary));
    }

    /** Sends a multi-stamp blueprint brush stroke. */
    public static void sendPlaceBlueprintStroke(
            long[] packedOrigins,
            MirrorAxis mirror,
            Rotation90 rotation,
            boolean protectBlueprintAir,
            boolean forcePlace,
            boolean smartCopy,
            boolean usePlacementSlot) {
        if (Minecraft.getInstance().getConnection() == null || packedOrigins == null || packedOrigins.length == 0) {
            return;
        }
        ClientPacketDistributor.sendToServer(new PlaceBlueprintStrokePayload(
                packedOrigins, mirror, rotation, protectBlueprintAir, forcePlace, smartCopy, usePlacementSlot));
    }

    /** Sends updated save-global datum plane height and visibility to the server. */
    public static void sendUpdateDatum(int datumY, boolean gridVisible) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new UpdateDatumPayload(datumY, gridVisible));
    }

    public static void sendSubscribeTelemetry(BlockPos pos, boolean subscribe) {
        if (Minecraft.getInstance().getConnection() == null || pos == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(
                new SubscribeTelemetryPayload(subscribe, false, pos.getX(), pos.getY(), pos.getZ()));
    }

    public static void sendClearTelemetry() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new SubscribeTelemetryPayload(false, true, 0, 0, 0));
    }

    public static void sendOpenMachineGui(BlockPos pos) {
        if (Minecraft.getInstance().getConnection() == null || pos == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new OpenMachineGuiPayload(pos.getX(), pos.getY(), pos.getZ()));
    }

    public static void sendResumeEditorAfterGui() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(ResumeEditorAfterGuiPayload.INSTANCE);
    }

    public static void sendGiveItem(ItemStack stack) {
        if (Minecraft.getInstance().getConnection() == null || stack == null || stack.isEmpty()) {
            return;
        }
        ClientPacketDistributor.sendToServer(new EditorInventoryActionPayload(
                EditorInventoryActionPayload.Action.GIVE_ITEM, -1, -1, stack));
    }

    public static void sendSwapInventorySlots(int slotA, int slotB) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new EditorInventoryActionPayload(
                EditorInventoryActionPayload.Action.SWAP_SLOTS, slotA, slotB, ItemStack.EMPTY));
    }

    public static void sendClearInventorySlot(int slot) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new EditorInventoryActionPayload(
                EditorInventoryActionPayload.Action.CLEAR_SLOT, slot, -1, ItemStack.EMPTY));
    }

    public static void sendClearBackpack() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new EditorInventoryActionPayload(
                EditorInventoryActionPayload.Action.CLEAR_BACKPACK, -1, -1, ItemStack.EMPTY));
    }
}
