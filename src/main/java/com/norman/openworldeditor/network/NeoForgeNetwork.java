package com.norman.openworldeditor.network;

import com.norman.openworldeditor.engine.core.blueprint.Blueprint;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintCodec;
import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionLimits;
import com.norman.openworldeditor.engine.core.session.EditorSession;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.core.world.ExecutionContext;
import com.norman.openworldeditor.engine.session.ServerEditorSessions;
import com.norman.openworldeditor.engine.world.BlockEditRecord;
import com.norman.openworldeditor.engine.world.BlockStateCodecHelper;
import com.norman.openworldeditor.engine.world.BlockStateTransformHelper;
import com.norman.openworldeditor.engine.world.EditTaskScheduler;
import com.norman.openworldeditor.engine.world.NbtSanitizer;
import com.norman.openworldeditor.engine.world.ServerClipboardStore;
import com.norman.openworldeditor.engine.world.ServerHistoryStore;
import com.norman.openworldeditor.engine.world.WorldEditJob;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import com.norman.openworldeditor.network.protocol.BlockEditResultPayload;
import com.norman.openworldeditor.network.protocol.ClearSelectionPayload;
import com.norman.openworldeditor.network.protocol.ClientEditorState;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.ClipboardCapturePayload;
import com.norman.openworldeditor.network.protocol.ClipboardSyncPayload;
import com.norman.openworldeditor.network.protocol.EditorProtocol;
import com.norman.openworldeditor.network.protocol.EditorStatePayload;
import com.norman.openworldeditor.network.protocol.EnterEditorPayload;
import com.norman.openworldeditor.network.protocol.ExitEditorPayload;
import com.norman.openworldeditor.network.protocol.FillSelectionPayload;
import com.norman.openworldeditor.network.protocol.HistoryReplayPayload;
import com.norman.openworldeditor.network.protocol.PasteClipboardPayload;
import com.norman.openworldeditor.network.protocol.PlaceBlueprintStrokePayload;
import com.norman.openworldeditor.network.protocol.PlaceBlocksPayload;
import com.norman.openworldeditor.network.protocol.PlanarizePayload;
import com.norman.openworldeditor.network.protocol.SelectionBoxPayload;
import com.norman.openworldeditor.network.protocol.SelectionCornerPayload;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import com.norman.openworldeditor.network.protocol.UploadBlueprintPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * NeoForge transport for editor protocol v5.
 *
 * <p>Registered on both physical sides via {@link RegisterPayloadHandlersEvent}. This class must not
 * reference client-only classes directly so dedicated servers load it cleanly; client UI hooks are
 * attached at runtime via listeners.
 */
public final class NeoForgeNetwork {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");
    private static final int MAX_BLUEPRINT_TRANSFER_BYTES = 4 * 1024 * 1024;
    private static final AtomicInteger NEXT_SYNC_TRANSFER_ID = new AtomicInteger(1);

    private static final Map<UUID, UploadBuffer> UPLOAD_BUFFERS = new HashMap<>();

    private static final class UploadBuffer {
        int transferId;
        int chunkCount;
        byte[][] chunks;
        int received;
        int totalBytes;
    }

    private static volatile Consumer<EditorStatePayload> clientEditorStateListener;
    private static volatile Consumer<SelectionStatePayload> clientSelectionStateListener;
    private static volatile Consumer<BlockEditResultPayload> clientBlockEditListener;
    private static volatile Consumer<ClipboardSyncPayload> clientClipboardSyncListener;

    private NeoForgeNetwork() {
    }

    /** Attaches the client-side callback invoked on the client thread when {@link EditorStatePayload} arrives. */
    public static void setClientEditorStateListener(Consumer<EditorStatePayload> listener) {
        clientEditorStateListener = listener;
    }

    /** Attaches the client-side callback invoked when {@link SelectionStatePayload} arrives. */
    public static void setClientSelectionStateListener(Consumer<SelectionStatePayload> listener) {
        clientSelectionStateListener = listener;
    }

