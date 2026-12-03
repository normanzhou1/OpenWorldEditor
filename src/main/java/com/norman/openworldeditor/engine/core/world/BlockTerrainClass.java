package com.norman.openworldeditor.engine.core.world;

/**
 * Semantic category assigned to existing world cells when planning a datum-plane foundation
 * planarize operation.
 */
public enum BlockTerrainClass {
    /** Empty space, fluids, grass/flowers, snow, or replaceable clutter. */
    AIR_OR_REPLACEABLE,
    /** Natural geological or biological terrain (dirt, stone, sand, gravel, logs, leaves, etc.). */
    NATURAL_TERRAIN,
    /** Player-built structures, machines, block entities, cables, or modded blocks. */
    PROTECTED_STRUCTURE,
    /** Bedrock, barriers, portal frames, and technical blocks that must never be overwritten. */
    UNBREAKABLE
}
