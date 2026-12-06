package com.norman.openworldeditor.engine.session;

import com.norman.Config;
import com.norman.openworldeditor.engine.core.session.EditorSession;
import com.norman.openworldeditor.engine.core.session.EditorSessionRegistry;
import com.norman.openworldeditor.engine.core.session.OpenResult;
import com.norman.openworldeditor.engine.world.EditTaskScheduler;
import com.norman.openworldeditor.engine.world.ServerClipboardStore;
import com.norman.openworldeditor.engine.world.ServerHistoryStore;
import com.norman.openworldeditor.engine.world.ServerTelemetryManager;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import com.norman.openworldeditor.network.NeoForgeNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side owner of the editor session registry and session-scoped {@code PLAYER_MOVEMENT_CHECK}
 * handling for NeoForge 26.2.
 *
 * <p>All mutations happen on the server thread via NeoForge lifecycle events and enqueued payload
 * handlers, keeping {@link EditorSessionRegistry}'s single-thread invariant intact.
 */
public final class ServerEditorSessions {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");

    /**
     * Grace window (in server ticks) after the last editor session closes before restoring
     * {@link GameRules#PLAYER_MOVEMENT_CHECK}, allowing the closing client's pose-restore packet to
     * arrive without triggering "moved too quickly".
     */
    private static final long MOVEMENT_CHECK_RESTORE_GRACE_TICKS = 40L;

    private static final EditorSessionRegistry REGISTRY = EditorSessionRegistry.createDefault();

    private record SavedAnchor(
            ResourceKey<Level> dimension,
            double x,
            double y,
            double z,
            float yRot,
            float xRot,
            boolean wasFlying,
            boolean wasMayFly) {
    }

    private static final Map<UUID, SavedAnchor> ANCHORS = new HashMap<>();

    private static Boolean savedMovementCheck;
    private static long restoreMovementCheckAtTick = -1L;

    private ServerEditorSessions() {
    }

    /** The process-wide registry, keyed by player UUID. */
    public static EditorSessionRegistry registry() {
        return REGISTRY;
    }

