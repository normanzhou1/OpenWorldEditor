package com.norman.openworldeditor.engine.core.selection;

import java.util.Objects;
import java.util.Optional;

/**
 * An axis-aligned selection box in block coordinates, <strong>inclusive on both ends</strong>.
 *
 * <p>A box from {@code (0,0,0)} to {@code (0,0,0)} is one block, not zero: {@link #sizeX()} is
 * {@code max - min + 1}. Getting this wrong by one silently shifts every blueprint, which is why
 * the convention is stated here and covered by tests.
 *
 * <p>Immutable; every operation returns a new box.
 */
public record BlockBox(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    public BlockBox {
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException(
                    "min must not exceed max, got " + minX + ".." + maxX + ", "
                            + minY + ".." + maxY + ", " + minZ + ".." + maxZ);
        }
        requireFitsInt("X", minX, maxX);
        requireFitsInt("Y", minY, maxY);
        requireFitsInt("Z", minZ, maxZ);
    }

    private static void requireFitsInt(String axis, int min, int max) {
        long length = (long) max - min + 1L;
        if (length > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("selection is too long along " + axis + ": " + length);
        }
    }

    /** Builds a normalised box from two arbitrary corners. */
    public static BlockBox between(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new BlockBox(
                Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    /** A single block. */
    public static BlockBox single(int x, int y, int z) {
        return new BlockBox(x, y, z, x, y, z);
    }

    /** Number of blocks along X; a box always covers at least one block. */
    public int sizeX() {
        return maxX - minX + 1;
    }

    public int sizeY() {
        return maxY - minY + 1;
    }

    public int sizeZ() {
        return maxZ - minZ + 1;
    }

    /** Number of blocks in the box, as a {@code long} so large selections cannot overflow. */
    public long volume() {
        return (long) sizeX() * (long) sizeY() * (long) sizeZ();
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    /** Whether {@code other} lies entirely inside this box. */
    public boolean contains(BlockBox other) {
        Objects.requireNonNull(other, "other");
        return other.minX >= minX && other.maxX <= maxX
                && other.minY >= minY && other.maxY <= maxY
                && other.minZ >= minZ && other.maxZ <= maxZ;
    }

    public boolean intersects(BlockBox other) {
        Objects.requireNonNull(other, "other");
        return other.minX <= maxX && other.maxX >= minX
                && other.minY <= maxY && other.maxY >= minY
                && other.minZ <= maxZ && other.maxZ >= minZ;
    }

    /** Overlapping region, or empty when the boxes are disjoint. */
    public Optional<BlockBox> intersection(BlockBox other) {
        Objects.requireNonNull(other, "other");
        int x0 = Math.max(minX, other.minX);
        int y0 = Math.max(minY, other.minY);
        int z0 = Math.max(minZ, other.minZ);
        int x1 = Math.min(maxX, other.maxX);
        int y1 = Math.min(maxY, other.maxY);
        int z1 = Math.min(maxZ, other.maxZ);
        if (x0 > x1 || y0 > y1 || z0 > z1) {
            return Optional.empty();
        }
        return Optional.of(new BlockBox(x0, y0, z0, x1, y1, z1));
    }

    /** Grows every face by the given amount; negative values shrink. */
    public BlockBox expand(int dx, int dy, int dz) {
        return new BlockBox(minX - dx, minY - dy, minZ - dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    /** Grows every face by {@code amount}. */
    public BlockBox grow(int amount) {
        return expand(amount, amount, amount);
    }

    /** Shrinks every face by {@code amount}; empty when the box collapses. */
    public Optional<BlockBox> shrink(int amount) {
        if (amount < 0) {
            throw new IllegalArgumentException("shrink amount must not be negative, got " + amount);
        }
        int x0 = minX + amount;
        int y0 = minY + amount;
        int z0 = minZ + amount;
        int x1 = maxX - amount;
        int y1 = maxY - amount;
        int z1 = maxZ - amount;
        if (x0 > x1 || y0 > y1 || z0 > z1) {
            return Optional.empty();
        }
        return Optional.of(new BlockBox(x0, y0, z0, x1, y1, z1));
    }

    /** Smallest box containing this box and the given point. */
    public BlockBox include(int x, int y, int z) {
        return new BlockBox(
                Math.min(minX, x), Math.min(minY, y), Math.min(minZ, z),
                Math.max(maxX, x), Math.max(maxY, y), Math.max(maxZ, z));
    }

    /** Smallest box containing both boxes. */
    public BlockBox union(BlockBox other) {
        Objects.requireNonNull(other, "other");
        return new BlockBox(
                Math.min(minX, other.minX), Math.min(minY, other.minY), Math.min(minZ, other.minZ),
                Math.max(maxX, other.maxX), Math.max(maxY, other.maxY), Math.max(maxZ, other.maxZ));
    }

    public BlockBox translate(int dx, int dy, int dz) {
        return new BlockBox(minX + dx, minY + dy, minZ + dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    /** Number of 16³ chunks the box touches; used by the preview mesher and chunk ticking. */
    public long touchedChunkCount() {
        long chunksX = (Math.floorDiv(maxX, 16) - Math.floorDiv(minX, 16)) + 1L;
        long chunksZ = (Math.floorDiv(maxZ, 16) - Math.floorDiv(minZ, 16)) + 1L;
        long chunksY = (Math.floorDiv(maxY, 16) - Math.floorDiv(minY, 16)) + 1L;
        return chunksX * chunksY * chunksZ;
    }

    @Override
    public String toString() {
        return sizeX() + "x" + sizeY() + "x" + sizeZ()
                + " [" + minX + "," + minY + "," + minZ + " .. " + maxX + "," + maxY + "," + maxZ + "]";
    }
}
