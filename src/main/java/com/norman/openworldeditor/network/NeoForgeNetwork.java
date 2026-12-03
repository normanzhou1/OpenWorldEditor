package com.norman.openworldeditor.network;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionLimits;
import com.norman.openworldeditor.engine.core.session.EditorSession;
import com.norman.openworldeditor.engine.session.ServerEditorSessions;
import com.norman.openworldeditor.network.protocol.ClearSelectionPayload;
import com.norman.openworldeditor.network.protocol.ClientEditorState;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.EditorProtocol;
import com.norman.openworldeditor.network.protocol.EditorStatePayload;
import com.norman.openworldeditor.network.protocol.EnterEditorPayload;
import com.norman.openworldeditor.network.protocol.ExitEditorPayload;
import com.norman.openworldeditor.network.protocol.SelectionBoxPayload;
import com.norman.openworldeditor.network.protocol.SelectionCornerPayload;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * NeoForge transport for editor protocol v2.
 *
 * <p>Registered on both physical sides via {@link RegisterPayloadHandlersEvent}. This class must not
 * reference client-only classes directly so dedicated servers load it cleanly; client UI hooks are
 * attached at runtime via {@link #setClientEditorStateListener(Consumer)}.
 */
public final class NeoForgeNetwork {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");

    private static volatile Consumer<EditorStatePayload> clientEditorStateListener;

    private NeoForgeNetwork() {
    }

    /** Attaches the client-side callback invoked on the client thread when {@link EditorStatePayload} arrives. */
    public static void setClientEditorStateListener(Consumer<EditorStatePayload> listener) {
        clientEditorStateListener = listener;
    }

    /** Registers all v2 serverbound and clientbound payloads on the mod event bus. */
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

        registrar.playToClient(EditorStatePayload.TYPE, EditorStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> handleClientEditorState(payload)));
        registrar.playToClient(SelectionStatePayload.TYPE, SelectionStatePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientSelectionState.apply(payload)));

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
        EditorSession session = ServerEditorSessions.registry().find(player.getUUID()).orElse(null);
        if (session == null) {
            PacketDistributor.sendToPlayer(player, SelectionStatePayload.inactive());
            return;
        }
        String playerDim = player.level().dimension().identifier().toString();
        if (!session.matches(player.getUUID(), playerDim)) {
            ServerEditorSessions.close(player.getUUID(), server);
            sendInactive(player);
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
        EditorSession session = ServerEditorSessions.registry().find(player.getUUID()).orElse(null);
        if (session == null) {
            PacketDistributor.sendToPlayer(player, SelectionStatePayload.inactive());
            return;
        }
        String playerDim = player.level().dimension().identifier().toString();
        if (!session.matches(player.getUUID(), playerDim)) {
            ServerEditorSessions.close(player.getUUID(), server);
            sendInactive(player);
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
        EditorSession session = ServerEditorSessions.registry().find(player.getUUID()).orElse(null);
        if (session == null) {
            PacketDistributor.sendToPlayer(player, SelectionStatePayload.inactive());
            return;
        }
        String playerDim = player.level().dimension().identifier().toString();
        if (!session.matches(player.getUUID(), playerDim)) {
            ServerEditorSessions.close(player.getUUID(), server);
            sendInactive(player);
            return;
        }

        ServerEditorSessions.touch(player.getUUID(), server.getTickCount());
        session.selection().clear();
        LOGGER.info("Selection cleared for {}", player.getUUID());
        PacketDistributor.sendToPlayer(player, SelectionStatePayload.inactive());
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
