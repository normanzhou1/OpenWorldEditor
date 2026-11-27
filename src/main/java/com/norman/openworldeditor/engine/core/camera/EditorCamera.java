package com.norman.openworldeditor.engine.core.camera;

import java.util.Objects;

/**
 * Free-flight editor camera: position, orientation and a speed setting.
 *
 * <p>Pure math on purpose (no Minecraft types): the movement feel — normalization, sprint, speed
 * clamping, delta-time guarding — is the part that is easy to get subtly wrong, and it is fully
 * unit tested here. The loader-specific mixins only copy {@link #viewVector()} and
 * {@link #position()} into Minecraft's camera each frame.
 *
 * <p>Angle convention matches Minecraft: degrees, yaw {@code 0} faces {@code +Z} and increases
 * clockwise when seen from above, pitch {@code -90} looks straight up and {@code +90} straight down.
 */
public final class EditorCamera {

    /** Blocks per second at speed 1.0. */
    public static final double DEFAULT_SPEED = 12.0;
    public static final double MIN_SPEED = 1.0;
    public static final double MAX_SPEED = 128.0;

    /** How much faster the camera moves while sprinting. */
    public static final double SPRINT_MULTIPLIER = 3.0;

    /** The camera cannot look past straight up/down, or the view matrix degenerates. */
    public static final float PITCH_LIMIT = 90.0f;

    /**
     * Longest frame the camera will integrate in one step. A debugger pause or a stalled client
     * would otherwise teleport the camera across the world.
     */
    public static final double MAX_DELTA_SECONDS = 0.5;

    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private double speed = DEFAULT_SPEED;

    public EditorCamera(double x, double y, double z, float yaw, float pitch) {
        this.x = requireFinite("x", x);
        this.y = requireFinite("y", y);
        this.z = requireFinite("z", z);
        this.yaw = wrapYaw(requireFinite("yaw", yaw));
        this.pitch = clampPitch(requireFinite("pitch", pitch));
    }

    public static EditorCamera atOrigin() {
        return new EditorCamera(0, 0, 0, 0, 0);
    }

    private static double requireFinite(String name, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must be finite, got " + value);
        }
        return value;
    }

    private static float requireFinite(String name, float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must be finite, got " + value);
        }
        return value;
    }

    /** Normalises a yaw into {@code [0, 360)}. */
    public static float wrapYaw(float yaw) {
        float wrapped = yaw % 360.0f;
        if (wrapped < 0.0f) {
            wrapped += 360.0f;
        }
        if (wrapped >= 360.0f) {
            wrapped -= 360.0f;
        }
        return wrapped;
    }

    public static float clampPitch(float pitch) {
        return Math.max(-PITCH_LIMIT, Math.min(PITCH_LIMIT, pitch));
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public double speed() {
        return speed;
    }

    public void setPosition(double x, double y, double z) {
        this.x = requireFinite("x", x);
        this.y = requireFinite("y", y);
        this.z = requireFinite("z", z);
    }

    /** Sets the orientation; yaw wraps and pitch clamps instead of throwing. */
    public void setRotation(float yaw, float pitch) {
        this.yaw = wrapYaw(requireFinite("yaw", yaw));
        this.pitch = clampPitch(requireFinite("pitch", pitch));
    }

    /** Applies a mouse delta, in degrees. */
    public void look(double deltaYaw, double deltaPitch) {
        setRotation((float) (yaw + deltaYaw), (float) (pitch + deltaPitch));
    }

    /** Multiplies the speed setting, clamped to {@code [MIN_SPEED, MAX_SPEED]}. */
    public void scaleSpeed(double factor) {
        if (Double.isNaN(factor) || Double.isInfinite(factor) || factor <= 0) {
            throw new IllegalArgumentException("speed factor must be finite and positive, got " + factor);
        }
        speed = Math.max(MIN_SPEED, Math.min(MAX_SPEED, speed * factor));
    }

    /** Sets the speed directly, clamped to {@code [MIN_SPEED, MAX_SPEED]} (the flight-speed slider). */
    public void setSpeed(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            throw new IllegalArgumentException("speed must be finite, got " + value);
        }
        speed = Math.max(MIN_SPEED, Math.min(MAX_SPEED, value));
    }

    /** Unit vector the camera looks along. */
    public double[] viewVector() {
        double yawRadians = Math.toRadians(yaw);
        double pitchRadians = Math.toRadians(pitch);
        double cosPitch = Math.cos(pitchRadians);
        return new double[]{
                -Math.sin(yawRadians) * cosPitch,
                -Math.sin(pitchRadians),
                Math.cos(yawRadians) * cosPitch
        };
    }

    /** Unit vector pointing to the player's right, horizontal by construction. */
    public double[] rightVector() {
        double yawRadians = Math.toRadians(yaw);
        return new double[]{
                -Math.cos(yawRadians),
                0.0,
                -Math.sin(yawRadians)
        };
    }

    /**
     * Advances the camera by one frame, moving in the horizontal plane.
     *
     * <p>W/A/S/D translate along the horizontal projection of the view: {@code forward} follows the
     * camera's yaw (looking up or down never lifts the camera), {@code strafe} is that direction
     * turned 90° clockwise (the camera's right), and Space/Shift move along the world Y axis. This
     * is the movement a modelling tool is expected to have: the view turns, the keys translate the
     * camera across the ground plane. A diagonal never moves faster than a straight line, and a
     * half-pressed key moves at half speed.
     *
     * @param deltaSeconds elapsed time; non-positive or NaN input is ignored
     */
    public void tick(MovementInput input, double deltaSeconds) {
        Objects.requireNonNull(input, "input");
        if (Double.isNaN(deltaSeconds) || deltaSeconds <= 0) {
            return;
        }
        double delta = Math.min(deltaSeconds, MAX_DELTA_SECONDS);
        if (input.isIdle()) {
            return;
        }

        double yawRadians = Math.toRadians(yaw);
        double forwardX = -Math.sin(yawRadians);
        double forwardZ = Math.cos(yawRadians);
        double[] right = rightVector();

        double dx = forwardX * input.forward() + right[0] * input.strafe();
        double dy = input.vertical();
        double dz = forwardZ * input.forward() + right[2] * input.strafe();
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length > 1.0) {
            dx /= length;
            dy /= length;
            dz /= length;
        }

        double distance = speed * (input.sprint() ? SPRINT_MULTIPLIER : 1.0) * delta;
        x += dx * distance;
        y += dy * distance;
        z += dz * distance;
    }

    /** Independent copy, for storing a session's camera without aliasing. */
    public EditorCamera copy() {
        EditorCamera copy = new EditorCamera(x, y, z, yaw, pitch);
        copy.speed = speed;
        return copy;
    }

    @Override
    public String toString() {
        return String.format("EditorCamera[%.3f, %.3f, %.3f yaw=%.1f pitch=%.1f speed=%.1f]",
                x, y, z, yaw, pitch, speed);
    }
}