    /** Attaches the client-side callback invoked when {@link BlockEditResultPayload} arrives. */
    public static void setClientBlockEditListener(Consumer<BlockEditResultPayload> listener) {
        clientBlockEditListener = listener;
    }

    /** Attaches the client-side callback invoked when {@link ClipboardSyncPayload} chunks arrive. */
    public static void setClientClipboardSyncListener(Consumer<ClipboardSyncPayload> listener) {
        clientClipboardSyncListener = listener;
    }

    public static void clearPlayerTransfers(UUID playerId) {
        UPLOAD_BUFFERS.remove(playerId);
    }

    public static void clearAllTransfers() {
        UPLOAD_BUFFERS.clear();
    }

    /** Registers all v5 serverbound and clientbound payloads on the mod event bus. */
    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(String.valueOf(EditorProtocol.VERSION));

        registrar.playToServer(EnterEditorPayload.TYPE, EnterEditorPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleEnter(context, payload)));
        registrar.playToServer(ExitEditorPayload.TYPE, ExitEditorPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleExit(context)));
        registrar.playToServer(SelectionCornerPayload.TYPE, SelectionCornerPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleSelectionCorner(context, payload)));
        registrar.playToServer(SelectionBoxPayload.TYPE, SelectionBoxPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleSelectionBox(context, payload)));
        registrar.playToServer(ClearSelectionPayload.TYPE, ClearSelectionPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClearSelection(context)));
        registrar.playToServer(FillSelectionPayload.TYPE, FillSelectionPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleFillSelection(context, payload)));
        registrar.playToServer(PlanarizePayload.TYPE, PlanarizePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handlePlanarize(context, payload)));
        registrar.playToServer(HistoryReplayPayload.TYPE, HistoryReplayPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleHistoryReplay(context, payload)));
        registrar.playToServer(ClipboardCapturePayload.TYPE, ClipboardCapturePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClipboardCapture(context, payload)));
        registrar.playToServer(PasteClipboardPayload.TYPE, PasteClipboardPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handlePasteClipboard(context, payload)));
        registrar.playToServer(UploadBlueprintPayload.TYPE, UploadBlueprintPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleUploadBlueprint(context, payload)));
        registrar.playToServer(PlaceBlocksPayload.TYPE, PlaceBlocksPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handlePlaceBlocks(context, payload)));
        registrar.playToServer(PlaceBlueprintStrokePayload.TYPE, PlaceBlueprintStrokePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handlePlaceBlueprintStroke(context, payload)));

        registrar.playToClient(EditorStatePayload.TYPE, EditorStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClientEditorState(payload)));
        registrar.playToClient(SelectionStatePayload.TYPE, SelectionStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClientSelectionState(payload)));
        registrar.playToClient(BlockEditResultPayload.TYPE, BlockEditResultPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClientBlockEditResult(payload)));
        registrar.playToClient(ClipboardSyncPayload.TYPE, ClipboardSyncPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClientClipboardSync(payload)));

        LOGGER.info("Editor protocol v{} payloads registered", EditorProtocol.VERSION);
    }

    private static void handleClientEditorState(EditorStatePayload payload) {
        ClientEditorState.apply(payload);
        if (!payload.active()) {
            ClientSelectionState.reset();
        }
        Consumer<EditorStatePayload> listener = clientEditorStateListener;
        if (listener != null) {
            listener.accept(payload);
        }
    }

    private static void handleClientSelectionState(SelectionStatePayload payload) {
        ClientSelectionState.apply(payload);
        Consumer<SelectionStatePayload> listener = clientSelectionStateListener;
        if (listener != null) {
            listener.accept(payload);
        }
    }

    private static void handleClientBlockEditResult(BlockEditResultPayload payload) {
        Consumer<BlockEditResultPayload> listener = clientBlockEditListener;
        if (listener != null) {
            listener.accept(payload);
        }
    }

    private static void handleClientClipboardSync(ClipboardSyncPayload payload) {
        Consumer<ClipboardSyncPayload> listener = clientClipboardSyncListener;
        if (listener != null) {
            listener.accept(payload);
        }
    }

    private static void handleEnter(IPayloadContext context, EnterEditorPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        if (payload.protocolVersion() != EditorProtocol.VERSION) {
            LOGGER.warn("Editor protocol mismatch for {}: client {}, server {}; refusing",
                    player.getUUID(), payload.protocolVersion(), EditorProtocol.VERSION);
            PacketDistributor.sendToPlayer(player, EditorStatePayload.inactive());
            return;
        }

        boolean accepted = ServerEditorSessions.tryOpen(player, server.getTickCount());
        EditorSession session = ServerEditorSessions.registry().find(player.getUUID()).orElse(null);
        if (!accepted || session == null) {
            PacketDistributor.sendToPlayer(player, EditorStatePayload.inactive());
            return;
        }

        LOGGER.info("Editor session opened for {} in {}", player.getUUID(), session.dimension());
        PacketDistributor.sendToPlayer(player, EditorStatePayload.active(session.dimension()));
        PacketDistributor.sendToPlayer(player, currentSelectionPayload(session));
    }

    private static void handleExit(IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        boolean closed = ServerEditorSessions.close(player.getUUID(), player.level().getServer());
        LOGGER.info("Editor session closed for {} (was open: {})", player.getUUID(), closed);
        sendInactive(player);
    }

    private static void handleSelectionCorner(IPayloadContext context, SelectionCornerPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null) {
            return;
        }

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        boolean completed = session.selection().click(payload.x(), payload.y(), payload.z());
        if (!completed) {
            int[] corner = session.selection().pendingCorner().orElseThrow();
            PacketDistributor.sendToPlayer(player, SelectionStatePayload.of(
                    corner[0], corner[1], corner[2], corner[0], corner[1], corner[2]));
            return;
        }

        BlockBox box = session.selection().box().orElseThrow();
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(box);
        if (refusal.isPresent()) {
            session.selection().clear();
            LOGGER.info("Selection refused for {}: {}", player.getUUID(), refusal.get());
            PacketDistributor.sendToPlayer(player, SelectionStatePayload.refused(refusal.get()));
            return;
        }

        LOGGER.info("Selection set for {}: {}x{}x{} ({} blocks)",
                player.getUUID(), box.sizeX(), box.sizeY(), box.sizeZ(), box.volume());
        PacketDistributor.sendToPlayer(player, SelectionStatePayload.of(
                box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
    }

    private static void handleSelectionBox(IPayloadContext context, SelectionBoxPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null) {
            return;
        }

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        BlockBox box = BlockBox.between(
                payload.minX(), payload.minY(), payload.minZ(),
                payload.maxX(), payload.maxY(), payload.maxZ());
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(box);
        if (refusal.isPresent()) {
            session.selection().clear();
            LOGGER.info("Selection box update refused for {}: {}", player.getUUID(), refusal.get());
            PacketDistributor.sendToPlayer(player, SelectionStatePayload.refused(refusal.get()));
            return;
        }

        session.selection().set(box);
        LOGGER.info("Selection adjusted for {}: {}x{}x{} ({} blocks)",
                player.getUUID(), box.sizeX(), box.sizeY(), box.sizeZ(), box.volume());
        PacketDistributor.sendToPlayer(player, SelectionStatePayload.of(
                box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
    }

    private static void handleClearSelection(IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null) {
            return;
        }

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        session.selection().clear();
        LOGGER.info("Selection cleared for {}", player.getUUID());
        PacketDistributor.sendToPlayer(player, SelectionStatePayload.inactive());
    }

    private static void handleFillSelection(IPayloadContext context, FillSelectionPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "No active editor session"));
            return;
        }
        if (!ServerEditorSessions.mayEdit(player)) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Missing moderator permission"));
            return;
        }
        BlockBox box = session.selection().box().orElse(null);
        if (box == null) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "请先完成两点选区再执行填充"));
            return;
        }
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(box);
        if (refusal.isPresent()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, refusal.get()));
            return;
        }
        Optional<BlockState> resolved = BlockStateCodecHelper.fromBlockStateId(payload.stateId());
        if (resolved.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Unknown block id: " + payload.stateId().id()));
            return;
        }

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        BlockState targetState = resolved.get();
        Optional<String> compatRefusal = ModCompatRegistry.validateFillTarget(targetState, box);
        if (compatRefusal.isPresent()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, compatRefusal.get()));
            return;
        }
        CompoundTag rawCompat = null;
        if (payload.compatData().length > 0) {
            try {
                rawCompat = NbtSanitizer.decodeTag(payload.compatData());
            } catch (RuntimeException ex) {
                LOGGER.warn("Ignoring malformed fill compat data from {}: {}", player.getUUID(), ex.getMessage());
            }
        }
        CompoundTag fillCompatTag = ModCompatRegistry.sanitizeFillCompatTag(targetState, rawCompat);
        String blockName = ModCompatRegistry.formatPaletteLabel(targetState, fillCompatTag).getString();
        String summary = String.format("填充 %d×%d×%d %s",
                box.sizeX(), box.sizeY(), box.sizeZ(), blockName);
        ExecutionContext execCtx = ExecutionContext.creative(player.getUUID());
        ServerLevel level = player.level();

        EditTaskScheduler.enqueueFill(execCtx, level, box, targetState, fillCompatTag, summary,
                (success, txId, affected, approxBytes, message) ->
                        PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                                txId, success, false, affected, approxBytes, message)));
    }

    private static void handlePlanarize(IPayloadContext context, PlanarizePayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "No active editor session"));
            return;
        }
        if (!ServerEditorSessions.mayEdit(player)) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Missing moderator permission"));
            return;
        }
        BlockBox region = payload.region();
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(region);
        if (refusal.isPresent()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, refusal.get()));
            return;
        }
        Optional<BlockState> resolved = BlockStateCodecHelper.fromBlockStateId(payload.foundationState());
        if (resolved.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Unknown block id: " + payload.foundationState().id()));
            return;
        }

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        BlockState foundationState = resolved.get();
        String summary = String.format("地基平整 Y=%d (%d×%d)",
                payload.datumY(), region.sizeX(), region.sizeZ());
        ExecutionContext execCtx = ExecutionContext.creative(player.getUUID());
        ServerLevel level = player.level();

        EditTaskScheduler.enqueuePlanarize(
                execCtx, level, region, foundationState, payload.options(), summary,
                (success, txId, affected, approxBytes, message) ->
                        PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                                txId, success, false, affected, approxBytes, message)));
    }

    private static void handleHistoryReplay(IPayloadContext context, HistoryReplayPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null || !ServerEditorSessions.mayEdit(player)) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, true, 0, 0L, "Editor session or permission invalid"));
            return;
        }

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        long[] ids = payload.txIds();
        List<BlockEditRecord> records = new ArrayList<>(ids.length);
        for (long id : ids) {
            BlockEditRecord record = ServerHistoryStore.find(player.getUUID(), id).orElse(null);
            if (record == null) {
                PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                        0L, false, true, 0, 0L, "历史快照已过期或不存在 (#" + id + ")"));
                return;
            }
            if (!record.dimension().equals(session.dimension())) {
                PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                        0L, false, true, 0, 0L, "历史记录属于其他维度，无法回溯"));
                return;
            }
            records.add(record);
        }

        ExecutionContext execCtx = ExecutionContext.creative(player.getUUID());
        EditTaskScheduler.enqueueReplayBatch(execCtx, player.level(), records, payload.undo(),
                (success, txId, affected, approxBytes, message) ->
                        PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                                txId, success, true, affected, approxBytes, message)));
    }

    private static void handleClipboardCapture(IPayloadContext context, ClipboardCapturePayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null || !ServerEditorSessions.mayEdit(player)) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Editor session or permission invalid"));
            return;
        }
        BlockBox box = session.selection().box().orElse(null);
        if (box == null) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "请先框定两点选区再执行复制/剪切/移动"));
            return;
        }
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(box);
        if (refusal.isPresent()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, refusal.get()));
            return;
        }

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        boolean exportOnly = payload.mode() == ClipboardCapturePayload.Mode.EXPORT_SELECTION;
        boolean moveMode = payload.mode() == ClipboardCapturePayload.Mode.MOVE;
        boolean cutMode = payload.mode() == ClipboardCapturePayload.Mode.CUT;
        boolean privileged = canUseFullData(player);
        CopyStrategy storeStrategy = (moveMode || cutMode || privileged)
                ? CopyStrategy.FULL_DATA
                : CopyStrategy.SMART_COPY;
        CopyStrategy syncStrategy = (moveMode || cutMode || (!payload.smartCopy() && privileged))
                ? CopyStrategy.FULL_DATA
                : CopyStrategy.SMART_COPY;

        ServerLevel level = player.level();
        PalettedVolume<BlockState, CompoundTag> captured = WorldEditJob.captureSelection(level, box, storeStrategy);
        String name = String.format("选区 %d×%d×%d", box.sizeX(), box.sizeY(), box.sizeZ());
        if (!exportOnly) {
            BlockBox sourceBox = moveMode ? box : null;
            ServerClipboardStore.put(player.getUUID(), new ServerClipboardStore.ClipboardEntry(
                    captured, sourceBox, session.dimension(), name, syncStrategy, cutMode));
        }

        PalettedVolume<BlockState, CompoundTag> blueprintVolume = syncStrategy == storeStrategy
                ? captured
                : BlockStateTransformHelper.transformVolume(
                        captured, HorizontalTransform.IDENTITY, syncStrategy, level.registryAccess());
        Blueprint bp = BlockStateTransformHelper.toBlueprint(
                blueprintVolume, name, player.getName().getString(), syncStrategy);
        try {
            byte[] encoded = BlueprintCodec.write(bp);
            sendClipboardChunks(player, box.minX(), box.minY(), box.minZ(), moveMode, exportOnly, name, encoded);
        } catch (IOException e) {
            LOGGER.error("Failed to encode clipboard blueprint: {}", e.getMessage(), e);
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "编码剪贴板蓝图失败: " + e.getMessage()));
            return;
        }

        if (payload.mode() == ClipboardCapturePayload.Mode.CUT) {
            String summary = String.format("剪切 %d×%d×%d", box.sizeX(), box.sizeY(), box.sizeZ());
            ExecutionContext execCtx = ExecutionContext.creative(player.getUUID());
            EditTaskScheduler.enqueueFill(execCtx, level, box, Blocks.AIR.defaultBlockState(), summary,
                    (success, txId, affected, approxBytes, message) ->
                            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                                    txId, success, false, affected, approxBytes, message)));
        }
    }

    private static void handlePasteClipboard(IPayloadContext context, PasteClipboardPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null || !ServerEditorSessions.mayEdit(player)) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Editor session or permission invalid"));
            return;
        }
        ServerClipboardStore.ClipboardEntry entry = ServerClipboardStore.find(player.getUUID()).orElse(null);
        if (entry == null) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "服务端剪贴板为空，请先复制或加载蓝图"));
            return;
        }

        HorizontalTransform tx = HorizontalTransform.of(payload.mirror(), payload.rotation());
        int destSizeX = tx.transformedSizeX(entry.volume().sizeX(), entry.volume().sizeZ());
        int destSizeY = entry.volume().sizeY();
        int destSizeZ = tx.transformedSizeZ(entry.volume().sizeX(), entry.volume().sizeZ());
        BlockBox destBox = new BlockBox(
                payload.destX(), payload.destY(), payload.destZ(),
                payload.destX() + destSizeX - 1,
                payload.destY() + destSizeY - 1,
                payload.destZ() + destSizeZ - 1);
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(destBox);
        if (refusal.isPresent()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, refusal.get()));
            return;
        }

        boolean moving = payload.moveFromSource()
                && entry.sourceBox() != null
                && session.dimension().equals(entry.dimension());
        boolean cutTransfer = !moving
                && entry.oneShotFullData()
                && session.dimension().equals(entry.dimension());
        boolean privileged = canUseFullData(player);
        BlockBox clearSourceBox = moving ? entry.sourceBox() : null;
        CopyStrategy strategy = (moving || cutTransfer || (!payload.smartCopy() && privileged))
                ? CopyStrategy.FULL_DATA
                : CopyStrategy.SMART_COPY;

        PalettedVolume<BlockState, CompoundTag> transformed;
        try {
            transformed = BlockStateTransformHelper.transformVolume(
                    entry.volume(), tx, strategy, player.level().registryAccess());
        } catch (RuntimeException e) {
            LOGGER.warn("Clipboard transform failed for {}: {}", player.getUUID(), e.getMessage());
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "变换蓝图失败: " + e.getMessage()));
            return;
        }
        String summary = (moving ? "移动 " : "粘贴 ")
                + String.format("%d×%d×%d (%s)", destSizeX, destSizeY, destSizeZ, tx.describe());
        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());

        if (moving || cutTransfer) {
            ServerClipboardStore.put(player.getUUID(), new ServerClipboardStore.ClipboardEntry(
                    entry.volume(), null, entry.dimension(), entry.name(), entry.defaultStrategy(), false));
        }

        ExecutionContext execCtx = ExecutionContext.creative(player.getUUID());
        ServerLevel level = player.level();
        EditTaskScheduler.enqueuePasteOrMove(
                execCtx,
                level,
                new BlockPos(payload.destX(), payload.destY(), payload.destZ()),
                transformed,
                clearSourceBox,
                payload.pasteAir(),
                payload.keepExisting(),
                summary,
                (success, txId, affected, approxBytes, message) -> {
                    PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                            txId, success, false, affected, approxBytes, message));
                    if (success && (payload.selectAfter() || moving)) {
                        session.selection().set(destBox);
                        PacketDistributor.sendToPlayer(player, SelectionStatePayload.of(
                                destBox.minX(), destBox.minY(), destBox.minZ(),
                                destBox.maxX(), destBox.maxY(), destBox.maxZ()));
                    }
                });
    }

    private static void handleUploadBlueprint(IPayloadContext context, UploadBlueprintPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null || !ServerEditorSessions.mayEdit(player)) {
            return;
        }

        UploadBuffer buf = UPLOAD_BUFFERS.computeIfAbsent(player.getUUID(), ignored -> new UploadBuffer());
        if (payload.chunkIndex() == 0 || buf.transferId != payload.transferId()
                || buf.chunkCount != payload.chunkCount()) {
            buf.transferId = payload.transferId();
            buf.chunkCount = payload.chunkCount();
            buf.chunks = new byte[payload.chunkCount()][];
            buf.received = 0;
            buf.totalBytes = 0;
        }
        if (buf.chunks[payload.chunkIndex()] == null) {
            buf.totalBytes += payload.data().length;
            if (buf.totalBytes > MAX_BLUEPRINT_TRANSFER_BYTES) {
                UPLOAD_BUFFERS.remove(player.getUUID());
                PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                        0L, false, false, 0, 0L, "蓝图体积超过 4 MB 上限"));
                return;
            }
            buf.chunks[payload.chunkIndex()] = payload.data();
            buf.received++;
        }
        if (buf.received < buf.chunkCount) {
            return;
        }
        UPLOAD_BUFFERS.remove(player.getUUID());

        ByteArrayOutputStream assembled = new ByteArrayOutputStream(buf.totalBytes);
        for (byte[] part : buf.chunks) {
            assembled.writeBytes(part);
        }
        try {
            Blueprint bp = BlueprintCodec.read(assembled.toByteArray());
            PalettedVolume<BlockState, CompoundTag> live = BlockStateTransformHelper.fromBlueprint(bp);
            ServerClipboardStore.ClipboardEntry entry = new ServerClipboardStore.ClipboardEntry(
                    live, null, session.dimension(), bp.metadata().name(), bp.metadata().copyStrategy());
            if (payload.placementSlot()) {
                ServerClipboardStore.putPlacementBlueprint(player.getUUID(), entry);
            } else {
                ServerClipboardStore.put(player.getUUID(), entry);
            }
            ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        } catch (Exception e) {
            LOGGER.warn("Invalid uploaded blueprint from {}: {}", player.getUUID(), e.getMessage());
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "蓝图上传解析失败: " + e.getMessage()));
        }
    }

    private static void handlePlaceBlocks(IPayloadContext context, PlaceBlocksPayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null || !ServerEditorSessions.mayEdit(player)) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Editor session or permission invalid"));
            return;
        }
        Optional<BlockState> resolved = BlockStateCodecHelper.fromBlockStateId(payload.stateId());
        if (resolved.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Unknown block id: " + payload.stateId().id()));
            return;
        }
        long[] packed = payload.packedPositions();
        List<BlockPos> positions = new ArrayList<>(packed.length);
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long p : packed) {
            BlockPos pos = BlockPos.of(p);
            positions.add(pos);
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        BlockBox bounds = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
        if (bounds.volume() <= SelectionLimits.DEFAULT.maxBlocks()) {
            Optional<String> refusal = SelectionLimits.DEFAULT.validate(bounds);
            if (refusal.isPresent()) {
                PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                        0L, false, false, 0, 0L, refusal.get()));
                return;
            }
        }
        BlockState targetState = resolved.get();
        Optional<String> compatRefusal = ModCompatRegistry.validateFillTarget(targetState, bounds);
        if (compatRefusal.isPresent()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, compatRefusal.get()));
            return;
        }
        CompoundTag rawCompat = null;
        if (payload.compatData().length > 0) {
            try {
                rawCompat = NbtSanitizer.decodeTag(payload.compatData());
            } catch (RuntimeException ex) {
                LOGGER.warn("Ignoring malformed place compat data from {}: {}", player.getUUID(), ex.getMessage());
            }
        }
        CompoundTag compatTag = ModCompatRegistry.sanitizeFillCompatTag(targetState, rawCompat);
        String summary = payload.summary().isBlank()
                ? String.format("放置 %d 格 %s", positions.size(),
                        ModCompatRegistry.formatPaletteLabel(targetState, compatTag).getString())
                : payload.summary();

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        ExecutionContext execCtx = ExecutionContext.creative(player.getUUID());
        EditTaskScheduler.enqueueSparseBlocks(
                execCtx, player.level(), positions, targetState, compatTag, payload.forcePlace(), summary,
                (success, txId, affected, approxBytes, message) ->
                        PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                                txId, success, false, affected, approxBytes, message)));
    }

    private static void handlePlaceBlueprintStroke(
            IPayloadContext context, PlaceBlueprintStrokePayload payload) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        EditorSession session = requireActiveSession(player, server);
        if (session == null || !ServerEditorSessions.mayEdit(player)) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "Editor session or permission invalid"));
            return;
        }
        ServerClipboardStore.ClipboardEntry entry = payload.usePlacementSlot()
                ? ServerClipboardStore.findPlacementBlueprint(player.getUUID()).orElse(null)
                : ServerClipboardStore.find(player.getUUID()).orElse(null);
        if (entry == null) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "服务端未找到已导入的放置蓝图"));
            return;
        }
        HorizontalTransform tx = HorizontalTransform.of(payload.mirror(), payload.rotation());
        CopyStrategy strategy = (!payload.smartCopy() && canUseFullData(player))
                ? CopyStrategy.FULL_DATA
                : CopyStrategy.SMART_COPY;
        PalettedVolume<BlockState, CompoundTag> transformed;
        try {
            transformed = BlockStateTransformHelper.transformVolume(
                    entry.volume(), tx, strategy, player.level().registryAccess());
        } catch (RuntimeException e) {
            LOGGER.warn("Placement blueprint transform failed for {}: {}", player.getUUID(), e.getMessage());
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, "变换蓝图失败: " + e.getMessage()));
            return;
        }
        long[] packedOrigins = payload.packedOrigins();
        List<BlockPos> origins = new ArrayList<>(packedOrigins.length);
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (long packed : packedOrigins) {
            BlockPos o = BlockPos.of(packed);
            origins.add(o);
            minX = Math.min(minX, o.getX());
            minY = Math.min(minY, o.getY());
            minZ = Math.min(minZ, o.getZ());
            maxX = Math.max(maxX, o.getX() + transformed.sizeX() - 1);
            maxY = Math.max(maxY, o.getY() + transformed.sizeY() - 1);
            maxZ = Math.max(maxZ, o.getZ() + transformed.sizeZ() - 1);
        }
        BlockBox bounds = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
        Optional<String> refusal = SelectionLimits.DEFAULT.validate(bounds);
        if (refusal.isPresent()) {
            PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                    0L, false, false, 0, 0L, refusal.get()));
            return;
        }
        String summary = String.format("放置蓝图 %s ×%d", entry.name(), origins.size());
        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        ExecutionContext execCtx = ExecutionContext.creative(player.getUUID());
        EditTaskScheduler.enqueueBlueprintStamps(
                execCtx,
                player.level(),
                origins,
                transformed,
                payload.protectBlueprintAir(),
                payload.forcePlace(),
                summary,
                (success, txId, affected, approxBytes, message) ->
                        PacketDistributor.sendToPlayer(player, new BlockEditResultPayload(
                                txId, success, false, affected, approxBytes, message)));
    }

    private static void sendClipboardChunks(
            ServerPlayer player,
            int originX,
            int originY,
            int originZ,
            boolean moveMode,
            boolean exportOnly,
            String name,
            byte[] fullBytes) {
        int transferId = NEXT_SYNC_TRANSFER_ID.getAndIncrement();
        int maxChunk = ClipboardSyncPayload.MAX_CHUNK_BYTES;
        int chunkCount = Math.max(1, (fullBytes.length + maxChunk - 1) / maxChunk);
        for (int i = 0; i < chunkCount; i++) {
            int from = i * maxChunk;
            int to = Math.min(fullBytes.length, from + maxChunk);
            byte[] slice = Arrays.copyOfRange(fullBytes, from, to);
            PacketDistributor.sendToPlayer(player, new ClipboardSyncPayload(
                    transferId, i, chunkCount, originX, originY, originZ, moveMode, exportOnly, name, slice));
        }
    }

    private static boolean canUseFullData(ServerPlayer player) {
        return player != null && player.isCreative();
    }

    private static EditorSession requireActiveSession(ServerPlayer player, MinecraftServer server) {
        EditorSession session = ServerEditorSessions.registry().find(player.getUUID()).orElse(null);
        if (session == null) {
            PacketDistributor.sendToPlayer(player, SelectionStatePayload.inactive());
            return null;
        }
        String playerDim = player.level().dimension().identifier().toString();
        if (!session.matches(player.getUUID(), playerDim)) {
            ServerEditorSessions.close(player.getUUID(), server);
            sendInactive(player);
            return null;
        }
        return session;
    }

    private static SelectionStatePayload currentSelectionPayload(EditorSession session) {
        Optional<BlockBox> box = session.selection().box();
        if (box.isPresent()) {
            BlockBox b = box.get();
            return SelectionStatePayload.of(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
        }
        Optional<int[]> corner = session.selection().pendingCorner();
        if (corner.isPresent()) {
            int[] c = corner.get();
            return SelectionStatePayload.of(c[0], c[1], c[2], c[0], c[1], c[2]);
        }
        return SelectionStatePayload.inactive();
    }

    /** Pushes an inactive editor and selection state to {@code player}. */
    public static void sendInactive(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, EditorStatePayload.inactive());
        PacketDistributor.sendToPlayer(player, SelectionStatePayload.inactive());
    }
}
