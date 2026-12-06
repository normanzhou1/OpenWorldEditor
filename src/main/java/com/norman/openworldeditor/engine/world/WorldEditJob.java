package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.core.world.ExecutionContext;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import com.norman.openworldeditor.engine.core.world.TerrainPlanarizer;
import com.norman.openworldeditor.engine.world.compat.ModCompatBridge;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LightEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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

    private record PasteSpec(
            PalettedVolume<BlockState, CompoundTag> pasteVolume,
            BlockBox clearSourceBox,
            List<BlockPos> clearSourcePositions,
            boolean pasteAir,
            boolean keepExisting) {
    }

    private record SparseBlockSpec(
            List<BlockPos> positions,
            BlockState targetState,
            List<BlockState> perPositionStates,
            CompoundTag compatTag,
            boolean forcePlace) {
    }

    private record MultiStampSpec(
            List<BlockPos> origins,
            PalettedVolume<BlockState, CompoundTag> stampVolume,
            boolean protectBlueprintAir,
            boolean forcePlace) {
    }

    private final ExecutionContext context;
    private final ServerLevel level;
    private final BlockBox rawBox;
    private final BlockState fillTargetState;
    private final CompoundTag fillCompatTag;
    private final PlanarizeSpec planarizeSpec;
    private final PasteSpec pasteSpec;
    private final SparseBlockSpec sparseBlockSpec;
    private final MultiStampSpec multiStampSpec;
    private final BlockEditRecord replayRecord;
    private final boolean undo;
    private String resultSummary;
    private final CompletionListener listener;

    private Phase phase = Phase.PRE_FLIGHT;
    private BlockBox box;
    private BlockBox clearSourceBox;
    private PalettedVolume<BlockState, CompoundTag> beforeVolume;
    private PalettedVolume<BlockState, CompoundTag> afterVolume;
    private PalettedVolume<BlockState, CompoundTag> sourceBeforeVolume;
    private PalettedVolume<BlockState, CompoundTag> sourceVolume;
    private long[] touchedPositions;
    private long[] clearSourcePositionsArray;
    private LongOpenHashSet clearSourcePositionSet;

    private final Set<ChunkPos> ticketChunks = new LinkedHashSet<>();
    private final List<BlockPos> writeOrder = new ArrayList<>();
    private final List<BlockPos> sourceWriteOrder = new ArrayList<>();
    private final List<BlockPos> lifecyclePositions = new ArrayList<>();
    private final List<BlockPos> boundaryShellPositions = new ArrayList<>();
    private final Set<ChunkPos> fastPathChunks = new LinkedHashSet<>();
    private final Map<ChunkPos, LongOpenHashSet> fastPathLightDirty = new LinkedHashMap<>();
    private final Map<Long, ModCompatBridge.CellChange> compatChanges = new LinkedHashMap<>();
    private final BlockPos.MutableBlockPos scratchPos = new BlockPos.MutableBlockPos();

    private int cursor;
    private int sourceCursor;
    private int affectedBlocks;
    private int testFailAtPhaseACursor = -1;
    private boolean phaseBCompatPublished;
    private boolean ticketsAcquired;
    private boolean finished;

    private WorldEditJob(
            ExecutionContext context,
            ServerLevel level,
            BlockBox rawBox,
            BlockState fillTargetState,
            CompoundTag fillCompatTag,
            PlanarizeSpec planarizeSpec,
            PasteSpec pasteSpec,
            SparseBlockSpec sparseBlockSpec,
            MultiStampSpec multiStampSpec,
            BlockEditRecord replayRecord,
            boolean undo,
            String summary,
            CompletionListener listener) {
        this.context = context;
        this.level = level;
        this.rawBox = rawBox;
        this.fillTargetState = fillTargetState;
        this.fillCompatTag = fillCompatTag;
        this.planarizeSpec = planarizeSpec;
        this.pasteSpec = pasteSpec;
        this.sparseBlockSpec = sparseBlockSpec;
        this.multiStampSpec = multiStampSpec;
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
        return forFill(context, level, rawBox, targetState, null, summary, listener);
    }

    public static WorldEditJob forFill(
            ExecutionContext context,
            ServerLevel level,
            BlockBox rawBox,
            BlockState targetState,
            CompoundTag fillCompatTag,
            String summary,
            CompletionListener listener) {
        return new WorldEditJob(
                context, level, rawBox, targetState, fillCompatTag,
                null, null, null, null, null, false, summary, listener);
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
                null,
                new PlanarizeSpec(foundationState, options, TerrainBlockClassifier.INSTANCE),
                null,
                null,
                null,
                null,
                false,
                summary,
                listener);
    }

    public static WorldEditJob forPasteOrMove(
            ExecutionContext context,
            ServerLevel level,
            BlockPos destOrigin,
            PalettedVolume<BlockState, CompoundTag> pasteVolume,
            BlockBox clearSourceBox,
            boolean pasteAir,
            boolean keepExisting,
            String summary,
            CompletionListener listener) {
        return forPasteOrMove(context, level, destOrigin, pasteVolume, clearSourceBox, null,
                pasteAir, keepExisting, summary, listener);
    }

    public static WorldEditJob forPasteOrMove(
            ExecutionContext context,
            ServerLevel level,
            BlockPos destOrigin,
            PalettedVolume<BlockState, CompoundTag> pasteVolume,
            BlockBox clearSourceBox,
            List<BlockPos> clearSourcePositions,
            boolean pasteAir,
            boolean keepExisting,
            String summary,
            CompletionListener listener) {
        BlockBox destRaw = new BlockBox(
                destOrigin.getX(),
                destOrigin.getY(),
                destOrigin.getZ(),
                destOrigin.getX() + pasteVolume.sizeX() - 1,
                destOrigin.getY() + pasteVolume.sizeY() - 1,
                destOrigin.getZ() + pasteVolume.sizeZ() - 1);
        return new WorldEditJob(
                context,
                level,
                destRaw,
                null,
                null,
                null,
                new PasteSpec(pasteVolume, clearSourceBox, clearSourcePositions, pasteAir, keepExisting),
                null,
                null,
                null,
                false,
                summary,
                listener);
    }

    public static WorldEditJob forSparseBlocks(
            ExecutionContext context,
            ServerLevel level,
            List<BlockPos> positions,
            BlockState targetState,
            CompoundTag compatTag,
            boolean forcePlace,
            String summary,
            CompletionListener listener) {
        Objects.requireNonNull(positions, "positions");
        if (positions.isEmpty()) {
            throw new IllegalArgumentException("positions must not be empty");
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        List<BlockPos> copy = new ArrayList<>(positions.size());
        for (BlockPos p : positions) {
            BlockPos imm = p.immutable();
            copy.add(imm);
            minX = Math.min(minX, imm.getX());
            minY = Math.min(minY, imm.getY());
            minZ = Math.min(minZ, imm.getZ());
            maxX = Math.max(maxX, imm.getX());
            maxY = Math.max(maxY, imm.getY());
            maxZ = Math.max(maxZ, imm.getZ());
        }
        BlockBox bounds = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
        return new WorldEditJob(
                context,
                level,
                bounds,
                null,
                null,
                null,
                null,
                new SparseBlockSpec(List.copyOf(copy), targetState, null,
                        compatTag == null ? null : compatTag.copy(), forcePlace),
                null,
                null,
                false,
                summary,
                listener);
    }

    public static WorldEditJob forSparseMultiStateBlocks(
            ExecutionContext context,
            ServerLevel level,
            List<BlockPos> positions,
            List<BlockState> perPositionStates,
            CompoundTag compatTag,
            boolean forcePlace,
            String summary,
            CompletionListener listener) {
        Objects.requireNonNull(positions, "positions");
        Objects.requireNonNull(perPositionStates, "perPositionStates");
        if (positions.isEmpty() || positions.size() != perPositionStates.size()) {
            throw new IllegalArgumentException("positions and perPositionStates must be non-empty and equal size");
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        List<BlockPos> copy = new ArrayList<>(positions.size());
        for (BlockPos p : positions) {
            BlockPos imm = p.immutable();
            copy.add(imm);
            minX = Math.min(minX, imm.getX());
            minY = Math.min(minY, imm.getY());
            minZ = Math.min(minZ, imm.getZ());
            maxX = Math.max(maxX, imm.getX());
            maxY = Math.max(maxY, imm.getY());
            maxZ = Math.max(maxZ, imm.getZ());
        }
        BlockBox bounds = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
        return new WorldEditJob(
                context,
                level,
                bounds,
                null,
                null,
                null,
                null,
                new SparseBlockSpec(List.copyOf(copy), null, List.copyOf(perPositionStates),
                        compatTag == null ? null : compatTag.copy(), forcePlace),
                null,
                null,
                false,
                summary,
                listener);
    }

    public static WorldEditJob forBlueprintStamps(
            ExecutionContext context,
            ServerLevel level,
            List<BlockPos> origins,
            PalettedVolume<BlockState, CompoundTag> stampVolume,
            boolean protectBlueprintAir,
            boolean forcePlace,
            String summary,
            CompletionListener listener) {
        Objects.requireNonNull(origins, "origins");
        Objects.requireNonNull(stampVolume, "stampVolume");
        if (origins.isEmpty()) {
            throw new IllegalArgumentException("origins must not be empty");
        }
        int sx = stampVolume.sizeX();
        int sy = stampVolume.sizeY();
        int sz = stampVolume.sizeZ();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        List<BlockPos> copy = new ArrayList<>(origins.size());
        for (BlockPos o : origins) {
            BlockPos imm = o.immutable();
            copy.add(imm);
            minX = Math.min(minX, imm.getX());
            minY = Math.min(minY, imm.getY());
            minZ = Math.min(minZ, imm.getZ());
            maxX = Math.max(maxX, imm.getX() + sx - 1);
            maxY = Math.max(maxY, imm.getY() + sy - 1);
            maxZ = Math.max(maxZ, imm.getZ() + sz - 1);
        }
        BlockBox bounds = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
        return new WorldEditJob(
                context,
                level,
                bounds,
                null,
                null,
                null,
                null,
                null,
                new MultiStampSpec(List.copyOf(copy), stampVolume, protectBlueprintAir, forcePlace),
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
        return new WorldEditJob(
                context, level, record.box(), null, null, null, null, null, null,
                record, undo, record.summary(), listener);
    }

    /** Captures a sparse irregular subset of {@code rawBox} into a sanitized {@link PalettedVolume}. */
    public static PalettedVolume<BlockState, CompoundTag> captureSparseSelection(
            ServerLevel level, BlockBox rawBox, Set<BlockPos> mask, CopyStrategy strategy) {
        int clampedMinY = Math.max(level.getMinY(), rawBox.minY());
        int clampedMaxY = Math.min(level.getMaxY(), rawBox.maxY());
        BlockBox box = new BlockBox(
                rawBox.minX(), clampedMinY, rawBox.minZ(),
                rawBox.maxX(), clampedMaxY, rawBox.maxZ());
        PalettedVolume<BlockState, CompoundTag> volume = PalettedVolume.empty(
                box.sizeX(), box.sizeY(), box.sizeZ(), Blocks.AIR.defaultBlockState());
        if (mask == null || mask.isEmpty()) {
            return volume;
        }
        ServerChunkCache chunkSource = level.getChunkSource();
        var registries = level.registryAccess();
        Set<ChunkPos> tickets = new LinkedHashSet<>();
        try {
            for (BlockPos pos : mask) {
                if (!box.contains(pos.getX(), pos.getY(), pos.getZ())) {
                    continue;
                }
                ChunkPos cp = new ChunkPos(Math.floorDiv(pos.getX(), 16), Math.floorDiv(pos.getZ(), 16));
                if (tickets.add(cp)) {
                    chunkSource.addTicketWithRadius(TicketType.PLAYER_LOADING, cp, 0);
                }
            }
            for (ChunkPos cp : tickets) {
                if (chunkSource.getChunk(cp.x(), cp.z(), ChunkStatus.FULL, true) == null) {
                    throw new IllegalStateException("Missing FULL chunk during sparse capture");
                }
            }
            for (BlockPos pos : mask) {
                if (!box.contains(pos.getX(), pos.getY(), pos.getZ())) {
                    continue;
                }
                LevelChunk chunk = (LevelChunk) chunkSource.getChunk(
                        Math.floorDiv(pos.getX(), 16), Math.floorDiv(pos.getZ(), 16), ChunkStatus.FULL, true);
                if (chunk == null) {
                    continue;
                }
                BlockState state = chunk.getBlockState(pos);
                if (state.isAir()) {
                    continue;
                }
                int lx = pos.getX() - box.minX();
                int ly = pos.getY() - box.minY();
                int lz = pos.getZ() - box.minZ();
                volume.set(lx, ly, lz, state);
                CompoundTag tag = ModCompatRegistry.captureBlockData(
                        level, pos, state, chunk, registries, strategy);
                if (tag != null) {
                    volume.putBlockEntity(lx, ly, lz, tag);
                }
            }
        } finally {
            for (ChunkPos cp : tickets) {
                chunkSource.removeTicketWithRadius(TicketType.PLAYER_LOADING, cp, 0);
            }
        }
        return volume;
    }

    /** Captures a region into a sanitized {@link PalettedVolume} using temporary chunk tickets. */
    public static PalettedVolume<BlockState, CompoundTag> captureSelection(
            ServerLevel level, BlockBox rawBox, CopyStrategy strategy) {
        int clampedMinY = Math.max(level.getMinY(), rawBox.minY());
        int clampedMaxY = Math.min(level.getMaxY(), rawBox.maxY());
        BlockBox box = new BlockBox(
                rawBox.minX(), clampedMinY, rawBox.minZ(),
                rawBox.maxX(), clampedMaxY, rawBox.maxZ());
        PalettedVolume<BlockState, CompoundTag> volume = PalettedVolume.empty(
                box.sizeX(), box.sizeY(), box.sizeZ(), Blocks.AIR.defaultBlockState());

        ServerChunkCache chunkSource = level.getChunkSource();
        var registries = level.registryAccess();
        Set<ChunkPos> tickets = new LinkedHashSet<>();
        int minCX = Math.floorDiv(box.minX(), 16);
        int maxCX = Math.floorDiv(box.maxX(), 16);
        int minCZ = Math.floorDiv(box.minZ(), 16);
        int maxCZ = Math.floorDiv(box.maxZ(), 16);
        try {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                for (int cx = minCX; cx <= maxCX; cx++) {
                    ChunkPos cp = new ChunkPos(cx, cz);
                    tickets.add(cp);
                    chunkSource.addTicketWithRadius(TicketType.PLAYER_LOADING, cp, 0);
                }
            }
            for (ChunkPos cp : tickets) {
                LevelChunk chunk = (LevelChunk) chunkSource.getChunk(cp.x(), cp.z(), ChunkStatus.FULL, true);
                if (chunk == null) {
                    throw new IllegalStateException("Missing FULL chunk during capture");
                }
                int xStart = Math.max(box.minX(), cp.x() * 16);
                int xEnd = Math.min(box.maxX(), cp.x() * 16 + 15);
                int zStart = Math.max(box.minZ(), cp.z() * 16);
                int zEnd = Math.min(box.maxZ(), cp.z() * 16 + 15);
                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    int ly = y - box.minY();
                    for (int z = zStart; z <= zEnd; z++) {
                        int lz = z - box.minZ();
                        for (int x = xStart; x <= xEnd; x++) {
                            pos.set(x, y, z);
                            BlockState state = chunk.getBlockState(pos);
                            if (state.isAir()) {
                                continue;
                            }
                            int lx = x - box.minX();
                            volume.set(lx, ly, lz, state);
                            CompoundTag tag = ModCompatRegistry.captureBlockData(
                                    level, pos, state, chunk, registries, strategy);
                            if (tag != null) {
                                volume.putBlockEntity(lx, ly, lz, tag);
                            }
                        }
                    }
                }
            }
        } finally {
            for (ChunkPos cp : tickets) {
                chunkSource.removeTicketWithRadius(TicketType.PLAYER_LOADING, cp, 0);
            }
        }
        return volume;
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

        BlockBox rawSourceBox = replayRecord != null
                ? replayRecord.clearSourceBox()
                : (pasteSpec != null ? pasteSpec.clearSourceBox() : null);
        if (rawSourceBox != null) {
            int sMinY = Math.max(level.getMinY(), rawSourceBox.minY());
            int sMaxY = Math.min(level.getMaxY(), rawSourceBox.maxY());
            if (sMinY <= sMaxY) {
                this.clearSourceBox = new BlockBox(
                        rawSourceBox.minX(), sMinY, rawSourceBox.minZ(),
                        rawSourceBox.maxX(), sMaxY, rawSourceBox.maxZ());
            }
        }

        long[] rawSrcSparse = replayRecord != null
                ? replayRecord.clearSourcePositions()
                : (pasteSpec != null && pasteSpec.clearSourcePositions() != null
                        && !pasteSpec.clearSourcePositions().isEmpty()
                        ? collectSparsePositions(pasteSpec.clearSourcePositions(),
                                clearSourceBox != null ? clearSourceBox.minY() : level.getMinY(),
                                clearSourceBox != null ? clearSourceBox.maxY() : level.getMaxY())
                        : null);
        if (rawSrcSparse != null && rawSrcSparse.length > 0) {
            this.clearSourcePositionsArray = rawSrcSparse;
            this.clearSourcePositionSet = new LongOpenHashSet(rawSrcSparse);
        }

        ServerChunkCache chunkSource = level.getChunkSource();
        boolean useSparseReplay = replayRecord != null && replayRecord.touchedPositions() != null;
        if (useSparseReplay) {
            touchedPositions = replayRecord.touchedPositions();
            acquireSparseTicketsAndOrder(chunkSource, touchedPositions, writeOrder);
            if (clearSourcePositionsArray != null) {
                acquireSparseTicketsAndOrder(chunkSource, clearSourcePositionsArray, sourceWriteOrder);
            } else if (clearSourceBox != null) {
                acquireBoxTickets(chunkSource, clearSourceBox);
                appendChunkAlignedOrder(clearSourceBox, sourceWriteOrder);
            }
        } else if (sparseBlockSpec != null) {
            touchedPositions = collectSparsePositions(sparseBlockSpec.positions(), clampedMinY, clampedMaxY);
            acquireSparseTicketsAndOrder(chunkSource, touchedPositions, writeOrder);
        } else if (multiStampSpec != null) {
            touchedPositions = collectMultiStampPositions(
                    multiStampSpec.origins(), multiStampSpec.stampVolume(), clampedMinY, clampedMaxY);
            acquireSparseTicketsAndOrder(chunkSource, touchedPositions, writeOrder);
        } else {
            acquireBoxTickets(chunkSource, box);
            appendChunkAlignedOrder(box, writeOrder);
            if (clearSourcePositionsArray != null) {
                acquireSparseTicketsAndOrder(chunkSource, clearSourcePositionsArray, sourceWriteOrder);
            } else if (clearSourceBox != null) {
                acquireBoxTickets(chunkSource, clearSourceBox);
                appendChunkAlignedOrder(clearSourceBox, sourceWriteOrder);
            }
        }
        ticketsAcquired = true;

        for (ChunkPos cp : ticketChunks) {
            if (chunkSource.getChunk(cp.x(), cp.z(), ChunkStatus.FULL, true) == null) {
                throw new IllegalStateException("Chunk (" + cp.x() + ", " + cp.z() + ") failed to load FULL");
            }
        }

        cursor = 0;
        sourceCursor = 0;
        if (replayRecord != null) {
            beforeVolume = replayRecord.beforeVolume();
            afterVolume = replayRecord.afterVolume();
            sourceBeforeVolume = replayRecord.sourceBeforeVolume();
            sourceVolume = undo ? beforeVolume : afterVolume;
            phase = Phase.PHASE_A_SILENT_WRITE;
        } else if (planarizeSpec != null || pasteSpec != null || sparseBlockSpec != null || multiStampSpec != null) {
            beforeVolume = PalettedVolume.empty(
                    box.sizeX(), box.sizeY(), box.sizeZ(), Blocks.AIR.defaultBlockState());
            if (clearSourceBox != null) {
                sourceBeforeVolume = PalettedVolume.empty(
                        clearSourceBox.sizeX(), clearSourceBox.sizeY(), clearSourceBox.sizeZ(),
                        Blocks.AIR.defaultBlockState());
            }
            afterVolume = null;
            sourceVolume = null;
            phase = Phase.SNAPSHOT;
        } else {
            beforeVolume = PalettedVolume.empty(
                    box.sizeX(), box.sizeY(), box.sizeZ(), Blocks.AIR.defaultBlockState());
            afterVolume = PalettedVolume.empty(
                    box.sizeX(), box.sizeY(), box.sizeZ(), fillTargetState);
            if (fillCompatTag != null) {
                for (int y = 0; y < box.sizeY(); y++) {
                    for (int z = 0; z < box.sizeZ(); z++) {
                        for (int x = 0; x < box.sizeX(); x++) {
                            afterVolume.putBlockEntity(x, y, z, fillCompatTag);
                        }
                    }
                }
            }
            sourceVolume = afterVolume;
            phase = Phase.SNAPSHOT;
        }
    }

    private static long[] collectSparsePositions(List<BlockPos> positions, int minY, int maxY) {
        Set<Long> unique = new LinkedHashSet<>(positions.size());
        for (BlockPos p : positions) {
            if (p.getY() >= minY && p.getY() <= maxY) {
                unique.add(p.asLong());
            }
        }
        long[] result = new long[unique.size()];
        int idx = 0;
        for (long packed : unique) {
            result[idx++] = packed;
        }
        return result;
    }

    private static long[] collectMultiStampPositions(
            List<BlockPos> origins,
            PalettedVolume<BlockState, CompoundTag> stamp,
            int minY,
            int maxY) {
        int sx = stamp.sizeX();
        int sy = stamp.sizeY();
        int sz = stamp.sizeZ();
        Set<Long> unique = new LinkedHashSet<>(origins.size() * sx * sy * sz);
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        for (BlockPos origin : origins) {
            for (int ly = 0; ly < sy; ly++) {
                int wy = origin.getY() + ly;
                if (wy < minY || wy > maxY) {
                    continue;
                }
                for (int lz = 0; lz < sz; lz++) {
                    int wz = origin.getZ() + lz;
                    for (int lx = 0; lx < sx; lx++) {
                        scratch.set(origin.getX() + lx, wy, wz);
                        unique.add(scratch.asLong());
                    }
                }
            }
        }
        long[] result = new long[unique.size()];
        int idx = 0;
        for (long packed : unique) {
            result[idx++] = packed;
        }
        return result;
    }

    private void acquireSparseTicketsAndOrder(
            ServerChunkCache chunkSource,
            long[] packedPositions,
            List<BlockPos> out) {
        List<BlockPos> sorted = new ArrayList<>(packedPositions.length);
        for (long packed : packedPositions) {
            BlockPos pos = BlockPos.of(packed);
            sorted.add(pos);
            int minCX = Math.floorDiv(pos.getX() - 1, 16);
            int maxCX = Math.floorDiv(pos.getX() + 1, 16);
            int minCZ = Math.floorDiv(pos.getZ() - 1, 16);
            int maxCZ = Math.floorDiv(pos.getZ() + 1, 16);
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                for (int cx = minCX; cx <= maxCX; cx++) {
                    ChunkPos cp = new ChunkPos(cx, cz);
                    if (ticketChunks.add(cp)) {
                        chunkSource.addTicketWithRadius(TicketType.PLAYER_LOADING, cp, 0);
                    }
                }
            }
        }
        sorted.sort((a, b) -> {
            int byCZ = Integer.compare(a.getZ() >> 4, b.getZ() >> 4);
            if (byCZ != 0) return byCZ;
            int byCX = Integer.compare(a.getX() >> 4, b.getX() >> 4);
            if (byCX != 0) return byCX;
            int byY = Integer.compare(a.getY(), b.getY());
            if (byY != 0) return byY;
            int byZ = Integer.compare(a.getZ(), b.getZ());
            return byZ != 0 ? byZ : Integer.compare(a.getX(), b.getX());
        });
        out.addAll(sorted);
    }

    private void acquireBoxTickets(ServerChunkCache chunkSource, BlockBox targetBox) {
        int minChunkX = Math.floorDiv(targetBox.minX() - 1, 16);
        int maxChunkX = Math.floorDiv(targetBox.maxX() + 1, 16);
        int minChunkZ = Math.floorDiv(targetBox.minZ() - 1, 16);
        int maxChunkZ = Math.floorDiv(targetBox.maxZ() + 1, 16);
        for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                ChunkPos cp = new ChunkPos(cx, cz);
                if (ticketChunks.add(cp)) {
                    chunkSource.addTicketWithRadius(TicketType.PLAYER_LOADING, cp, 0);
                }
            }
        }
    }

    private static void appendChunkAlignedOrder(BlockBox targetBox, List<BlockPos> out) {
        int boxMinCX = Math.floorDiv(targetBox.minX(), 16);
        int boxMaxCX = Math.floorDiv(targetBox.maxX(), 16);
        int boxMinCZ = Math.floorDiv(targetBox.minZ(), 16);
        int boxMaxCZ = Math.floorDiv(targetBox.maxZ(), 16);
        for (int cz = boxMinCZ; cz <= boxMaxCZ; cz++) {
            int zStart = Math.max(targetBox.minZ(), cz * 16);
            int zEnd = Math.min(targetBox.maxZ(), cz * 16 + 15);
            for (int cx = boxMinCX; cx <= boxMaxCX; cx++) {
                int xStart = Math.max(targetBox.minX(), cx * 16);
                int xEnd = Math.min(targetBox.maxX(), cx * 16 + 15);
                for (int y = targetBox.minY(); y <= targetBox.maxY(); y++) {
                    for (int z = zStart; z <= zEnd; z++) {
                        for (int x = xStart; x <= xEnd; x++) {
                            out.add(new BlockPos(x, y, z));
                        }
                    }
                }
            }
        }
    }

    private boolean runSnapshotSlice(long deadlineNanos) {
        var registries = level.registryAccess();
        ServerChunkCache chunkSource = level.getChunkSource();
        int total = writeOrder.size();
        while (cursor < total) {
            captureCell(chunkSource, registries, writeOrder.get(cursor), box, beforeVolume);
            cursor++;
            if ((cursor & 255) == 0 && System.nanoTime() >= deadlineNanos) {
                return false;
            }
        }
        if (clearSourceBox != null && sourceBeforeVolume != null) {
            int srcTotal = sourceWriteOrder.size();
            while (sourceCursor < srcTotal) {
                captureCell(chunkSource, registries, sourceWriteOrder.get(sourceCursor), clearSourceBox, sourceBeforeVolume);
                sourceCursor++;
                if ((sourceCursor & 255) == 0 && System.nanoTime() >= deadlineNanos) {
                    return false;
                }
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
        } else if (pasteSpec != null) {
            afterVolume = composePasteAfterVolume();
            sourceVolume = afterVolume;
        } else if (sparseBlockSpec != null) {
            afterVolume = composeSparseBlocksAfterVolume();
            sourceVolume = afterVolume;
        } else if (multiStampSpec != null) {
            afterVolume = composeMultiStampAfterVolume();
            sourceVolume = afterVolume;
        }
        cursor = 0;
        sourceCursor = 0;
        phase = Phase.PHASE_A_SILENT_WRITE;
        return true;
    }

    private void captureCell(
            ServerChunkCache chunkSource,
            net.minecraft.core.HolderLookup.Provider registries,
            BlockPos pos,
            BlockBox targetBox,
            PalettedVolume<BlockState, CompoundTag> destVolume) {
        LevelChunk chunk = getLoadedChunk(chunkSource, pos.getX() >> 4, pos.getZ() >> 4);
        BlockState oldState = chunk.getBlockState(pos);
        int lx = pos.getX() - targetBox.minX();
        int ly = pos.getY() - targetBox.minY();
        int lz = pos.getZ() - targetBox.minZ();
        destVolume.set(lx, ly, lz, oldState);
        CompoundTag tag = ModCompatRegistry.captureBlockData(
                level, pos, oldState, chunk, registries, CopyStrategy.FULL_DATA);
        if (tag != null) {
            destVolume.putBlockEntity(lx, ly, lz, tag);
        }
    }

    private PalettedVolume<BlockState, CompoundTag> composeSparseBlocksAfterVolume() {
        PalettedVolume<BlockState, CompoundTag> out = beforeVolume.copy();
        List<BlockState> perPos = sparseBlockSpec.perPositionStates();
        CompoundTag compat = sparseBlockSpec.compatTag();
        boolean force = sparseBlockSpec.forcePlace();
        if (perPos != null) {
            List<BlockPos> origPositions = sparseBlockSpec.positions();
            for (int i = 0; i < origPositions.size(); i++) {
                BlockPos pos = origPositions.get(i);
                if (pos.getY() < box.minY() || pos.getY() > box.maxY()) {
                    continue;
                }
                BlockState target = perPos.get(i);
                int lx = pos.getX() - box.minX();
                int ly = pos.getY() - box.minY();
                int lz = pos.getZ() - box.minZ();
                BlockState existing = beforeVolume.get(lx, ly, lz);
                boolean reorientStartWaypoint = (i == 0 && existing.is(target.getBlock()));
                if (!force && !reorientStartWaypoint && !SoftReplaceableBlocks.isSoftReplaceable(existing)) {
                    continue;
                }
                out.set(lx, ly, lz, target);
                if (compat != null && !target.isAir()
                        && (target.hasBlockEntity() || ModCompatRegistry.hasCompatData(compat))) {
                    out.putBlockEntity(lx, ly, lz, compat.copy());
                } else {
                    out.removeBlockEntity(lx, ly, lz);
                }
            }
            return out;
        }
        BlockState target = sparseBlockSpec.targetState();
        for (BlockPos pos : writeOrder) {
            int lx = pos.getX() - box.minX();
            int ly = pos.getY() - box.minY();
            int lz = pos.getZ() - box.minZ();
            BlockState existing = beforeVolume.get(lx, ly, lz);
            if (!force && !SoftReplaceableBlocks.isSoftReplaceable(existing)) {
                continue;
            }
            out.set(lx, ly, lz, target);
            if (compat != null && !target.isAir()
                    && (target.hasBlockEntity() || ModCompatRegistry.hasCompatData(compat))) {
                out.putBlockEntity(lx, ly, lz, compat.copy());
            } else {
                out.removeBlockEntity(lx, ly, lz);
            }
        }
        return out;
    }

    private PalettedVolume<BlockState, CompoundTag> composeMultiStampAfterVolume() {
        PalettedVolume<BlockState, CompoundTag> out = beforeVolume.copy();
        PalettedVolume<BlockState, CompoundTag> src = multiStampSpec.stampVolume();
        int sx = src.sizeX();
        int sy = src.sizeY();
        int sz = src.sizeZ();
        boolean protectAir = multiStampSpec.protectBlueprintAir();
        boolean force = multiStampSpec.forcePlace();

        int placed = 0;
        int skipped = 0;
        for (BlockPos origin : multiStampSpec.origins()) {
            if (!force) {
                boolean conflict = false;
                for (int ly = 0; ly < sy && !conflict; ly++) {
                    int wy = origin.getY() + ly;
                    if (wy < box.minY() || wy > box.maxY()) {
                        continue;
                    }
                    int by = wy - box.minY();
                    for (int lz = 0; lz < sz && !conflict; lz++) {
                        int bz = origin.getZ() + lz - box.minZ();
                        for (int lx = 0; lx < sx; lx++) {
                            int bx = origin.getX() + lx - box.minX();
                            BlockState stampState = src.get(lx, ly, lz);
                            if (!protectAir && stampState.isAir()) {
                                continue;
                            }
                            if (!SoftReplaceableBlocks.isSoftReplaceable(out.get(bx, by, bz))) {
                                conflict = true;
                                break;
                            }
                        }
                    }
                }
                if (conflict) {
                    skipped++;
                    continue;
                }
            }

            for (int ly = 0; ly < sy; ly++) {
                int wy = origin.getY() + ly;
                if (wy < box.minY() || wy > box.maxY()) {
                    continue;
                }
                int by = wy - box.minY();
                for (int lz = 0; lz < sz; lz++) {
                    int bz = origin.getZ() + lz - box.minZ();
                    for (int lx = 0; lx < sx; lx++) {
                        int bx = origin.getX() + lx - box.minX();
                        BlockState stampState = src.get(lx, ly, lz);
                        if (!protectAir && stampState.isAir()) {
                            continue;
                        }
                        out.set(bx, by, bz, stampState);
                        CompoundTag tag = src.blockEntity(lx, ly, lz);
                        if (tag != null && !stampState.isAir()
                                && (stampState.hasBlockEntity() || ModCompatRegistry.hasCompatData(tag))) {
                            out.putBlockEntity(bx, by, bz, tag.copy());
                        } else {
                            out.removeBlockEntity(bx, by, bz);
                        }
                    }
                }
            }
            placed++;
        }
        if (skipped > 0) {
            resultSummary = resultSummary + "（放 " + placed + " / 避让冲突 " + skipped + "）";
        }
        return out;
    }

    private PalettedVolume<BlockState, CompoundTag> composePasteAfterVolume() {
        PalettedVolume<BlockState, CompoundTag> out = beforeVolume.copy();
        PalettedVolume<BlockState, CompoundTag> src = pasteSpec.pasteVolume();
        int yOffset = box.minY() - rawBox.minY();
        for (int ly = 0; ly < box.sizeY(); ly++) {
            int wy = box.minY() + ly;
            int ry = ly + yOffset;
            for (int lz = 0; lz < box.sizeZ(); lz++) {
                int wz = box.minZ() + lz;
                for (int lx = 0; lx < box.sizeX(); lx++) {
                    int wx = box.minX() + lx;
                    boolean inClearedSource = isInClearedSource(wx, wy, wz);
                    BlockState existing = inClearedSource
                            ? Blocks.AIR.defaultBlockState()
                            : beforeVolume.get(lx, ly, lz);
                    BlockState pasteState = src.get(lx, ry, lz);
                    CompoundTag pasteTag = src.blockEntity(lx, ry, lz);

                    if (!pasteSpec.pasteAir() && pasteState.isAir()) {
                        if (inClearedSource) {
                            out.set(lx, ly, lz, Blocks.AIR.defaultBlockState());
                            out.removeBlockEntity(lx, ly, lz);
                        }
                        continue;
                    }
                    if (pasteSpec.keepExisting() && !inClearedSource && !existing.isAir()) {
                        continue;
                    }
                    out.set(lx, ly, lz, pasteState);
                    if (pasteTag != null && !pasteState.isAir()
                            && (pasteState.hasBlockEntity() || ModCompatRegistry.hasCompatData(pasteTag))) {
                        out.putBlockEntity(lx, ly, lz, pasteTag.copy());
                    } else {
                        out.removeBlockEntity(lx, ly, lz);
                    }
                }
            }
        }
        return out;
    }

    private boolean runPhaseASlice(long deadlineNanos) {
        boolean[] slicedOut = {false};
        boolean clearSourceFirst = clearSourceBox != null && !undo;
        boolean restoreSourceAfter = clearSourceBox != null && undo;

        EditorTransactionContext.runSilent(() -> {
            ServerChunkCache chunkSource = level.getChunkSource();
            var registries = level.registryAccess();

            if (clearSourceFirst && sourceCursor < sourceWriteOrder.size()) {
                if (!clearSourceRange(chunkSource, deadlineNanos)) {
                    slicedOut[0] = true;
                    return;
                }
            }

            if (cursor < writeOrder.size()) {
                if (!writePrimaryRange(chunkSource, registries, deadlineNanos)) {
                    slicedOut[0] = true;
                    return;
                }
            }

            if (restoreSourceAfter && sourceCursor < sourceWriteOrder.size()) {
                if (!restoreVolumeSlice(chunkSource, registries, sourceWriteOrder,
                        clearSourceBox, sourceBeforeVolume, true, deadlineNanos)) {
                    slicedOut[0] = true;
                    return;
                }
            }
        });
        if (slicedOut[0]) {
            return false;
        }
        flushFastPathChunks(level.getChunkSource());
        preparePhaseBShell();
        cursor = 0;
        sourceCursor = 0;
        phase = Phase.PHASE_B_ACTIVATE;
        return true;
    }

    private boolean clearSourceRange(ServerChunkCache chunkSource, long deadlineNanos) {
        int total = sourceWriteOrder.size();
        BlockState air = Blocks.AIR.defaultBlockState();
        while (sourceCursor < total) {
            BlockPos pos = sourceWriteOrder.get(sourceCursor);
            LevelChunk chunk = getLoadedChunk(chunkSource, pos.getX() >> 4, pos.getZ() >> 4);
            BlockState oldState = chunk.getBlockState(pos);
            if (!oldState.isAir() || oldState.hasBlockEntity()) {
                boolean hasOldBe = oldState.hasBlockEntity()
                        || chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) != null;
                if (isFastPathEligible(oldState, air, hasOldBe, null)) {
                    writeFastPathBlock(chunkSource, chunk, pos, oldState, air);
                    affectedBlocks++;
                } else {
                    recordCompatChange(compatChanges, pos, oldState, air, null);
                    if (oldState.hasBlockEntity()) {
                        chunk.removeBlockEntity(pos);
                    }
                    chunk.setBlockState(pos, air, Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                    chunkSource.blockChanged(pos);
                    affectedBlocks++;
                    if (BlockWriteClassifier.isLifecycleBlock(oldState)) {
                        lifecyclePositions.add(pos);
                    }
                }
            }
            sourceCursor++;
            if ((sourceCursor & 255) == 0 && System.nanoTime() >= deadlineNanos) {
                return false;
            }
        }
        return true;
    }

    private boolean writePrimaryRange(
            ServerChunkCache chunkSource,
            net.minecraft.core.HolderLookup.Provider registries,
            long deadlineNanos) {
        int total = writeOrder.size();
        while (cursor < total) {
            if (testFailAtPhaseACursor >= 0 && cursor == testFailAtPhaseACursor) {
                throw new IllegalStateException("Injected 2PC test failure at cursor " + cursor);
            }
            BlockPos pos = writeOrder.get(cursor);
            boolean inClearedSource = isInClearedSource(pos.getX(), pos.getY(), pos.getZ());
            if (undo && inClearedSource) {
                cursor++;
                if ((cursor & 255) == 0 && System.nanoTime() >= deadlineNanos) {
                    return false;
                }
                continue;
            }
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
            } else if (pasteSpec != null || sparseBlockSpec != null || multiStampSpec != null
                    || (replayRecord != null && replayRecord.sourceBeforeVolume() != null)) {
                CompoundTag oldBeTag = (!undo && inClearedSource)
                        ? null
                        : (undo ? afterVolume.blockEntity(lx, ly, lz) : beforeVolume.blockEntity(lx, ly, lz));
                changed = oldState != targetState || !Objects.equals(oldBeTag, targetBeTag);
            } else {
                changed = oldState != targetState || hasOldBe || targetBeTag != null;
            }

            if (changed) {
                if (isFastPathEligible(oldState, targetState, hasOldBe, targetBeTag)) {
                    writeFastPathBlock(chunkSource, chunk, pos, oldState, targetState);
                    affectedBlocks++;
                } else {
                    recordCompatChange(compatChanges, pos, oldState, targetState, targetBeTag);
                    if (hasOldBe) {
                        chunk.removeBlockEntity(pos);
                    }
                    chunk.setBlockState(pos, targetState, Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                    boolean deferredToCompat = ModCompatRegistry.owns(targetState)
                            && ModCompatRegistry.hasCompatData(targetBeTag);
                    if (targetState.hasBlockEntity()) {
                        if (targetBeTag != null && !deferredToCompat) {
                            BlockEntity restored = BlockEntity.loadStatic(
                                    pos, targetState, targetBeTag.copy(), registries);
                            if (restored != null) {
                                chunk.addAndRegisterBlockEntity(restored);
                                restored.setChanged();
                            }
                        } else {
                            ensureChunkBlockEntity(chunk, pos, targetState);
                        }
                    }
                    chunkSource.blockChanged(pos);
                    affectedBlocks++;

                    if (BlockWriteClassifier.isLifecycleBlock(oldState)
                            || BlockWriteClassifier.isLifecycleBlock(targetState)
                            || targetBeTag != null) {
                        lifecyclePositions.add(pos);
                    }
                }
            } else if (BlockWriteClassifier.isLifecycleBlock(targetState)) {
                if (ModCompatRegistry.owns(targetState) && isTargetedPasteCell(lx, ly, lz, inClearedSource)) {
                    recordCompatChange(compatChanges, pos, oldState, targetState, targetBeTag);
                }
                lifecyclePositions.add(pos);
            }

            cursor++;
            if ((cursor & 255) == 0 && System.nanoTime() >= deadlineNanos) {
                return false;
            }
        }
        return true;
    }

    private boolean restoreVolumeSlice(
            ServerChunkCache chunkSource,
            net.minecraft.core.HolderLookup.Provider registries,
            List<BlockPos> order,
            BlockBox regionBox,
            PalettedVolume<BlockState, CompoundTag> snapshot,
            boolean trackSourceCursor,
            long deadlineNanos) {
        int total = order.size();
        int idx = trackSourceCursor ? sourceCursor : 0;
        while (idx < total) {
            BlockPos pos = order.get(idx);
            writeSnapshotCell(chunkSource, registries, pos, regionBox, snapshot, true, compatChanges);
            idx++;
            if (trackSourceCursor) {
                sourceCursor = idx;
            }
            if ((idx & 255) == 0 && System.nanoTime() >= deadlineNanos) {
                return false;
            }
        }
        return true;
    }

    private void writeSnapshotCell(
            ServerChunkCache chunkSource,
            net.minecraft.core.HolderLookup.Provider registries,
            BlockPos pos,
            BlockBox regionBox,
            PalettedVolume<BlockState, CompoundTag> snapshot,
            boolean collectLifecycle,
            Map<Long, ModCompatBridge.CellChange> changeSink) {
        int lx = pos.getX() - regionBox.minX();
        int ly = pos.getY() - regionBox.minY();
        int lz = pos.getZ() - regionBox.minZ();
        BlockState oldState = snapshot.get(lx, ly, lz);
        CompoundTag oldTag = snapshot.blockEntity(lx, ly, lz);
        LevelChunk chunk = getLoadedChunk(chunkSource, pos.getX() >> 4, pos.getZ() >> 4);
        BlockState liveState = chunk.getBlockState(pos);
        boolean hasLiveBe = liveState.hasBlockEntity()
                || chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) != null;
        if (isFastPathEligible(liveState, oldState, hasLiveBe, oldTag)) {
            if (liveState != oldState) {
                writeFastPathBlock(chunkSource, chunk, pos, liveState, oldState);
            }
            if (collectLifecycle) {
                affectedBlocks++;
            }
            return;
        }
        if (changeSink != null && (liveState != oldState || liveState.hasBlockEntity() || oldTag != null
                || ModCompatRegistry.owns(liveState) || ModCompatRegistry.owns(oldState))) {
            recordCompatChange(changeSink, pos, liveState, oldState, oldTag);
        }
        if (liveState.hasBlockEntity()) {
            chunk.removeBlockEntity(pos);
        }
        chunk.setBlockState(pos, oldState, Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        boolean deferredToCompat = ModCompatRegistry.owns(oldState) && ModCompatRegistry.hasCompatData(oldTag);
        if (oldState.hasBlockEntity()) {
            if (oldTag != null && !deferredToCompat) {
                BlockEntity restored = BlockEntity.loadStatic(pos, oldState, oldTag.copy(), registries);
                if (restored != null) {
                    chunk.addAndRegisterBlockEntity(restored);
                    restored.setChanged();
                }
            } else {
                ensureChunkBlockEntity(chunk, pos, oldState);
            }
        }
        chunkSource.blockChanged(pos);
        if (collectLifecycle) {
            affectedBlocks++;
            if (BlockWriteClassifier.isLifecycleBlock(liveState)
                    || BlockWriteClassifier.isLifecycleBlock(oldState)
                    || oldTag != null) {
                lifecyclePositions.add(pos);
            }
        }
    }

    private static boolean isFastPathEligible(
            BlockState oldState,
            BlockState targetState,
            boolean hasOldBe,
            CompoundTag targetBeTag) {
        return !hasOldBe
                && targetBeTag == null
                && BlockWriteClassifier.isOrdinaryBlock(oldState)
                && BlockWriteClassifier.isOrdinaryBlock(targetState);
    }

    private void writeFastPathBlock(
            ServerChunkCache chunkSource,
            LevelChunk chunk,
            BlockPos pos,
            BlockState oldState,
            BlockState targetState) {
        int sectionIdx = chunk.getSectionIndex(pos.getY());
        LevelChunkSection section = chunk.getSection(sectionIdx);
        section.setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, targetState, false);
        ChunkPos cp = chunk.getPos();
        fastPathChunks.add(cp);
        if (LightEngine.hasDifferentLightProperties(oldState, targetState)) {
            fastPathLightDirty.computeIfAbsent(cp, ignored -> new LongOpenHashSet()).add(pos.asLong());
        }
    }

    private void flushFastPathChunks(ServerChunkCache chunkSource) {
        if (fastPathChunks.isEmpty()) {
            return;
        }
        List<ChunkPos> chunks = new ArrayList<>(fastPathChunks);
        fastPathChunks.clear();
        Map<ChunkPos, LongOpenHashSet> dirtyCopy = new LinkedHashMap<>(fastPathLightDirty);
        fastPathLightDirty.clear();
        EnumSet<Heightmap.Types> heightmaps = EnumSet.of(
                Heightmap.Types.MOTION_BLOCKING,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Types.OCEAN_FLOOR,
                Heightmap.Types.WORLD_SURFACE);
        for (ChunkPos cp : chunks) {
            LevelChunk chunk = getLoadedChunk(chunkSource, cp.x(), cp.z());
            Heightmap.primeHeightmaps(chunk, heightmaps);
            chunk.markUnsaved();
            chunk.initializeLightSources();
        }
        ChunkLightSyncScheduler.enqueue(level, chunks, dirtyCopy);
    }

    private static void ensureChunkBlockEntity(LevelChunk chunk, BlockPos pos, BlockState state) {
        if (state.hasBlockEntity()
                && state.getBlock() instanceof EntityBlock entityBlock
                && chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK) == null) {
            BlockEntity created = entityBlock.newBlockEntity(pos, state);
            if (created != null) {
                chunk.addAndRegisterBlockEntity(created);
            }
        }
    }

    private boolean isTargetedPasteCell(int lx, int ly, int lz, boolean inClearedSource) {
        if (pasteSpec == null) {
            return true;
        }
        int ry = ly + (box.minY() - rawBox.minY());
        BlockState srcState = pasteSpec.pasteVolume().get(lx, ry, lz);
        if (!pasteSpec.pasteAir() && (srcState == null || srcState.isAir())) {
            return false;
        }
        if (pasteSpec.keepExisting() && !inClearedSource) {
            BlockState existing = beforeVolume.get(lx, ly, lz);
            return existing == null || existing.isAir();
        }
        return true;
    }

    private static void recordCompatChange(
            Map<Long, ModCompatBridge.CellChange> sink,
            BlockPos pos,
            BlockState oldState,
            BlockState newState,
            CompoundTag placedTag) {
        long key = pos.asLong();
        ModCompatBridge.CellChange prev = sink.get(key);
        BlockState initialOld = prev != null ? prev.oldState() : oldState;
        CompoundTag tagCopy = placedTag != null ? placedTag.copy() : null;
        sink.put(key, new ModCompatBridge.CellChange(pos.immutable(), initialOld, newState, tagCopy));
    }

    private void preparePhaseBShell() {
        Set<BlockPos> shell = new LinkedHashSet<>();
        for (BlockPos pos : lifecyclePositions) {
            for (Direction dir : DIRECTIONS) {
                BlockPos nb = pos.relative(dir);
                boolean insideDest = box.contains(nb.getX(), nb.getY(), nb.getZ());
                boolean insideSrc = isInClearedSource(nb.getX(), nb.getY(), nb.getZ());
                if (!insideDest && !insideSrc && !level.isOutsideBuildHeight(nb)) {
                    shell.add(nb);
                }
            }
        }
        // Always include the outer 1-block boundary shell around affected boxes (or sparse positions).
        if (affectedBlocks > 0 || !lifecyclePositions.isEmpty()) {
            if (touchedPositions != null) {
                Set<Long> touchedSet = new LinkedHashSet<>(touchedPositions.length);
                for (long packed : touchedPositions) {
                    touchedSet.add(packed);
                }
                for (long packed : touchedPositions) {
                    BlockPos pos = BlockPos.of(packed);
                    for (Direction dir : DIRECTIONS) {
                        BlockPos nb = pos.relative(dir);
                        if (!level.isOutsideBuildHeight(nb) && !touchedSet.contains(nb.asLong())) {
                            shell.add(nb);
                        }
                    }
                }
            } else {
                addBoxOuterShell(shell, box);
                if (clearSourceBox != null) {
                    addBoxOuterShell(shell, clearSourceBox);
                }
            }
        }
        boundaryShellPositions.addAll(shell);
    }

    private void addBoxOuterShell(Set<BlockPos> shell, BlockBox targetBox) {
        int minX = targetBox.minX(), minY = targetBox.minY(), minZ = targetBox.minZ();
        int maxX = targetBox.maxX(), maxY = targetBox.maxY(), maxZ = targetBox.maxZ();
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
            if (!phaseBCompatPublished) {
                phaseBCompatPublished = true;
                publishCompatAndModdedLifecycle(compatChanges.values());
            }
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

    private void publishCompatAndModdedLifecycle(java.util.Collection<ModCompatBridge.CellChange> changes) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        // Step 1: Atomically notify external mod bridges (e.g. NTM BulkAction open+close synchronously).
        ModCompatRegistry.publishChanges(level, changes);

        // Step 2: Run standard MC lifecycle hooks for non-bridge-owned modded blocks (e.g. pipes/cables).
        for (ModCompatBridge.CellChange change : changes) {
            BlockState oldState = change.oldState();
            BlockState newState = change.newState();
            if (ModCompatRegistry.owns(oldState) || ModCompatRegistry.owns(newState)) {
                continue;
            }
            if (BlockWriteClassifier.isModdedBlock(oldState)
                    && !oldState.is(newState.getBlock())
                    && !BlockWriteClassifier.isPhysicsFragile(oldState)) {
                try {
                    oldState.affectNeighborsAfterRemoval(level, change.pos(), false);
                } catch (Throwable t) {
                    LOGGER.warn("affectNeighborsAfterRemoval failed for {} at {}: {}",
                            oldState, change.pos(), t.toString());
                }
            }
        }
        for (ModCompatBridge.CellChange change : changes) {
            BlockState oldState = change.oldState();
            BlockState newState = change.newState();
            if (ModCompatRegistry.owns(oldState) || ModCompatRegistry.owns(newState)) {
                continue;
            }
            if (BlockWriteClassifier.isModdedBlock(newState)
                    && !BlockWriteClassifier.isPhysicsFragile(newState)) {
                try {
                    newState.onPlace(level, change.pos(), Blocks.AIR.defaultBlockState(), false);
                } catch (Throwable t) {
                    LOGGER.warn("onPlace failed for {} at {}: {}",
                            newState, change.pos(), t.toString());
                }
            }
        }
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
                if (replayRecord == null && afterVolume != null
                        && box.contains(pos.getX(), pos.getY(), pos.getZ())) {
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
            bytes = BlockEditRecord.estimateBytes(beforeVolume, afterVolume, sourceBeforeVolume, touchedPositions);
            BlockEditRecord record = new BlockEditRecord(
                    txId,
                    level.dimension().identifier().toString(),
                    box,
                    beforeVolume,
                    afterVolume,
                    clearSourceBox,
                    sourceBeforeVolume,
                    resultSummary,
                    bytes,
                    touchedPositions,
                    clearSourcePositionsArray);
            ServerHistoryStore.put(context.playerId(), record);
        }
        finished = true;
        if (listener != null) {
            listener.onComplete(true, txId, affectedBlocks, bytes, resultSummary);
        }
    }

    private boolean isInClearedSource(int x, int y, int z) {
        if (clearSourcePositionSet != null) {
            return clearSourcePositionSet.contains(BlockPos.asLong(x, y, z));
        }
        return clearSourceBox != null && clearSourceBox.contains(x, y, z);
    }

    private void rollbackBestEffort() {
        if (beforeVolume == null || box == null) {
            releaseTickets();
            return;
        }
        Map<Long, ModCompatBridge.CellChange> rollbackChanges = new LinkedHashMap<>();
        try {
            EditorTransactionContext.runSilent(() -> {
                ServerChunkCache chunkSource = level.getChunkSource();
                var registries = level.registryAccess();
                int limit = Math.min(cursor, writeOrder.size());
                for (int i = limit - 1; i >= 0; i--) {
                    writeSnapshotCell(
                            chunkSource, registries, writeOrder.get(i),
                            box, beforeVolume, false, rollbackChanges);
                }
                if (clearSourceBox != null && sourceBeforeVolume != null) {
                    int srcLimit = Math.min(sourceCursor, sourceWriteOrder.size());
                    for (int i = srcLimit - 1; i >= 0; i--) {
                        writeSnapshotCell(
                                chunkSource, registries, sourceWriteOrder.get(i),
                                clearSourceBox, sourceBeforeVolume, false, rollbackChanges);
                    }
                }
                flushFastPathChunks(chunkSource);
            });
            if (!rollbackChanges.isEmpty()) {
                EditorTransactionContext.runPhaseB(() -> publishCompatAndModdedLifecycle(rollbackChanges.values()));
            }
        } catch (Throwable rollbackEx) {
            LOGGER.warn("Rollback compat publication failed: {}", rollbackEx.toString());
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