    /** Hooks the session registry into the NeoForge server lifecycle. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            MinecraftServer server = event.getServer();
            long nowTick = server.getTickCount();
            List<EditorSession> expired = REGISTRY.purgeIdle(nowTick);
            for (EditorSession session : expired) {
                LOGGER.debug("Editor session expired (idle) for {} in {}",
                        session.playerId(), session.dimension());
                ServerPlayer online = server.getPlayerList().getPlayer(session.playerId());
                if (online != null) {
                    NeoForgeNetwork.sendInactive(online);
                }
            }
            if (!expired.isEmpty() && REGISTRY.isEmpty()) {
                maybeScheduleMovementCheckRestore(server);
            }
            if (REGISTRY.isEmpty()
                    && savedMovementCheck != null
                    && restoreMovementCheckAtTick >= 0L
                    && nowTick >= restoreMovementCheckAtTick) {
                restoreMovementCheckNow(server);
            }
        });

        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                restoreAnchor(player);
                ServerTelemetryManager.clearPlayer(player.getUUID());
                close(player.getUUID(), player.level().getServer());
                EditTaskScheduler.cancelPlayerQueue(player.getUUID());
                ServerHistoryStore.clearPlayer(player.getUUID());
                ServerClipboardStore.clearPlayer(player.getUUID());
                NeoForgeNetwork.clearPlayerTransfers(player.getUUID());
            }
        });

        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                ANCHORS.remove(player.getUUID());
                ServerTelemetryManager.clearPlayer(player.getUUID());
                if (close(player.getUUID(), player.level().getServer())) {
                    EditTaskScheduler.cancelPlayerQueue(player.getUUID());
                    ServerHistoryStore.clearPlayer(player.getUUID());
                    ServerClipboardStore.clearPlayer(player.getUUID());
                    NeoForgeNetwork.clearPlayerTransfers(player.getUUID());
                    NeoForgeNetwork.sendInactive(player);
                }
            }
        });

        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                ANCHORS.remove(player.getUUID());
            }
        });

        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> {
            ANCHORS.clear();
            REGISTRY.clear();
            EditTaskScheduler.clearAll();
            ServerClipboardStore.clearAll();
            NeoForgeNetwork.clearAllTransfers();
            restoreMovementCheckNow(event.getServer());
        });

        LOGGER.info("Editor session registry attached (max {} sessions, {} tick idle timeout)",
                REGISTRY.maxSessions(), REGISTRY.idleTimeoutTicks());
    }

    /**
     * Whether {@code player} may open an editor session (MC 26.2 {@code PermissionSet} API).
     */
    public static boolean mayEdit(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_MODERATOR);
    }

    /** Opens or refreshes an editor session for {@code player} if permitted and capacity allows. */
    public static boolean tryOpen(ServerPlayer player, long tick) {
        if (!mayEdit(player)) {
            LOGGER.debug("Refused editor session for {} (no permission)", player.getUUID());
            return false;
        }
        OpenResult result = REGISTRY.open(
                player.getUUID(),
                player.level().dimension().identifier().toString(),
                tick);
        if (result != OpenResult.FULL) {
            onSessionActive(player.level().getServer());
            return true;
        }
        return false;
    }

    /** Closes {@code playerId}'s session and schedules movement-check restoration if none remain. */
    public static boolean close(UUID playerId, MinecraftServer server) {
        boolean closed = REGISTRY.close(playerId);
        if (REGISTRY.isEmpty()) {
            maybeScheduleMovementCheckRestore(server);
        }
        return closed;
    }

    /** Refreshes activity timestamp for an active session. */
    public static boolean touch(UUID playerId, long tick) {
        return REGISTRY.touch(playerId, tick);
    }

    /**
     * Temporarily anchors {@code player} adjacent to {@code rawPos} (resolving multiblock cores),
     * triggers native block GUI opening so {@code stillValid} and mod sync packets pass, and
     * restores immediately if no container menu opened.
     */
    public static boolean openMachineGuiAnchored(ServerPlayer player, BlockPos rawPos) {
        if (player == null || rawPos == null) {
            return false;
        }
        ServerLevel level = player.level();
        if (!level.isLoaded(rawPos) || level.isOutsideBuildHeight(rawPos)) {
            return false;
        }
        BlockState rawState = level.getBlockState(rawPos);
        if (rawState.isAir()) {
            return false;
        }
        BlockPos corePos = ModCompatRegistry.resolveCorePos(level, rawPos, rawState);
        BlockState coreState = corePos.equals(rawPos) ? rawState : level.getBlockState(corePos);

        ANCHORS.computeIfAbsent(player.getUUID(), ignored -> new SavedAnchor(
                level.dimension(),
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYRot(),
                player.getXRot(),
                player.getAbilities().flying,
                player.getAbilities().mayfly));

        BlockPos anchor = findSafeAnchorPos(level, corePos);
        if (player.getAbilities().mayfly) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
        player.teleportTo(
                level,
                anchor.getX() + 0.5,
                anchor.getY(),
                anchor.getZ() + 0.5,
                Set.of(),
                player.getYRot(),
                player.getXRot(),
                false);

        coreState.useWithoutItem(
                level,
                player,
                new BlockHitResult(Vec3.atCenterOf(corePos), Direction.UP, corePos, false));
        if (player.containerMenu == player.inventoryMenu) {
            restoreAnchor(player);
            return false;
        }
        return true;
    }

    /** Restores {@code player}'s saved position & flight state after closing a remote machine GUI. */
    public static void restoreAnchor(ServerPlayer player) {
        if (player == null) {
            return;
        }
        SavedAnchor saved = ANCHORS.remove(player.getUUID());
        if (saved == null) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        ServerLevel targetLevel = server != null ? server.getLevel(saved.dimension()) : player.level();
        if (targetLevel == null) {
            targetLevel = player.level();
        }
        player.getAbilities().mayfly = saved.wasMayFly();
        player.getAbilities().flying = saved.wasFlying();
        player.onUpdateAbilities();
        player.teleportTo(
                targetLevel,
                saved.x(),
                saved.y(),
                saved.z(),
                Set.of(),
                saved.yRot(),
                saved.xRot(),
                false);
    }

    private static BlockPos findSafeAnchorPos(ServerLevel level, BlockPos corePos) {
        BlockPos[] candidates = {
                corePos.north(2),
                corePos.south(2),
                corePos.east(2),
                corePos.west(2),
                corePos.above(2)
        };
        for (BlockPos candidate : candidates) {
            if (!level.isOutsideBuildHeight(candidate)
                    && !level.getBlockState(candidate).blocksMotion()
                    && !level.getBlockState(candidate.above()).blocksMotion()) {
                return candidate;
            }
        }
        return corePos.above(2);
    }

    private static void onSessionActive(MinecraftServer server) {
        restoreMovementCheckAtTick = -1L;
        if (server == null || !Config.DISABLE_PLAYER_MOVEMENT_CHECK.getAsBoolean()) {
            return;
        }
        if (savedMovementCheck == null) {
            boolean previous = server.getGameRules().get(GameRules.PLAYER_MOVEMENT_CHECK);
            savedMovementCheck = previous;
            if (previous) {
                server.getGameRules().set(GameRules.PLAYER_MOVEMENT_CHECK, false, server);
                LOGGER.info("Editor session active: player_movement_check temporarily set to false (was {})",
                        previous);
            }
        }
    }

    private static void maybeScheduleMovementCheckRestore(MinecraftServer server) {
        if (server != null && savedMovementCheck != null && restoreMovementCheckAtTick < 0L) {
            restoreMovementCheckAtTick = server.getTickCount() + MOVEMENT_CHECK_RESTORE_GRACE_TICKS;
        }
    }

    private static void restoreMovementCheckNow(MinecraftServer server) {
        if (savedMovementCheck == null) {
            return;
        }
        boolean restore = savedMovementCheck;
        savedMovementCheck = null;
        restoreMovementCheckAtTick = -1L;
        if (server != null && server.getGameRules().get(GameRules.PLAYER_MOVEMENT_CHECK) != restore) {
            server.getGameRules().set(GameRules.PLAYER_MOVEMENT_CHECK, restore, server);
            LOGGER.info("Editor sessions closed: player_movement_check restored to {}", restore);
        }
    }
}
