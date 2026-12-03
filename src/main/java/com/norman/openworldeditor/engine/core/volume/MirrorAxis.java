package com.norman.openworldeditor.engine.core.volume;

/**
 * Horizontal mirror axes, named after {@code net.minecraft.world.level.block.Mirror}.
 *
 * <p>{@link #LEFT_RIGHT} flips the Z axis, {@link #FRONT_BACK} flips the X axis. Names are kept
 * identical to the vanilla enum so a reader can map them one to one, but this type carries no
 * Minecraft dependency.
 */
public enum MirrorAxis {

    NONE,
    LEFT_RIGHT,
    FRONT_BACK;

    /** Whether this mirror keeps the horizontal extents unchanged (it always does). */
    public boolean isIdentity() {
        return this == NONE;
    }

    /** Applying the same mirror twice is the identity. */
    public MirrorAxis inverse() {
        return this;
    }
}
