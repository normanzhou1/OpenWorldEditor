package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.core.world.ExecutionContext;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import com.norman.openworldeditor.engine.core.world.TerrainPlanarizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Six-phase, time-sliced Two-Phase Commit (2PC) world edit transaction:
 * {@code PRE_FLIGHT -> SNAPSHOT -> PHASE_A_SILENT_WRITE -> PHASE_B_ACTIVATE -> COMMIT / ROLLBACK}.
 *
 * <p>Combines Fast-Path direct chunk/palette updates for simple blocks with Controlled Lifecycle Path
 * (tag capture, drop-suppressed BE teardown, {@code loadStatic} + {@code addAndRegisterBlockEntity},
 * capability invalidation, and 1-block boundary shell awakening) for containers and tech blocks.
 */
public final class WorldEditJob {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");
    private static final Direction[] DIRECTIONS = Direction.values();

    public enum Phase {
        PRE_FLIGHT,
        SNAPSHOT,
        PHASE_A_SILENT_WRITE,
        PHASE_B_ACTIVATE,
        DONE
    }

    @FunctionalInterface
    public interface CompletionListener {
        void onComplete(boolean success, long txId, int affectedBlocks, long approxBytes, String errorMessage);
    }

    private record PlanarizeSpec(
            BlockState foundationState,
            PlanarizeOptions options,
            TerrainPlanarizer.BlockClassifier<BlockState> classifier) {
    }

    private final ExecutionContext context;
    private final ServerLevel level;
    private final BlockBox rawBox;
    private final BlockState fillTargetState;
    private final PlanarizeSpec planarizeSpec;
    private final BlockEditRecord replayRecord;
    private final boolean undo;
    private String resultSummary;
    private final CompletionListener listener;

    private Phase phase = Phase.PRE_FLIGHT;
    private BlockBox box;
    private PalettedVolume<BlockState, CompoundTag> beforeVolume;
    private PalettedVolume<BlockState, CompoundTag> afterVolume;
    private PalettedVolume<BlockState, CompoundTag> sourceVolume;

    private final Set<ChunkPos> ticketChunks = new LinkedHashSet<>();
    private final List<BlockPos> writeOrder = new ArrayList<>();
    private final List<BlockPos> lifecyclePositions = new ArrayList<>();
    private final List<BlockPos> boundaryShellPositions = new ArrayList<>();
    private final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();

    private int cursor;
    private int affectedBlocks;
    private int testFailAtPhaseACursor = -1;
    private boolean ticketsAcquired;
    private boolean finished;

    private WorldEditJob(
            ExecutionContext context,
            ServerLevel level,
            BlockBox rawBox,
            BlockState fillTargetState,
            PlanarizeSpec planarizeSpec,
            BlockEditRecord replayRecord,
            boolean undo,
            String summary,
            CompletionListener listener) {
        this.context = context;
        this.level = level;
        this.rawBox = rawBox;
        this.fillTargetState = fillTargetState;
        this.planarizeSpec = planarizeSpec;
        this.replayRecord = replayRecord;
        this.undo = undo;
        this.resultSummary = summary;
        this.listener = listener;
    }

    public static WorldEditJob forFill(
            ExecutionContext context,
            ServerLevel level,
            BlockBox rawBox,
            BlockState targetState,
            String summary,
            CompletionListener listener) {
        return new WorldEditJob(context, level, rawBox, targetState, null, null, false, summary, listener);
    }

    public static WorldEditJob forPlanarize(
            ExecutionContext context,
            ServerLevel level,
            BlockBox rawBox,
            BlockState foundationState,
            PlanarizeOptions options,
            String summary,
            CompletionListener listener) {
        return new WorldEditJob(
                context,
                level,
                rawBox,
                null,
                new PlanarizeSpec(foundationState, options, TerrainBlockClassifier.INSTANCE),
                null,
                false,
                summary,
                listener);
    }

