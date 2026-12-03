package com.norman.openworldeditor.engine.core.camera;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EditorCameraTest {

    private static final double EPSILON = 1e-9;

    private static double moved(EditorCamera camera, MovementInput input, double deltaSeconds) {
        double x = camera.x();
        double y = camera.y();
        double z = camera.z();
        camera.tick(input, deltaSeconds);
        double dx = camera.x() - x;
        double dy = camera.y() - y;
        double dz = camera.z() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    @Test
    void viewVectorFacesPositiveZAtYawZero() {
        EditorCamera camera = EditorCamera.atOrigin();

        double[] forward = camera.viewVector();
        assertEquals(0.0, forward[0], EPSILON);
        assertEquals(0.0, forward[1], EPSILON);
        assertEquals(1.0, forward[2], EPSILON);

        double[] right = camera.rightVector();
        assertEquals(-1.0, right[0], EPSILON, "facing +Z, the right hand points to -X");
        assertEquals(0.0, right[1], EPSILON);
        assertEquals(0.0, right[2], EPSILON);
    }

    @Test
    void viewVectorTurnsWithYaw() {
        assertEquals(-1.0, new EditorCamera(0, 0, 0, 90, 0).viewVector()[0], EPSILON);
        assertEquals(-1.0, new EditorCamera(0, 0, 0, 180, 0).viewVector()[2], EPSILON);
        assertEquals(1.0, new EditorCamera(0, 0, 0, 270, 0).viewVector()[0], EPSILON);
    }

    @Test
    void pitchLooksUpAndDown() {
        assertEquals(1.0, new EditorCamera(0, 0, 0, 0, -90).viewVector()[1], EPSILON, "pitch -90 looks up");
        assertEquals(-1.0, new EditorCamera(0, 0, 0, 0, 90).viewVector()[1], EPSILON, "pitch +90 looks down");
    }

    @Test
    void yawWrapsAndPitchClampsInsteadOfThrowing() {
        EditorCamera camera = new EditorCamera(0, 0, 0, 350, 0);

        camera.look(20, 0);
        assertEquals(10.0f, camera.yaw(), 1e-4);

        camera.look(-30, 0);
        assertEquals(340.0f, camera.yaw(), 1e-4);

        camera.look(0, 500);
        assertEquals(EditorCamera.PITCH_LIMIT, camera.pitch(), 1e-4);

        camera.look(0, -1000);
        assertEquals(-EditorCamera.PITCH_LIMIT, camera.pitch(), 1e-4);
    }

    @Test
    void forwardMovementFollowsTheViewDirection() {
        EditorCamera camera = new EditorCamera(0, 0, 0, 0, 0);

        camera.tick(MovementInput.straightAhead(), 0.5);

        assertEquals(0.0, camera.x(), EPSILON);
        assertEquals(0.0, camera.y(), EPSILON);
        assertEquals(EditorCamera.DEFAULT_SPEED * 0.5, camera.z(), EPSILON);
    }

    @Test
    void strafeStaysHorizontalEvenWhenLookingStraightUp() {
        EditorCamera camera = new EditorCamera(0, 0, 0, 0, -90);

        camera.tick(new MovementInput(0, 1, 0, false), 0.5);

        assertEquals(-EditorCamera.DEFAULT_SPEED * 0.5, camera.x(), EPSILON);
        assertEquals(0.0, camera.y(), EPSILON, "strafing must not inherit the pitch");
        assertEquals(0.0, camera.z(), EPSILON);
    }

    @Test
    void verticalIsIndependentOfPitch() {
        EditorCamera camera = new EditorCamera(0, 0, 0, 0, 45);

        camera.tick(new MovementInput(0, 0, 1, false), 0.5);

        assertEquals(0.0, camera.x(), EPSILON);
        assertEquals(EditorCamera.DEFAULT_SPEED * 0.5, camera.y(), EPSILON);
        assertEquals(0.0, camera.z(), EPSILON);
    }

    @Test
    void diagonalMovementIsNotFasterThanStraight() {
        EditorCamera straight = new EditorCamera(0, 0, 0, 0, 0);
        EditorCamera diagonal = new EditorCamera(0, 0, 0, 0, 0);

        double straightDistance = moved(straight, MovementInput.straightAhead(), 1.0);
        double diagonalDistance = moved(diagonal, new MovementInput(1, 1, 0, false), 1.0);

        assertEquals(straightDistance, diagonalDistance, EPSILON);
    }

    @Test
    void partialInputMovesProportionally() {
        EditorCamera half = new EditorCamera(0, 0, 0, 0, 0);
        EditorCamera full = new EditorCamera(0, 0, 0, 0, 0);

        double halfDistance = moved(half, new MovementInput(0.5, 0, 0, false), 1.0);
        double fullDistance = moved(full, MovementInput.straightAhead(), 1.0);

        assertEquals(fullDistance / 2.0, halfDistance, EPSILON);
    }

    @Test
    void sprintTriplesTheDistance() {
        EditorCamera walking = new EditorCamera(0, 0, 0, 0, 0);
        EditorCamera sprinting = new EditorCamera(0, 0, 0, 0, 0);

        double walk = moved(walking, MovementInput.straightAhead(), 1.0);
        double sprint = moved(sprinting, new MovementInput(1, 0, 0, true), 1.0);

        assertEquals(walk * EditorCamera.SPRINT_MULTIPLIER, sprint, EPSILON);
    }

    @Test
    void speedScalingIsClamped() {
        EditorCamera camera = EditorCamera.atOrigin();

        camera.scaleSpeed(1000);
        assertEquals(EditorCamera.MAX_SPEED, camera.speed(), EPSILON);

        camera.scaleSpeed(0.0001);
        assertEquals(EditorCamera.MIN_SPEED, camera.speed(), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> camera.scaleSpeed(0));
        assertThrows(IllegalArgumentException.class, () -> camera.scaleSpeed(Double.NaN));
    }

    @Test
    void oneEnormousFrameIsClamped() {
        EditorCamera camera = EditorCamera.atOrigin();

        camera.tick(MovementInput.straightAhead(), 30.0);

        assertEquals(EditorCamera.DEFAULT_SPEED * EditorCamera.MAX_DELTA_SECONDS, camera.z(), EPSILON,
                "a stalled client must not teleport the camera");
    }

    @Test
    void nonPositiveOrNanDeltaDoesNothing() {
        EditorCamera camera = new EditorCamera(5, 6, 7, 0, 0);

        camera.tick(MovementInput.straightAhead(), 0);
        camera.tick(MovementInput.straightAhead(), -1);
        camera.tick(MovementInput.straightAhead(), Double.NaN);

        assertEquals(5.0, camera.x(), EPSILON);
        assertEquals(6.0, camera.y(), EPSILON);
        assertEquals(7.0, camera.z(), EPSILON);
    }

    @Test
    void idleInputDoesNotMove() {
        EditorCamera camera = EditorCamera.atOrigin();

        camera.tick(MovementInput.NONE, 1.0);

        assertEquals(0.0, camera.z(), EPSILON);
    }

    @Test
    void rejectsNonFiniteConstructionAndInput() {
        assertThrows(IllegalArgumentException.class, () -> new EditorCamera(Double.NaN, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new EditorCamera(0, 0, 0, Float.POSITIVE_INFINITY, 0));
        assertThrows(IllegalArgumentException.class, () -> new MovementInput(2, 0, 0, false));
        assertThrows(IllegalArgumentException.class, () -> new MovementInput(0, Double.NaN, 0, false));
    }

    @Test
    void copyDoesNotAliasTheOriginal() {
        EditorCamera camera = new EditorCamera(1, 2, 3, 45, 10);
        camera.scaleSpeed(2);

        EditorCamera copy = camera.copy();
        camera.tick(MovementInput.straightAhead(), 1.0);

        assertNotSame(camera, copy);
        assertEquals(1.0, copy.x(), EPSILON);
        assertEquals(camera.speed(), copy.speed(), EPSILON);
        assertEquals(45.0f, copy.yaw(), EPSILON);
    }

    @Test
    void forwardMovementStaysHorizontalWhenLookingUpOrDown() {
        EditorCamera lookingUp = new EditorCamera(0, 10, 0, 0, -45);
        lookingUp.tick(MovementInput.straightAhead(), 0.5);
        assertEquals(0.0, lookingUp.x(), EPSILON);
        assertEquals(10.0, lookingUp.y(), EPSILON, "forward movement must stay in the horizontal plane");
        assertEquals(EditorCamera.DEFAULT_SPEED * 0.5, lookingUp.z(), EPSILON);

        EditorCamera lookingDown = new EditorCamera(0, 10, 0, 90, 60);
        lookingDown.tick(MovementInput.straightAhead(), 0.5);
        assertEquals(-EditorCamera.DEFAULT_SPEED * 0.5, lookingDown.x(), EPSILON);
        assertEquals(10.0, lookingDown.y(), EPSILON, "forward movement must stay in the horizontal plane");
        assertEquals(0.0, lookingDown.z(), EPSILON);
    }

    @Test
    void setSpeedClampsAndRejectsNonFinite() {
        EditorCamera camera = EditorCamera.atOrigin();

        camera.setSpeed(500.0);
        assertEquals(EditorCamera.MAX_SPEED, camera.speed(), EPSILON);

        camera.setSpeed(-10.0);
        assertEquals(EditorCamera.MIN_SPEED, camera.speed(), EPSILON);

        camera.setSpeed(24.5);
        assertEquals(24.5, camera.speed(), EPSILON);

        assertThrows(IllegalArgumentException.class, () -> camera.setSpeed(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> camera.setSpeed(Double.POSITIVE_INFINITY));
    }
}
