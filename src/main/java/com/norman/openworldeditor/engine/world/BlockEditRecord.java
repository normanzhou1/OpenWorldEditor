package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Immutable server-side memory snapshot of a single committed 2PC world modification, storing
 * exact before/after paletted block states and full {@link CompoundTag} block-entity payloads.
 */
public record BlockEditRecord(
        long txId,
        String dimension,
        BlockBox box,
        PalettedVolume<BlockState, CompoundTag> beforeVolume,
        PalettedVolume<BlockState, CompoundTag> afterVolume,
        String summary,
        long approxBytes) {

    /** Estimates heap usage (bytes) for bounded memory eviction. */
    public static long estimateBytes(
            PalettedVolume<BlockState, CompoundTag> before,
            PalettedVolume<BlockState, CompoundTag> after) {
        long cells = (long) before.volume() + (long) after.volume();
        long blockEntities = (long) before.blockEntityCount() + (long) after.blockEntityCount();
        return cells * 4L + blockEntities * 512L + 256L;
    }
}
