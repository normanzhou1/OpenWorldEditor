package com.norman.openworldeditor.engine.core.volume;

import java.util.Map;
import java.util.Objects;

/**
 * Rotation and mirror transforms for a {@link PalettedVolume}.
 *
 * <p>The formulas are fixed by the requirement document (§3.1) and are the ones the blueprint
 * format, the paste pipeline and the multi-block Core/Dummy rebinding all rely on. They are
 * reproduced here once, with the "transform the local coordinate first, then resize" rule, so
 * every new coordinate lands inside {@code [0, S'x) x [0, Sy) x [0, S'z)}:
 *
 * <pre>
 *   Mirror.LEFT_RIGHT (flip Z)  (x, y, z) -&gt; (x, y, Sz-1-z)
 *   Mirror.FRONT_BACK (flip X)  (x, y, z) -&gt; (Sx-1-x, y, z)
 *   Rotation.NONE               (x, y, z) -&gt; (x, y, z)
 *   Rotation.CLOCKWISE_90       (x, y, z) -&gt; (Sz-1-z, y, x)          new size (Sz, Sy, Sx)
 *   Rotation.CLOCKWISE_180      (x, y, z) -&gt; (Sx-1-x, y, Sz-1-z)
 *   Rotation.COUNTERCLOCKWISE_90(x, y, z) -&gt; (z, y, Sx-1-x)          new size (Sz, Sy, Sx)
 * </pre>
 *
 * <p>Block-entity payload positions move with their block. Payload <em>contents</em> (a Core's
 * relative offsets, a proxy's {@code corePos}) are out of scope here: they contain Minecraft's
 * {@code CompoundTag} and belong to the transform handler of stage 3.
 */
public final class VolumeTransforms {

    private VolumeTransforms() {
    }

    /** Rotates around the Y axis. A quarter turn swaps the X and Z extents. */
    public static <T, E> PalettedVolume<T, E> rotate(PalettedVolume<T, E> source, Rotation90 rotation) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(rotation, "rotation");
        if (rotation == Rotation90.NONE) {
            return source.copy();
        }

        int sizeX = source.sizeX();
        int sizeY = source.sizeY();
        int sizeZ = source.sizeZ();
        int targetX = rotation.swapsHorizontalAxes() ? sizeZ : sizeX;
        int targetZ = rotation.swapsHorizontalAxes() ? sizeX : sizeZ;

        PalettedVolume<T, E> target = PalettedVolume.empty(targetX, sizeY, targetZ, source.defaultValue());
        int[] mapped = new int[3];
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    rotateCoordinate(rotation, sizeX, sizeZ, x, y, z, mapped);
                    target.set(mapped[0], mapped[1], mapped[2], source.get(x, y, z));
                }
            }
        }
        remapBlockEntities(source, target, (out, x, y, z) -> rotateCoordinate(rotation, sizeX, sizeZ, x, y, z, out));
        return target;
    }

    /** Mirrors across a vertical plane. Extents never change. */
    public static <T, E> PalettedVolume<T, E> mirror(PalettedVolume<T, E> source, MirrorAxis mirror) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(mirror, "mirror");
        if (mirror.isIdentity()) {
            return source.copy();
        }

        int sizeX = source.sizeX();
        int sizeY = source.sizeY();
        int sizeZ = source.sizeZ();

        PalettedVolume<T, E> target = PalettedVolume.empty(sizeX, sizeY, sizeZ, source.defaultValue());
        int[] mapped = new int[3];
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    mirrorCoordinate(mirror, sizeX, sizeZ, x, y, z, mapped);
                    target.set(mapped[0], mapped[1], mapped[2], source.get(x, y, z));
                }
            }
        }
        remapBlockEntities(source, target, (out, x, y, z) -> mirrorCoordinate(mirror, sizeX, sizeZ, x, y, z, out));
        return target;
    }

    /**
     * Applies a mirror and then a rotation, in that fixed order.
     *
     * <p>The order is part of the contract: mirroring first keeps the intermediate volume's extent
     * known, and the result matches "orient the blueprint, then rotate it". Callers that need the
     * opposite order call {@link #rotate} and {@link #mirror} themselves.
     */
    public static <T, E> PalettedVolume<T, E> apply(PalettedVolume<T, E> source, MirrorAxis mirror, Rotation90 rotation) {
        Objects.requireNonNull(mirror, "mirror");
        Objects.requireNonNull(rotation, "rotation");
        PalettedVolume<T, E> mirrored = mirror(source, mirror);
        return rotate(mirrored, rotation);
    }

    private static void rotateCoordinate(Rotation90 rotation, int sizeX, int sizeZ,
                                         int x, int y, int z, int[] out) {
        int mappedX;
        int mappedZ;
        switch (rotation) {
            case CLOCKWISE_90 -> {
                mappedX = sizeZ - 1 - z;
                mappedZ = x;
            }
            case CLOCKWISE_180 -> {
                mappedX = sizeX - 1 - x;
                mappedZ = sizeZ - 1 - z;
            }
            case COUNTERCLOCKWISE_90 -> {
                mappedX = z;
                mappedZ = sizeX - 1 - x;
            }
            default -> throw new IllegalStateException("unreachable rotation: " + rotation);
        }
        out[0] = mappedX;
        out[1] = y;
        out[2] = mappedZ;
    }

    private static void mirrorCoordinate(MirrorAxis mirror, int sizeX, int sizeZ,
                                         int x, int y, int z, int[] out) {
        int mappedX;
        int mappedZ;
        switch (mirror) {
            case LEFT_RIGHT -> {
                mappedX = x;
                mappedZ = sizeZ - 1 - z;
            }
            case FRONT_BACK -> {
                mappedX = sizeX - 1 - x;
                mappedZ = z;
            }
            default -> throw new IllegalStateException("unreachable mirror: " + mirror);
        }
        out[0] = mappedX;
        out[1] = y;
        out[2] = mappedZ;
    }

    private static <T, E> void remapBlockEntities(PalettedVolume<T, E> source, PalettedVolume<T, E> target,
                                                  CoordinateMapper mapper) {
        if (source.blockEntityCount() == 0) {
            return;
        }
        int[] out = new int[3];
        for (Map.Entry<Long, E> entry : source.blockEntities().entrySet()) {
            long key = entry.getKey();
            mapper.map(out, PackedPos.unpackX(key), PackedPos.unpackY(key), PackedPos.unpackZ(key));
            target.putBlockEntity(out[0], out[1], out[2], entry.getValue());
        }
    }

    @FunctionalInterface
    private interface CoordinateMapper {
        void map(int[] out, int x, int y, int z);
    }
}