    public static WorldEditJob forReplay(
            ExecutionContext context,
            ServerLevel level,
            BlockEditRecord record,
            boolean undo,
            CompletionListener listener) {
        return new WorldEditJob(context, level, record.box(), null, null, record, undo, record.summary(), listener);
    }

    /** Test-only fault injection hook causing an exception during Phase A at {@code failCursor}. */
    public WorldEditJob withTestFailAtPhaseACursor(int failCursor) {
        this.testFailAtPhaseACursor = failCursor;
        return this;
    }

    public ExecutionContext context() {
        return context;
    }

    public boolean isFinished() {
        return finished;
    }

    /**
     * Advances this job within {@code deadlineNanos} on the server thread.
     *
     * @return {@code true} once the job has committed, rolled back, or failed
     */
    public boolean step(long deadlineNanos) {
        if (finished) {
            return true;
        }
        try {
            while (!finished) {
                switch (phase) {
                    case PRE_FLIGHT -> runPreFlight();
                    case SNAPSHOT -> {
                        if (!runSnapshotSlice(deadlineNanos)) {
                            return false;
                        }
                    }
                    case PHASE_A_SILENT_WRITE -> {
                        if (!runPhaseASlice(deadlineNanos)) {
                            return false;
                        }
                    }
                    case PHASE_B_ACTIVATE -> {
                        if (!runPhaseBSlice(deadlineNanos)) {
                            return false;
                        }
                    }
                    case DONE -> {
                        commit();
                        return true;
                    }
                }
                if (System.nanoTime() >= deadlineNanos && phase != Phase.DONE) {
                    return false;
                }
            }
        } catch (Throwable failure) {
            LOGGER.error("2PC edit transaction failed during {}: {}", phase, failure.getMessage(), failure);
            rollbackBestEffort();
            finishFailure("Edit rolled back due to server error: " + failure.getMessage());
            return true;
        }
        return true;
    }

    /** Aborts the job on server stop and releases all chunk loading tickets. */
    public void abortAndReleaseTickets() {
        if (finished) {
            return;
        }
        releaseTickets();
        finished = true;
    }

