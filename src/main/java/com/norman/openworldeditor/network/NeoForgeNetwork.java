package com.norman.openworldeditor.network;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionLimits;
import com.norman.openworldeditor.engine.core.session.EditorSession;
import com.norman.openworldeditor.engine.core.world.ExecutionContext;
import com.norman.openworldeditor.engine.session.ServerEditorSessions;
import com.norman.openworldeditor.engine.world.BlockEditRecord;
import com.norman.openworldeditor.engine.world.BlockStateCodecHelper;
import com.norman.openworldeditor.engine.world.EditTaskScheduler;
import com.norman.openworldeditor.engine.world.ServerHistoryStore;
import com.norman.openworldeditor.network.protocol.BlockEditResultPayload;
import com.norman.openworldeditor.network.protocol.ClearSelectionPayload;
import com.norman.openworldeditor.network.protocol.ClientEditorState;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.EditorProtocol;
import com.norman.openworldeditor.network.protocol.EditorStatePayload;
import com.norman.openworldeditor.network.protocol.EnterEditorPayload;
import com.norman.openworldeditor.network.protocol.ExitEditorPayload;
import com.norman.openworldeditor.network.protocol.FillSelectionPayload;
import com.norman.openworldeditor.network.protocol.HistoryReplayPayload;
import com.norman.openworldeditor.network.protocol.PlanarizePayload;
import com.norman.openworldeditor.network.protocol.SelectionBoxPayload;
import com.norman.openworldeditor.network.protocol.SelectionCornerPayload;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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

    private static volatile Consumer<EditorStatePayload> clientEditorStateListener;
    private static volatile Consumer<SelectionStatePayload> clientSelectionStateListener;
    private static volatile Consumer<BlockEditResultPayload> clientBlockEditListener;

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

        registrar.playToClient(EditorStatePayload.TYPE, EditorStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClientEditorState(payload)));
        registrar.playToClient(SelectionStatePayload.TYPE, SelectionStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClientSelectionState(payload)));
        registrar.playToClient(BlockEditResultPayload.TYPE, BlockEditResultPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClientBlockEditResult(payload)));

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
        String blockName = targetState.getBlock().getName().getString();
        String summary = String.format("填充 %d×%d×%d %s",
                box.sizeX(), box.sizeY(), box.sizeZ(), blockName);
        ExecutionContext execCtx = ExecutionContext.creative(player.getUUID());
        ServerLevel level = player.level();

        EditTaskScheduler.enqueueFill(execCtx, level, box, targetState, summary,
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
