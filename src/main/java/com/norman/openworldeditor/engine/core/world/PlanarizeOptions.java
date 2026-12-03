package com.norman.openworldeditor.engine.core.world;

import java.util.Objects;

/**
 * Immutable parameters governing {@link TerrainPlanarizer}.
 */
public record PlanarizeOptions(
        int datumY,
        FoundationFillMode fillMode,
        int pillarSpacing,
        boolean clearAbove,
        boolean fillBelow,
        boolean protectStructures,
        boolean stopAtSolidGround) {

    public static final int MIN_PILLAR_SPACING = 2;
    public static final int MAX_PILLAR_SPACING = 64;

    public PlanarizeOptions {
        Objects.requireNonNull(fillMode, "fillMode");
        if (pillarSpacing < MIN_PILLAR_SPACING || pillarSpacing > MAX_PILLAR_SPACING) {
            throw new IllegalArgumentException(
                    "pillarSpacing must be in [" + MIN_PILLAR_SPACING + ", " + MAX_PILLAR_SPACING
                            + "], got " + pillarSpacing);
        }
    }

    /** Default Factory CAD foundation preset: solid infill, spacing 8, protect structures. */
    public static PlanarizeOptions defaults(int datumY) {
        return new PlanarizeOptions(datumY, FoundationFillMode.SOLID, 8, true, true, true, true);
    }
}
