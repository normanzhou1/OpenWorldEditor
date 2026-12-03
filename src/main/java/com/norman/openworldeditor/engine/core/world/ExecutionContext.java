package com.norman.openworldeditor.engine.core.world;

import java.util.Objects;
import java.util.UUID;

/**
 * Per-edit execution policy passed into the 2PC engine (reserves mode/inventory hooks for future
 * survival support without polluting transaction code later).
 */
public record ExecutionContext(UUID playerId, boolean creative, MaterialPolicy materialPolicy) {

    public ExecutionContext {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(materialPolicy, "materialPolicy");
    }

    /** Default creative/operator execution context with unlimited materials. */
    public static ExecutionContext creative(UUID playerId) {
        return new ExecutionContext(playerId, true, MaterialPolicy.UNLIMITED);
    }
}
