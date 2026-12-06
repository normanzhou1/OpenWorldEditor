package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.core.world.ExecutionContext;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Time-sliced server-thread scheduler for {@link WorldEditJob} transactions.
 *
 * <p>Uses a per-tick wall-clock budget measured with {@link System#nanoTime()}: 8 ms normally,
 * automatically throttling down to 2 ms whenever the preceding server tick exceeded 40 ms
 * (protecting TPS and preventing Watchdog freezes on million-block edits).
 */
public final class EditTaskScheduler {

    private static final long NORMAL_BUDGET_NANOS = 8_000_000L;
    private static final long DEGRADED_BUDGET_NANOS = 2_000_000L;
    private static final long OVERLOAD_THRESHOLD_NANOS = 40_000_000L;

    private static final Map<UUID, Deque<WorldEditJob>> PLAYER_QUEUES = new HashMap<>();

    private static long tickStartedNanos;
    private static long lastTickDurationNanos;

    private EditTaskScheduler() {
    }

    /** Hooks the scheduler into NeoForge server ticks and shutdown. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre event) -> tickStartedNanos = System.nanoTime());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> {
            stepAll();
            if (tickStartedNanos != 0L) {
                lastTickDurationNanos = System.nanoTime() - tickStartedNanos;
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) -> clearAll());
    }

    /** Enqueues a selection fill transaction and steps synchronously within this tick's budget if idle. */
    public static void enqueueFill(
            ExecutionContext context,
            ServerLevel level,
            BlockBox box,
            BlockState targetState,
            String summary,
            WorldEditJob.CompletionListener listener) {
        enqueueFill(context, level, box, targetState, null, summary, listener);
    }

    /** Enqueues a selection fill transaction with optional per-cell compat NBT data. */
    public static void enqueueFill(
            ExecutionContext context,
            ServerLevel level,
            BlockBox box,
            BlockState targetState,
            CompoundTag fillCompatTag,
            String summary,
            WorldEditJob.CompletionListener listener) {
        WorldEditJob job = WorldEditJob.forFill(
                context, level, box, targetState, fillCompatTag, summary, listener);
        enqueue(context.playerId(), job);
    }

    /** Enqueues a datum-plane foundation planarize transaction. */
    public static void enqueuePlanarize(
            ExecutionContext context,
            ServerLevel level,
            BlockBox box,
            BlockState foundationState,
            PlanarizeOptions options,
            String summary,
            WorldEditJob.CompletionListener listener) {
        WorldEditJob job = WorldEditJob.forPlanarize(
                context, level, box, foundationState, options, summary, listener);
        enqueue(context.playerId(), job);
    }

    /** Enqueues a 2PC blueprint paste or atomic move transaction. */
    public static void enqueuePasteOrMove(
            ExecutionContext context,
            ServerLevel level,
            BlockPos destOrigin,
            PalettedVolume<BlockState, CompoundTag> pasteVolume,
            BlockBox clearSourceBox,
            boolean pasteAir,
            boolean keepExisting,
            String summary,
            WorldEditJob.CompletionListener listener) {
        enqueuePasteOrMove(context, level, destOrigin, pasteVolume, clearSourceBox, null,
                pasteAir, keepExisting, summary, listener);
    }

    /** Enqueues a 2PC blueprint paste or atomic move transaction with optional sparse move source. */
    public static void enqueuePasteOrMove(
            ExecutionContext context,
            ServerLevel level,
            BlockPos destOrigin,
            PalettedVolume<BlockState, CompoundTag> pasteVolume,
            BlockBox clearSourceBox,
            List<BlockPos> clearSourcePositions,
            boolean pasteAir,
            boolean keepExisting,
            String summary,
            WorldEditJob.CompletionListener listener) {
        WorldEditJob job = WorldEditJob.forPasteOrMove(
                context,
                level,
                destOrigin,
                pasteVolume,
                clearSourceBox,
                clearSourcePositions,
                pasteAir,
                keepExisting,
                summary,
                listener);
        enqueue(context.playerId(), job);
    }

    /** Enqueues a sparse-position block placement transaction (brush stroke or pipe route). */
    public static void enqueueSparseBlocks(
            ExecutionContext context,
            ServerLevel level,
            List<BlockPos> positions,
            BlockState targetState,
            CompoundTag compatTag,
            boolean forcePlace,
            String summary,
            WorldEditJob.CompletionListener listener) {
        WorldEditJob job = WorldEditJob.forSparseBlocks(
                context, level, positions, targetState, compatTag, forcePlace, summary, listener);
        enqueue(context.playerId(), job);
    }

    /** Enqueues a sparse multi-state route placement transaction (e.g. directional conveyors). */
    public static void enqueueSparseMultiStateBlocks(
            ExecutionContext context,
            ServerLevel level,
            List<BlockPos> positions,
            List<BlockState> perPositionStates,
            CompoundTag compatTag,
            boolean forcePlace,
            String summary,
            WorldEditJob.CompletionListener listener) {
        WorldEditJob job = WorldEditJob.forSparseMultiStateBlocks(
                context, level, positions, perPositionStates, compatTag, forcePlace, summary, listener);
        enqueue(context.playerId(), job);
    }

    /** Enqueues a multi-stamp blueprint brush stroke transaction. */
    public static void enqueueBlueprintStamps(
            ExecutionContext context,
            ServerLevel level,
            List<BlockPos> origins,
            PalettedVolume<BlockState, CompoundTag> stampVolume,
            boolean protectBlueprintAir,
            boolean forcePlace,
            String summary,
            WorldEditJob.CompletionListener listener) {
        WorldEditJob job = WorldEditJob.forBlueprintStamps(
                context, level, origins, stampVolume, protectBlueprintAir, forcePlace, summary, listener);
        enqueue(context.playerId(), job);
    }

    /** Enqueues a pre-built job (used by automated GameTests verifying fault rollback). */
    public static void enqueueCustomJob(WorldEditJob job) {
        enqueue(job.context().playerId(), job);
    }

    /** Enqueues an ordered batch of history replay transactions (undo or redo). */
    public static void enqueueReplayBatch(
            ExecutionContext context,
            ServerLevel level,
            List<BlockEditRecord> records,
            boolean undo,
            WorldEditJob.CompletionListener batchListener) {
        if (records.isEmpty()) {
            batchListener.onComplete(true, 0L, 0, 0L, "");
            return;
        }
        int[] totalAffected = {0};
        boolean[] aborted = {false};
        for (int i = 0; i < records.size(); i++) {
            BlockEditRecord record = records.get(i);
            boolean last = (i == records.size() - 1);
            WorldEditJob job = WorldEditJob.forReplay(context, level, record, undo,
                    (success, txId, affected, approxBytes, message) -> {
                        if (aborted[0]) {
                            return;
                        }
                        if (!success) {
                            aborted[0] = true;
                            cancelPlayerQueue(context.playerId());
                            batchListener.onComplete(false, txId, totalAffected[0], 0L, message);
                            return;
                        }
                        totalAffected[0] += affected;
                        if (last) {
                            batchListener.onComplete(true, 0L, totalAffected[0], 0L,
                                    (undo ? "撤销 " : "重做 ") + records.size() + " 项");
                        }
                    });
            enqueue(context.playerId(), job);
        }
    }

    private static void enqueue(UUID playerId, WorldEditJob job) {
        Deque<WorldEditJob> queue = PLAYER_QUEUES.computeIfAbsent(playerId, ignored -> new ArrayDeque<>());
        queue.addLast(job);
    }

    private static void stepAll() {
        if (PLAYER_QUEUES.isEmpty()) {
            return;
        }
        long budget = lastTickDurationNanos > OVERLOAD_THRESHOLD_NANOS
                ? DEGRADED_BUDGET_NANOS
                : NORMAL_BUDGET_NANOS;
        long deadline = System.nanoTime() + budget;

        Iterator<Map.Entry<UUID, Deque<WorldEditJob>>> it = PLAYER_QUEUES.entrySet().iterator();
        while (it.hasNext()) {
            Deque<WorldEditJob> queue = it.next().getValue();
            while (!queue.isEmpty()) {
                WorldEditJob head = queue.peekFirst();
                boolean done = head.step(deadline);
                if (!done) {
                    if (System.nanoTime() >= deadline) {
                        return;
                    }
                    break;
                }
                queue.pollFirst();
                if (System.nanoTime() >= deadline && !queue.isEmpty()) {
                    return;
                }
            }
            if (queue.isEmpty()) {
                it.remove();
            }
        }
    }

    /** Aborts and clears pending jobs for {@code playerId} (e.g. logout or rollback abort). */
    public static void cancelPlayerQueue(UUID playerId) {
        Deque<WorldEditJob> queue = PLAYER_QUEUES.remove(playerId);
        if (queue != null) {
            for (WorldEditJob job : queue) {
                job.abortAndReleaseTickets();
            }
            queue.clear();
        }
    }

    public static void clearAll() {
        for (Deque<WorldEditJob> queue : PLAYER_QUEUES.values()) {
            for (WorldEditJob job : queue) {
                job.abortAndReleaseTickets();
            }
        }
        PLAYER_QUEUES.clear();
        ServerHistoryStore.clearAll();
    }
}
