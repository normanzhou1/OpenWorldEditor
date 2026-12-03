package com.norman.openworldeditor.engine.core.blueprint;

import java.util.Objects;

/**
 * A multiblock controller found while capturing a blueprint: where its core sits (relative to the
 * volume origin), how big the structure is, and what kind it is.
 *
 * <p>Stage 1 only records what the capture pass already knows. Identifying cores and their exact
 * bounds is the job of the stage 3 multiblock adapters; this record is the wire slot they fill.
 *
 * @param x     relative X of the core block
 * @param y     relative Y of the core block
 * @param z     relative Z of the core block
 * @param sizeX declared structure extent along X
 * @param sizeY declared structure extent along Y
 * @param sizeZ declared structure extent along Z
 * @param type  adapter-defined structure type, e.g. {@code ntm_next:fusion_reactor}
 */
public record MultiblockCore(int x, int y, int z, int sizeX, int sizeY, int sizeZ, String type) {

    public MultiblockCore {
        Objects.requireNonNull(type, "type");
        if (type.isBlank()) {
            throw new IllegalArgumentException("multiblock type must not be blank");
        }
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            throw new IllegalArgumentException(
                    "multiblock extent must be positive, got " + sizeX + "x" + sizeY + "x" + sizeZ);
        }
        if (x < 0 || y < 0 || z < 0) {
            throw new IllegalArgumentException(
                    "multiblock core must be inside the volume, got " + x + ", " + y + ", " + z);
        }
    }

    @Override
    public String toString() {
        return type + "@" + x + "," + y + "," + z + " " + sizeX + "x" + sizeY + "x" + sizeZ;
    }
}
