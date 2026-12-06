package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import com.norman.openworldeditor.network.protocol.MachineTelemetryPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Manages per-player machine telemetry subscriptions (max 4 targets) and pushes snapshots every
 * 10 ticks (0.5s) only when values change.
 */
public final class ServerTelemetryManager {

    public static final int MAX_SUBSCRIPTIONS = 4;
    private static final int POLL_INTERVAL_TICKS = 10;

    private static final Map<UUID, Map<BlockPos, MachineTelemetry>> SUBSCRIPTIONS = new HashMap<>();
    private static long tickCounter;

    private ServerTelemetryManager() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> clearAll());
    }

    public static void subscribe(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) {
            return;
        }
        Map<BlockPos, MachineTelemetry> map =
                SUBSCRIPTIONS.computeIfAbsent(player.getUUID(), ignored -> new LinkedHashMap<>());
        BlockPos immutable = pos.immutable();
        if (!map.containsKey(immutable) && map.size() >= MAX_SUBSCRIPTIONS) {
            var it = map.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        Optional<MachineTelemetry> collected = ServerMachineTelemetryCollector.collect(player.level(), immutable);
        if (collected.isPresent()) {
            map.put(immutable, collected.get());
            PacketDistributor.sendToPlayer(player,
                    new MachineTelemetryPayload(immutable.getX(), immutable.getY(), immutable.getZ(), true, collected.get()));
        } else {
            map.remove(immutable);
            PacketDistributor.sendToPlayer(player,
                    MachineTelemetryPayload.invalid(immutable.getX(), immutable.getY(), immutable.getZ()));
        }
    }

    public static void unsubscribe(UUID playerId, BlockPos pos) {
        Map<BlockPos, MachineTelemetry> map = SUBSCRIPTIONS.get(playerId);
        if (map != null && pos != null) {
            map.remove(pos);
            if (map.isEmpty()) {
                SUBSCRIPTIONS.remove(playerId);
            }
        }
    }

    public static void clearPlayer(UUID playerId) {
        SUBSCRIPTIONS.remove(playerId);
    }

    public static void clearAll() {
        SUBSCRIPTIONS.clear();
    }

    private static void tick(MinecraftServer server) {
        if (SUBSCRIPTIONS.isEmpty() || (++tickCounter % POLL_INTERVAL_TICKS) != 0) {
            return;
        }
        for (var entry : new ArrayListCopy<>(SUBSCRIPTIONS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                SUBSCRIPTIONS.remove(entry.getKey());
                continue;
            }
            ServerLevel level = player.level();
            Map<BlockPos, MachineTelemetry> map = entry.getValue();
            var it = map.entrySet().iterator();
            while (it.hasNext()) {
                var sub = it.next();
                BlockPos pos = sub.getKey();
                if (!level.isLoaded(pos)) {
                    continue;
                }
                Optional<MachineTelemetry> next = ServerMachineTelemetryCollector.collect(level, pos);
                if (next.isEmpty()) {
                    it.remove();
                    PacketDistributor.sendToPlayer(player,
                            MachineTelemetryPayload.invalid(pos.getX(), pos.getY(), pos.getZ()));
                } else if (!next.get().equals(sub.getValue())) {
                    sub.setValue(next.get());
                    PacketDistributor.sendToPlayer(player,
                            new MachineTelemetryPayload(pos.getX(), pos.getY(), pos.getZ(), true, next.get()));
                }
            }
        }
    }

    private static final class ArrayListCopy<T> extends java.util.ArrayList<T> {
        ArrayListCopy(java.util.Collection<? extends T> c) {
            super(c);
        }
    }
}
