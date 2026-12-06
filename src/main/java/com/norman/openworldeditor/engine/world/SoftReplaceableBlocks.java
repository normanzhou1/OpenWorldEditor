package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Classifies world blocks (air, short/tall grass, flowers, vines, single snow layers, etc.) that
 * brush and blueprint placements can safely overwrite without flagging a placement conflict.
 */
public final class SoftReplaceableBlocks {

    private SoftReplaceableBlocks() {
    }

    /**
     * Returns {@code true} if {@code state} may be silently overwritten by non-forced placement.
     * Blocks with BlockEntities, fluids, or mod-compat graph/multiblock participation are never
     * soft-replaceable.
     */
    public static boolean isSoftReplaceable(BlockState state) {
        if (state == null || state.isAir()) {
            return true;
        }
        if (state.hasBlockEntity()
                || !state.getFluidState().isEmpty()
                || ModCompatRegistry.isRelevant(state)) {
            return false;
        }
        return state.canBeReplaced()
                || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.REPLACEABLE_BY_TREES);
    }
}