    private void runPreFlight() {
        int clampedMinY = Math.max(level.getMinY(), rawBox.minY());
        int clampedMaxY = Math.min(level.getMaxY(), rawBox.maxY());
        if (clampedMinY > clampedMaxY) {
            finishFailure("Selection is completely outside world height bounds [" + level.getMinY() + ", " + level.getMaxY() + "]");
            return;
        }
        this.box = new BlockBox(
                rawBox.minX(), clampedMinY, rawBox.minZ(),
                rawBox.maxX(), clampedMaxY, rawBox.maxZ());

        int minChunkX = Math.floorDiv(box.minX() - 1, 16);
        int maxChunkX = Math.floorDiv(box.maxX() + 1, 16);
        int minChunkZ = Math.floorDiv(box.minZ() - 1, 16);
        int maxChunkZ = Math.floorDiv(box.maxZ() + 1, 16);
        ServerChunkCache chunkSource = level.getChunkSource();
        for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                ChunkPos cp = new ChunkPos(cx, cz);
                ticketChunks.add(cp);
                chunkSource.addTicketWithRadius(TicketType.PLAYER_LOADING, cp, 0);
            }
        }
        ticketsAcquired = true;

        for (ChunkPos cp : ticketChunks) {
            if (chunkSource.getChunk(cp.x(), cp.z(), ChunkStatus.FULL, true) == null) {
                throw new IllegalStateException("Chunk (" + cp.x() + ", " + cp.z() + ") failed to load FULL");
            }
        }

        // Chunk-aligned scan order keeps chunk lookups warm during snapshot and Phase A writes.
        int boxMinCX = Math.floorDiv(box.minX(), 16);
        int boxMaxCX = Math.floorDiv(box.maxX(), 16);
        int boxMinCZ = Math.floorDiv(box.minZ(), 16);
        int boxMaxCZ = Math.floorDiv(box.maxZ(), 16);
        for (int cz = boxMinCZ; cz <= boxMaxCZ; cz++) {
            int zStart = Math.max(box.minZ(), cz * 16);
            int zEnd = Math.min(box.maxZ(), cz * 16 + 15);
            for (int cx = boxMinCX; cx <= boxMaxCX; cx++) {
                int xStart = Math.max(box.minX(), cx * 16);
                int xEnd = Math.min(box.maxX(), cx * 16 + 15);
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    for (int z = zStart; z <= zEnd; z++) {
                        for (int x = xStart; x <= xEnd; x++) {
                            writeOrder.add(new BlockPos(x, y, z));
                        }
                    }
                }
            }
        }

        cursor = 0;
        if (replayRecord != null) {
            beforeVolume = replayRecord.beforeVolume();
            afterVolume = replayRecord.afterVolume();
            sourceVolume = undo ? beforeVolume : afterVolume;
            phase = Phase.PHASE_A_SILENT_WRITE;
        } else if (planarizeSpec != null) {
            beforeVolume = PalettedVolume.empty(
                    box.sizeX(), box.sizeY(), box.sizeZ(), Blocks.AIR.defaultBlockState());
            afterVolume = null;
            sourceVolume = null;
            phase = Phase.SNAPSHOT;
        } else {
            beforeVolume = PalettedVolume.empty(
                    box.sizeX(), box.sizeY(), box.sizeZ(), Blocks.AIR.defaultBlockState());
            afterVolume = PalettedVolume.empty(
                    box.sizeX(), box.sizeY(), box.sizeZ(), fillTargetState);
            sourceVolume = afterVolume;
            phase = Phase.SNAPSHOT;
        }
    }

    private boolean runSnapshotSlice(long deadlineNanos) {
        var registries = level.registryAccess();
        ServerChunkCache chunkSource = level.getChunkSource();
        int total = writeOrder.size();
        while (cursor < total) {
            BlockPos pos = writeOrder.get(cursor);
            LevelChunk chunk = getLoadedChunk(chunkSource, pos.getX() >> 4, pos.getZ() >> 4);
            BlockState oldState = chunk.getBlockState(pos);
            int lx = pos.getX() - box.minX();
            int ly = pos.getY() - box.minY();
            int lz = pos.getZ() - box.minZ();
            beforeVolume.set(lx, ly, lz, oldState);
            if (oldState.hasBlockEntity()) {
                BlockEntity be = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
                if (be != null) {
                    beforeVolume.putBlockEntity(lx, ly, lz, be.saveWithFullMetadata(registries));
                }
            }
            cursor++;
            if ((cursor & 255) == 0 && System.nanoTime() >= deadlineNanos) {
                return false;
            }
        }
        if (planarizeSpec != null) {
            TerrainPlanarizer.Plan<BlockState, CompoundTag> plan = TerrainPlanarizer.compute(
                    box,
                    beforeVolume,
                    Blocks.AIR.defaultBlockState(),
                    planarizeSpec.foundationState(),
                    planarizeSpec.options(),
                    planarizeSpec.classifier());
            afterVolume = plan.targetVolume();
            sourceVolume = afterVolume;
            resultSummary = resultSummary + "（清 " + plan.clearedBlocks()
                    + " / 填 " + plan.filledBlocks()
                    + (plan.skippedProtectedBlocks() > 0 ? " / 保护 " + plan.skippedProtectedBlocks() : "")
                    + "）";
        }
        cursor = 0;
        phase = Phase.PHASE_A_SILENT_WRITE;
        return true;
    }

    private boolean runPhaseASlice(long deadlineNanos) {
        int total = writeOrder.size();
        boolean[] slicedOut = {false};
        EditorTransactionContext.runSilent(() -> {
            ServerChunkCache chunkSource = level.getChunkSource();
            var registries = level.registryAccess();
            while (cursor < total) {
                if (testFailAtPhaseACursor >= 0 && cursor == testFailAtPhaseACursor) {
                    throw new IllegalStateException("Injected 2PC test failure at cursor " + cursor);
                }
                BlockPos pos = writeOrder.get(cursor);
                int lx = pos.getX() - box.minX();
                int ly = pos.getY() - box.minY();
                int lz = pos.getZ() - box.minZ();

                BlockState targetState;
                CompoundTag targetBeTag;
                if (replayRecord != null && !rawBox.equals(box)) {
                    int rx = pos.getX() - rawBox.minX();
                    int ry = pos.getY() - rawBox.minY();
                    int rz = pos.getZ() - rawBox.minZ();
                    targetState = sourceVolume.get(rx, ry, rz);
                    targetBeTag = sourceVolume.blockEntity(rx, ry, rz);
                } else {
                    targetState = sourceVolume.get(lx, ly, lz);
                    targetBeTag = sourceVolume.blockEntity(lx, ly, lz);
                }

                LevelChunk chunk = getLoadedChunk(chunkSource, pos.getX() >> 4, pos.getZ() >> 4);
                BlockState oldState = chunk.getBlockState(pos);
                boolean hasOldBe = oldState.hasBlockEntity();
                boolean changed;
                if (planarizeSpec != null) {
                    CompoundTag oldBeTag = beforeVolume.blockEntity(lx, ly, lz);
                    changed = oldState != targetState || !Objects.equals(oldBeTag, targetBeTag);
                } else {
                    changed = oldState != targetState || hasOldBe || targetBeTag != null;
                }

                if (changed) {
                    if (hasOldBe) {
                        chunk.removeBlockEntity(pos);
                    }
                    chunk.setBlockState(pos, targetState, Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                    if (targetBeTag != null && targetState.hasBlockEntity()) {
                        BlockEntity restored = BlockEntity.loadStatic(
                                pos, targetState, targetBeTag.copy(), registries);
                        if (restored != null) {
                            chunk.addAndRegisterBlockEntity(restored);
                            restored.setChanged();
                        }
                    }
                    chunkSource.blockChanged(pos);
                    affectedBlocks++;

                    if (BlockWriteClassifier.isLifecycleBlock(oldState)
                            || BlockWriteClassifier.isLifecycleBlock(targetState)
                            || targetBeTag != null) {
                        lifecyclePositions.add(pos);
                    }
                } else if (BlockWriteClassifier.isLifecycleBlock(targetState)) {
                    lifecyclePositions.add(pos);
                }

                cursor++;
                if ((cursor & 255) == 0 && System.nanoTime() >= deadlineNanos) {
                    slicedOut[0] = true;
                    return;
                }
            }
        });
        if (slicedOut[0]) {
            return false;
        }
        preparePhaseBShell();
        cursor = 0;
        phase = Phase.PHASE_B_ACTIVATE;
        return true;
    }

    private void preparePhaseBShell() {
        Set<BlockPos> shell = new LinkedHashSet<>();
        for (BlockPos pos : lifecyclePositions) {
            for (Direction dir : DIRECTIONS) {
                BlockPos nb = pos.relative(dir);
                if (!box.contains(nb.getX(), nb.getY(), nb.getZ()) && !level.isOutsideBuildHeight(nb)) {
                    shell.add(nb);
                }
            }
        }
        // Always include the outer 1-block boundary shell around the whole box when anything changed or connected.
        if (affectedBlocks > 0 || !lifecyclePositions.isEmpty()) {
            // Boundary pass along all 6 faces so neighboring fences/wires/pipes reconnect cleanly.
            int minX = box.minX(), minY = box.minY(), minZ = box.minZ();
            int maxX = box.maxX(), maxY = box.maxY(), maxZ = box.maxZ();
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    addIfInHeight(shell, minX - 1, y, z);
                    addIfInHeight(shell, maxX + 1, y, z);
                }
            }
            for (int y = minY; y <= maxY; y++) {
                for (int x = minX; x <= maxX; x++) {
                    addIfInHeight(shell, x, y, minZ - 1);
                    addIfInHeight(shell, x, y, maxZ + 1);
                }
            }
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    addIfInHeight(shell, x, minY - 1, z);
                    addIfInHeight(shell, x, maxY + 1, z);
                }
            }
        }
        boundaryShellPositions.addAll(shell);
    }

    private void addIfInHeight(Set<BlockPos> shell, int x, int y, int z) {
        if (!level.isOutsideBuildHeight(y)) {
            shell.add(new BlockPos(x, y, z));
        }
    }

    private boolean runPhaseBSlice(long deadlineNanos) {
        int lifecycleCount = lifecyclePositions.size();
        int total = lifecycleCount + boundaryShellPositions.size();
        boolean[] slicedOut = {false};

        EditorTransactionContext.runPhaseB(() -> {
            while (cursor < total) {
                if (cursor < lifecycleCount) {
                    awakenInteriorPosition(lifecyclePositions.get(cursor));
                } else {
                    awakenBoundaryPosition(boundaryShellPositions.get(cursor - lifecycleCount));
                }
                cursor++;
                if ((cursor & 127) == 0 && System.nanoTime() >= deadlineNanos) {
                    slicedOut[0] = true;
                    return;
                }
            }
        });

        if (slicedOut[0]) {
            return false;
        }
        phase = Phase.DONE;
        return true;
    }

    private void awakenInteriorPosition(BlockPos pos) {
        level.invalidateCapabilities(pos);
        BlockState state = level.getBlockState(pos);
        BlockState beforeShape = state;
        if (BlockWriteClassifier.isConnectingBlock(state)) {
            BlockState shaped = state;
            for (Direction dir : DIRECTIONS) {
                scratchPos.setWithOffset(pos, dir);
                if (!level.isOutsideBuildHeight(scratchPos)) {
                    BlockState nb = level.getBlockState(scratchPos);
                    BlockState next = shaped.updateShape(
                            level, level, pos, dir, scratchPos, nb, level.getRandom());
                    if (next.getBlock() == shaped.getBlock()) {
                        shaped = next;
                    }
                }
            }
            if (shaped != beforeShape) {
                LevelChunk chunk = getLoadedChunk(level.getChunkSource(), pos.getX() >> 4, pos.getZ() >> 4);
                chunk.setBlockState(pos, shaped, Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                state = shaped;
                if (replayRecord == null && afterVolume != null) {
                    afterVolume.set(pos.getX() - box.minX(), pos.getY() - box.minY(), pos.getZ() - box.minZ(), shaped);
                }
            }
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be != null) {
            be.setChanged();
        }
        level.sendBlockUpdated(pos, beforeShape, state, Block.UPDATE_CLIENTS);

        for (Direction dir : DIRECTIONS) {
            scratchPos.setWithOffset(pos, dir);
            if (!level.isOutsideBuildHeight(scratchPos)) {
                BlockState nb = level.getBlockState(scratchPos);
                if (!BlockWriteClassifier.isPhysicsFragile(nb) && nb.canSurvive(level, scratchPos)) {
                    nb.handleNeighborChanged(level, scratchPos.immutable(), state.getBlock(), null, false);
                }
            }
        }
    }

    private void awakenBoundaryPosition(BlockPos pos) {
        level.invalidateCapabilities(pos);
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || BlockWriteClassifier.isPhysicsFragile(state)) {
            return;
        }
        BlockState beforeShape = state;
        if (BlockWriteClassifier.isConnectingBlock(state)) {
            BlockState shaped = state;
            for (Direction dir : DIRECTIONS) {
                scratchPos.setWithOffset(pos, dir);
                if (!level.isOutsideBuildHeight(scratchPos)) {
                    BlockState nb = level.getBlockState(scratchPos);
                    BlockState next = shaped.updateShape(
                            level, level, pos, dir, scratchPos, nb, level.getRandom());
                    if (next.getBlock() == shaped.getBlock()) {
                        shaped = next;
                    }
                }
            }
            if (shaped != beforeShape) {
                LevelChunk chunk = getLoadedChunk(level.getChunkSource(), pos.getX() >> 4, pos.getZ() >> 4);
                chunk.setBlockState(pos, shaped, Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                state = shaped;
            }
            level.sendBlockUpdated(pos, beforeShape, state, Block.UPDATE_CLIENTS);
        }
        if (BlockWriteClassifier.isLifecycleBlock(state)) {
            state.handleNeighborChanged(level, pos, Blocks.AIR, null, false);
        }
    }

    private void commit() {
        releaseTickets();
        long txId = 0L;
        long bytes = 0L;
        if (replayRecord == null && beforeVolume != null && afterVolume != null) {
            txId = ServerHistoryStore.nextTxId();
            bytes = BlockEditRecord.estimateBytes(beforeVolume, afterVolume);
            BlockEditRecord record = new BlockEditRecord(
                    txId,
                    level.dimension().identifier().toString(),
                    box,
                    beforeVolume,
                    afterVolume,
                    resultSummary,
                    bytes);
            ServerHistoryStore.put(context.playerId(), record);
        }
        finished = true;
        if (listener != null) {
            listener.onComplete(true, txId, affectedBlocks, bytes, resultSummary);
        }
    }

    private void rollbackBestEffort() {
        if (beforeVolume == null || box == null) {
            releaseTickets();
            return;
        }
        try {
            EditorTransactionContext.runSilent(() -> {
                ServerChunkCache chunkSource = level.getChunkSource();
                var registries = level.registryAccess();
                int limit = Math.min(cursor, writeOrder.size());
                for (int i = limit - 1; i >= 0; i--) {
                    BlockPos pos = writeOrder.get(i);
                    int lx = pos.getX() - box.minX();
                    int ly = pos.getY() - box.minY();
                    int lz = pos.getZ() - box.minZ();
                    BlockState oldState = beforeVolume.get(lx, ly, lz);
                    CompoundTag oldTag = beforeVolume.blockEntity(lx, ly, lz);
                    LevelChunk chunk = getLoadedChunk(chunkSource, pos.getX() >> 4, pos.getZ() >> 4);
                    if (chunk.getBlockState(pos).hasBlockEntity()) {
                        chunk.removeBlockEntity(pos);
                    }
                    chunk.setBlockState(pos, oldState, Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                    if (oldTag != null && oldState.hasBlockEntity()) {
                        BlockEntity restored = BlockEntity.loadStatic(pos, oldState, oldTag.copy(), registries);
                        if (restored != null) {
                            chunk.addAndRegisterBlockEntity(restored);
                            restored.setChanged();
                        }
                    }
                    chunkSource.blockChanged(pos);
                }
            });
        } finally {
            releaseTickets();
        }
    }

    private void finishFailure(String reason) {
        releaseTickets();
        finished = true;
        if (listener != null) {
            listener.onComplete(false, 0L, 0, 0L, reason);
        }
    }

    private void releaseTickets() {
        if (!ticketsAcquired) {
            return;
        }
        ticketsAcquired = false;
        ServerChunkCache chunkSource = level.getChunkSource();
        for (ChunkPos cp : ticketChunks) {
            chunkSource.removeTicketWithRadius(TicketType.PLAYER_LOADING, cp, 0);
        }
        ticketChunks.clear();
    }

    private LevelChunk getLoadedChunk(ServerChunkCache chunkSource, int chunkX, int chunkZ) {
        LevelChunk chunk = chunkSource.getChunkNow(chunkX, chunkZ);
        if (chunk == null) {
            chunk = (LevelChunk) chunkSource.getChunk(chunkX, chunkZ, ChunkStatus.FULL, true);
        }
        if (chunk == null) {
            throw new IllegalStateException("Missing FULL chunk (" + chunkX + ", " + chunkZ + ")");
        }
        return chunk;
    }
}
