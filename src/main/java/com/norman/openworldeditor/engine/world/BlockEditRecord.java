package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Immutable server-side memory snapshot of a single committed 2PC world modification, storing
 * exact before/after paletted block states and full {@link CompoundTag} block-entity payloads
 * (plus optional source-clear snapshot for atomic Move operations).
 */
public record BlockEditRecord(
        long txId,
        String dimension,
        BlockBox box,
        PalettedVolume<BlockState, CompoundTag> beforeVolume,
        PalettedVolume<BlockState, CompoundTag> afterVolume,
        BlockBox clearSourceBox,
        PalettedVolume<BlockState, CompoundTag> sourceBeforeVolume,
        String summary,
        long approxBytes,
        long[] touchedPositions,
        long[] clearSourcePositions) {

    public BlockEditRecord(
            long txId,
            String dimension,
            BlockBox box,
            PalettedVolume<BlockState, CompoundTag> beforeVolume,
            PalettedVolume<BlockState, CompoundTag> afterVolume,
            String summary,
            long approxBytes) {
        this(txId, dimension, box, beforeVolume, afterVolume, null, null, summary, approxBytes, null, null);
    }

    public BlockEditRecord(
            long txId,
            String dimension,
            BlockBox box,
            PalettedVolume<BlockState, CompoundTag> beforeVolume,
            PalettedVolume<BlockState, CompoundTag> afterVolume,
            BlockBox clearSourceBox,
            PalettedVolume<BlockState, CompoundTag> sourceBeforeVolume,
            String summary,
            long approxBytes) {
        this(txId, dimension, box, beforeVolume, afterVolume, clearSourceBox, sourceBeforeVolume,
                summary, approxBytes, null, null);
    }

    public BlockEditRecord(
            long txId,
            String dimension,
            BlockBox box,
            PalettedVolume<BlockState, CompoundTag> beforeVolume,
            PalettedVolume<BlockState, CompoundTag> afterVolume,
            BlockBox clearSourceBox,
            PalettedVolume<BlockState, CompoundTag> sourceBeforeVolume,
            String summary,
            long approxBytes,
            long[] touchedPositions) {
        this(txId, dimension, box, beforeVolume, afterVolume, clearSourceBox, sourceBeforeVolume,
                summary, approxBytes, touchedPositions, null);
    }

    /** Estimates heap usage (bytes) for bounded memory eviction. */
    public static long estimateBytes(
            PalettedVolume<BlockState, CompoundTag> before,
            PalettedVolume<BlockState, CompoundTag> after) {
        return estimateBytes(before, after, null, null);
    }

    /** Estimates heap usage (bytes) across primary and optional move-source snapshots. */
    public static long estimateBytes(
            PalettedVolume<BlockState, CompoundTag> before,
            PalettedVolume<BlockState, CompoundTag> after,
            PalettedVolume<BlockState, CompoundTag> sourceBefore) {
        return estimateBytes(before, after, sourceBefore, null);
    }

    /** Estimates heap usage (bytes) including optional sparse touched-positions array. */
    public static long estimateBytes(
            PalettedVolume<BlockState, CompoundTag> before,
            PalettedVolume<BlockState, CompoundTag> after,
            PalettedVolume<BlockState, CompoundTag> sourceBefore,
            long[] touchedPositions) {
        long cells = (long) before.volume() + (long) after.volume()
                + (sourceBefore == null ? 0L : sourceBefore.volume());
        long blockEntities = (long) before.blockEntityCount() + (long) after.blockEntityCount()
                + (sourceBefore == null ? 0L : sourceBefore.blockEntityCount());
        long sparseBytes = touchedPositions == null ? 0L : touchedPositions.length * 8L;
        return cells * 4L + blockEntities * 512L + sparseBytes + 256L;
    }
}
