package com.norman.openworldeditor.engine.core.mesh;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;

/**
 * Decides whether a neighbouring block hides the face that touches it.
 *
 * <p>Supplied by the Minecraft layer because "opaque" is a game concept (glass, leaves, slabs and
 * water all differ). The mesher only needs a yes/no answer, which keeps the culling rules testable
 * without a block registry.
 */
@FunctionalInterface
public interface OcclusionPredicate {

    /** Never hides anything; useful for the "draw every face" debug mode. */
    OcclusionPredicate NEVER = state -> false;

    /** Hides a face when the neighbour is opaque. */
    static OcclusionPredicate of(java.util.function.Predicate<BlockStateId> predicate) {
        return predicate::test;
    }

    boolean occludes(BlockStateId neighbour);
}
