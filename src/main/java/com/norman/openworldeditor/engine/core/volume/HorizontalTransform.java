package com.norman.openworldeditor.engine.core.volume;

import java.util.Objects;

/**
 * Canonical element of the horizontal dihedral symmetry group {@code D_4} ({@link MirrorAxis}
 * followed by {@link Rotation90} around the Y axis).
 *
 * <p>Canonical form always normalizes {@code LEFT_RIGHT} (Z flip) into {@code FRONT_BACK} (X flip)
 * composed with {@code CLOCKWISE_180}, so equivalent world-space orientations share the same value.
 */
public record HorizontalTransform(MirrorAxis mirror, Rotation90 rotation) {

    public static final HorizontalTransform IDENTITY =
            new HorizontalTransform(MirrorAxis.NONE, Rotation90.NONE);

    public HorizontalTransform {
        Objects.requireNonNull(mirror, "mirror");
        Objects.requireNonNull(rotation, "rotation");
        if (mirror == MirrorAxis.LEFT_RIGHT) {
            mirror = MirrorAxis.FRONT_BACK;
            rotation = rotation.then(Rotation90.CLOCKWISE_180);
        }
    }

    public static HorizontalTransform of(MirrorAxis mirror, Rotation90 rotation) {
        return new HorizontalTransform(mirror, rotation);
    }

    public boolean isIdentity() {
        return mirror == MirrorAxis.NONE && rotation == Rotation90.NONE;
    }

    /** Applies a 90-degree clockwise turn in world space after this transform. */
    public HorizontalTransform rotateCw90() {
        return new HorizontalTransform(mirror, rotation.then(Rotation90.CLOCKWISE_90));
    }

    /** Applies a 90-degree counter-clockwise turn in world space after this transform. */
    public HorizontalTransform rotateCcw90() {
        return new HorizontalTransform(mirror, rotation.then(Rotation90.COUNTERCLOCKWISE_90));
    }

    /** Flips the X axis in world space after this transform ({@code M_x o R_k o M = R_{-k} o M_x o M}). */
    public HorizontalTransform mirrorWorldX() {
        MirrorAxis toggled = mirror == MirrorAxis.NONE ? MirrorAxis.FRONT_BACK : MirrorAxis.NONE;
        return new HorizontalTransform(toggled, rotation.inverse());
    }

    /** Flips the Z axis in world space after this transform ({@code M_z = R_{180} o M_x}). */
    public HorizontalTransform mirrorWorldZ() {
        MirrorAxis toggled = mirror == MirrorAxis.NONE ? MirrorAxis.FRONT_BACK : MirrorAxis.NONE;
        return new HorizontalTransform(toggled, rotation.inverse().then(Rotation90.CLOCKWISE_180));
    }

    public int transformedSizeX(int sourceSizeX, int sourceSizeZ) {
        return rotation.swapsHorizontalAxes() ? sourceSizeZ : sourceSizeX;
    }

    public int transformedSizeZ(int sourceSizeX, int sourceSizeZ) {
        return rotation.swapsHorizontalAxes() ? sourceSizeX : sourceSizeZ;
    }

    public <T, E> PalettedVolume<T, E> apply(PalettedVolume<T, E> source) {
        return VolumeTransforms.apply(source, mirror, rotation);
    }

    /** Human-readable Chinese label for editor status bars and dialogs. */
    public String describe() {
        if (isIdentity()) {
            return "无变换";
        }
        String rotLabel = switch (rotation) {
            case NONE -> "0°";
            case CLOCKWISE_90 -> "顺时针90°";
            case CLOCKWISE_180 -> "180°";
            case COUNTERCLOCKWISE_90 -> "逆时针90°";
        };
        if (mirror == MirrorAxis.NONE) {
            return rotLabel;
        }
        return "镜像X + " + rotLabel;
    }
}
