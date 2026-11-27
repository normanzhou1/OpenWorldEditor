package com.norman.openworldeditor.engine.core.camera;

import java.util.Objects;

/**
 * One tick's worth of movement input, each axis in {@code [-1, 1]}.
 *
 * <p>Deliberately separate from Minecraft's keyboard state: this is what makes the camera motion
 * unit testable, and it is also the shape the network layer will send once camera sync exists.
 *
 * <p>The camera moves in the horizontal plane: {@code forward}/{@code strafe} are horizontal axes
 * (the pitch of the view never lifts the camera), {@code vertical} is the world Y axis.
 *
 * @param forward  positive is the horizontal projection of the view direction
 * @param strafe   positive is that direction turned 90° clockwise (the camera's right, horizontal)
 * @param vertical positive is up, world {@code +Y}
 * @param sprint   multiplies speed by {@link EditorCamera#SPRINT_MULTIPLIER}
 */
public record MovementInput(double forward, double strafe, double vertical, boolean sprint) {

    public MovementInput {
        requireAxis("forward", forward);
        requireAxis("strafe", strafe);
        requireAxis("vertical", vertical);
    }

    private static void requireAxis(String name, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must be finite, got " + value);
        }
        if (value < -1.0 || value > 1.0) {
            throw new IllegalArgumentException(name + " must be in [-1, 1], got " + value);
        }
    }

    public static final MovementInput NONE = new MovementInput(0, 0, 0, false);

    /** Straight-ahead input at walking speed. */
    public static MovementInput straightAhead() {
        return new MovementInput(1, 0, 0, false);
    }

    public boolean isIdle() {
        return forward == 0 && strafe == 0 && vertical == 0;
    }
}
