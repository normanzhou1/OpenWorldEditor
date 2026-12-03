package com.norman.openworldeditor.engine.core.volume;

/**
 * Packing of a non-negative voxel coordinate into a single {@code long}.
 *
 * <p>21 bits per axis, layout {@code [x:21][y:21][z:21]} from the high bit down, so a whole
 * volume of up to 2,097,152 blocks per axis can address block entities without allocating
 * a {@code BlockPos} per lookup.
 *
 * <p>This type is deliberately free of Minecraft imports so the storage core can be unit
 * tested without a game bootstrap.
 */
public final class PackedPos {

    /** Number of bits used per axis. */
    public static final int BITS = 21;

    /** Largest coordinate that can be packed on one axis. */
    public static final int MAX_COORDINATE = (1 << BITS) - 1;

    private PackedPos() {
    }

    /**
     * Packs a relative coordinate.
     *
     * @throws IllegalArgumentException if any coordinate is negative or wider than {@link #MAX_COORDINATE}
     */
    public static long pack(int x, int y, int z) {
        if ((x | y | z) < 0 || x > MAX_COORDINATE || y > MAX_COORDINATE || z > MAX_COORDINATE) {
            throw new IllegalArgumentException(
                    "coordinate out of packable range [0, " + MAX_COORDINATE + "]: " + x + ", " + y + ", " + z);
        }
        return ((long) x << (BITS * 2)) | ((long) y << BITS) | (long) z;
    }

    public static int unpackX(long packed) {
        return (int) (packed >>> (BITS * 2)) & MAX_COORDINATE;
    }

    public static int unpackY(long packed) {
        return (int) (packed >>> BITS) & MAX_COORDINATE;
    }

    public static int unpackZ(long packed) {
        return (int) packed & MAX_COORDINATE;
    }
}
