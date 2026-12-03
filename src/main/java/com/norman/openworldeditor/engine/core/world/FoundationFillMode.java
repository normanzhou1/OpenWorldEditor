package com.norman.openworldeditor.engine.core.world;

/**
 * Support geometry generated beneath the datum plane by {@link TerrainPlanarizer}.
 */
public enum FoundationFillMode {
    /** Fills every empty cell down to existing solid ground inside the region. */
    SOLID,
    /** Lays a full continuous deck at {@code datumY} plus evenly spaced vertical pillars below. */
    DECK_AND_PILLARS
}
