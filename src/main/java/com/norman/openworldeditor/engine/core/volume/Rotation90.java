package com.norman.openworldeditor.engine.core.volume;

/**
 * Quarter turns around the Y axis.
 *
 * <p>Mirrors {@code net.minecraft.world.level.block.Rotation} without depending on it, so the
 * volume math stays loader-neutral and testable. The Minecraft layer maps its enum onto this one.
 */
public enum Rotation90 {

    NONE,
    CLOCKWISE_90,
    CLOCKWISE_180,
    COUNTERCLOCKWISE_90;

    /** Whether this rotation swaps the X and Z extent of a volume. */
    public boolean swapsHorizontalAxes() {
        return this == CLOCKWISE_90 || this == COUNTERCLOCKWISE_90;
    }

    /** The inverse rotation. */
    public Rotation90 inverse() {
        return switch (this) {
            case NONE -> NONE;
            case CLOCKWISE_90 -> COUNTERCLOCKWISE_90;
            case CLOCKWISE_180 -> CLOCKWISE_180;
            case COUNTERCLOCKWISE_90 -> CLOCKWISE_90;
        };
    }

    /** The rotation reached by applying {@code other} after this one. */
    public Rotation90 then(Rotation90 other) {
        int turns = Math.floorMod(this.quarterTurns() + other.quarterTurns(), 4);
        return switch (turns) {
            case 0 -> NONE;
            case 1 -> CLOCKWISE_90;
            case 2 -> CLOCKWISE_180;
            default -> COUNTERCLOCKWISE_90;
        };
    }

    /** Number of clockwise quarter turns, {@code 0..3}. */
    public int quarterTurns() {
        return ordinal();
    }
}
