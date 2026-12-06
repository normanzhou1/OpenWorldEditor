package com.norman.openworldeditor.engine.world;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Throttled per-chunk asynchronous relight & client-sync scheduler for fast-path world edits.
 *
 * <p>Avoids flooding {@link ThreadedLevelLightEngine} or recomputing hundreds of chunks in a single
 * tick. Dispatches at most {@link #MAX_DISPATCH_PER_TICK} chunks per tick (bounded by
 * {@link #MAX_IN_FLIGHT}) to refresh section emptiness, {@code skyLightSources}, and queued
 * {@code checkBlock} updates asynchronously, then sends {@link ClientboundLevelChunkWithLightPacket}
 * to tracking players once each chunk's pending light tasks complete.
 */
public final class ChunkLightSyncScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");
    private static final int MAX_DISPATCH_PER_TICK = 4;
    private static final int MAX_IN_FLIGHT = 6;

    private static final class LevelQueue {
        final Deque<ChunkPos> fifo = new ArrayDeque<>();
        final Set<ChunkPos> queued = new HashSet<>();
        final Map<ChunkPos, LongOpenHashSet> dirtyPositions = new HashMap<>();
    }

    private static final Map<ServerLevel, LevelQueue> QUEUES = new HashMap<>();
    private static final AtomicInteger IN_FLIGHT = new AtomicInteger();

    private ChunkLightSyncScheduler() {
    }

    /** Hooks the throttled chunk relight pump into NeoForge server tick & shutdown events. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> clearAll());
    }

    /** Enqueues touched chunks and their light-dirty positions for throttled async relight & sync. */
    public static void enqueue(
            ServerLevel level,
            Collection<ChunkPos> chunks,
            Map<ChunkPos, LongOpenHashSet> dirtyByChunk) {
        if (level == null || chunks == null || chunks.isEmpty()) {
            return;
        }
        LevelQueue queue = QUEUES.computeIfAbsent(level, ignored -> new LevelQueue());
        for (ChunkPos cp : chunks) {
            if (cp == null) {
                continue;
            }
            if (dirtyByChunk != null) {
                LongOpenHashSet src = dirtyByChunk.get(cp);
                if (src != null && !src.isEmpty()) {
                    queue.dirtyPositions.computeIfAbsent(cp, ignored -> new LongOpenHashSet()).addAll(src);
                }
            }
            if (queue.queued.add(cp)) {
                queue.fifo.addLast(cp);
            }
        }
    }

    /** True when {@code level} has no queued chunks and no relight tasks currently in flight. */
    public static boolean isIdle(ServerLevel level) {
        LevelQueue queue = QUEUES.get(level);
        return (queue == null || queue.fifo.isEmpty()) && IN_FLIGHT.get() <= 0;
    }

    public static void clearAll() {
        QUEUES.clear();
        IN_FLIGHT.set(0);
    }

    private static void tick(net.minecraft.server.MinecraftServer server) {
        if (QUEUES.isEmpty()) {
            return;
        }
        int dispatched = 0;
        Iterator<Map.Entry<ServerLevel, LevelQueue>> it = QUEUES.entrySet().iterator();
        while (it.hasNext() && dispatched < MAX_DISPATCH_PER_TICK && IN_FLIGHT.get() < MAX_IN_FLIGHT) {
            Map.Entry<ServerLevel, LevelQueue> entry = it.next();
            ServerLevel level = entry.getKey();
            LevelQueue queue = entry.getValue();
            if (queue.fifo.isEmpty()) {
                it.remove();
                continue;
            }
            while (!queue.fifo.isEmpty()
                    && dispatched < MAX_DISPATCH_PER_TICK
                    && IN_FLIGHT.get() < MAX_IN_FLIGHT) {
                ChunkPos cp = queue.fifo.pollFirst();
                queue.queued.remove(cp);
                LongOpenHashSet dirty = cp != null ? queue.dirtyPositions.remove(cp) : null;
                if (cp != null) {
                    dispatchChunk(level, cp, dirty);
                    dispatched++;
                }
            }
            if (queue.fifo.isEmpty()) {
                it.remove();
            }
        }
    }

    private static void dispatchChunk(ServerLevel level, ChunkPos cp, LongOpenHashSet dirty) {
        ServerChunkCache chunkSource = level.getChunkSource();
        LevelChunk chunk = chunkSource.getChunkNow(cp.x(), cp.z());
        if (chunk == null) {
            return;
        }
        var light = chunkSource.getLightEngine();
        for (int i = 0; i < chunk.getSectionsCount(); i++) {
            int sy = chunk.getSectionYFromSectionIndex(i);
            boolean empty = chunk.getSection(i).hasOnlyAir();
            light.updateSectionStatus(SectionPos.of(cp, sy), empty);
            chunkSource.onSectionEmptinessChanged(cp.x(), sy, cp.z(), empty);
        }
        chunk.initializeLightSources();

        if (dirty != null && !dirty.isEmpty()) {
            LongIterator it = dirty.iterator();
            while (it.hasNext()) {
                light.checkBlock(BlockPos.of(it.nextLong()));
            }
        }

        if (light instanceof ThreadedLevelLightEngine threadedLight) {
            IN_FLIGHT.incrementAndGet();
            CompletableFuture<?> fut = threadedLight.waitForPendingTasks(cp.x(), cp.z());
            threadedLight.tryScheduleUpdate();
            fut.whenComplete((ignored, err) -> {
                IN_FLIGHT.decrementAndGet();
                if (err != null) {
                    LOGGER.warn("Async relight failed for chunk {}: {}", cp, err.toString());
                }
                var server = level.getServer();
                if (server != null) {
                    server.execute(() -> sendChunkWithLight(level, cp));
                }
            });
        } else {
            sendChunkWithLight(level, cp);
        }
    }

    private static void sendChunkWithLight(ServerLevel level, ChunkPos cp) {
        ServerChunkCache chunkSource = level.getChunkSource();
        LevelChunk chunk = chunkSource.getChunkNow(cp.x(), cp.z());
        if (chunk == null) {
            return;
        }
        ClientboundLevelChunkWithLightPacket packet =
                new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
        for (ServerPlayer player : chunkSource.chunkMap.getPlayers(cp, false)) {
            player.connection.send(packet);
        }
    }
}
