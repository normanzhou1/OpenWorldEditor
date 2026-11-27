package com.norman.client.viewport;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import com.norman.openworldeditor.engine.core.camera.MovementInput;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.lwjgl.glfw.GLFW;

/**
 * Drives the free editor camera from the editor UI:
 *
 * <ul>
 *   <li><b>Horizontal translation</b> — W/A/S/D move along the horizontal projection of the view
 *       (pitch never lifts the camera) and Space/Shift move along world Y (see
 *       {@link EditorCamera#tick}).
 *   <li><b>Trackball orbit</b> — a right-drag grabs the direction under the cursor and orbits the
 *       camera around the geometry it looks at. The grab is projected through the viewport's own
 *       projection (widened vertical FOV, letterboxed image rectangle), so the orbit angle matches
 *       what the viewport shows instead of the main screen's projection.
 *   <li><b>Wheel dolly</b> — the camera slides along its view direction.
 * </ul>
 *
 * <p>The player entity follows the camera every tick: the server only streams chunks around a
 * player, so the player is the chunk-loading anchor while the editor is open (see
 * {@link #syncPlayer}).
 */
public final class EditorCameraController {

    /** Pivot distance when the view centre hits nothing: orbit around a far point instead of slicing. */
    private static final double ORBIT_FALLBACK_DISTANCE = 32.0;
    /** Pivot distance limits, so a wall right in front of the camera does not make orbiting spin. */
    private static final double ORBIT_MIN_DISTANCE = 4.0;
    private static final double ORBIT_MAX_DISTANCE = 192.0;
    /**
     * Multiplier on the trackball angle. The user asked for slower twice (1.0 → 0.4 → 0.2); this is
     * the third reduction, so orbit inputs are deliberately gentle.
     */
    private static final double ORBIT_SENSITIVITY = 0.12;
    /**
     * Degrees of middle-drag look per GUI pixel, matching the feel of vanilla mouse look: dragging
     * right turns the view right (yaw increases), dragging down looks down (pitch increases).
     */
    private static final double LOOK_SENSITIVITY = 0.15;
    /**
     * Distance the camera is placed at when switching to a locked view (top / left / right).
     *
     * <p>The switch keeps the point the camera is looking at and only changes the viewing
     * direction around it, so the scene does not jump sideways. That distance is the terrain hit
     * along the current view when there is one; the floor stops a wall right in front of the
     * camera from putting the new eye inside the wall.
     */
    private static final double LOCKED_VIEW_MIN_DISTANCE = 24.0;

    /**
     * A fixed viewing direction the camera can be locked to.
     *
     * <p>These are the faces of the editor's view cube: {@link #TOP} looks straight down at the
     * pivot, the two side views look horizontally at it from the west/east. Right-drag rotation is
     * disabled while one is active — a modelling tool's orthographic-style views are not meant to
     * be turned, and the cube is the way back to free navigation. Translation (WASD / Space /
     * Shift), wheel dolly and chunk following keep working, because they only read the yaw.
     */
    public enum ViewMode {
        PERSPECTIVE("perspective", 0.0f, 0.0f),
        /** Looking straight down, north up — Minecraft yaw 180 puts -Z (north) at the top. */
        TOP("top", 180.0f, 90.0f),
        /** Looking east from the west side of the pivot, south on the right. */
        LEFT("left", 270.0f, 0.0f),
        /** Looking west from the east side of the pivot, north on the right. */
        RIGHT("right", 90.0f, 0.0f);

        private final String key;
        private final float yaw;
        private final float pitch;

        ViewMode(String key, float yaw, float pitch) {
            this.key = key;
            this.yaw = yaw;
            this.pitch = pitch;
        }

        /** Translation key of this mode's display name. */
        public String translationKey() {
            return "view.openworldeditor.camera.mode." + key;
        }
    }

    private static ViewMode viewMode = ViewMode.PERSPECTIVE;

    private static boolean orbiting;
    private static double pivotX;
    private static double pivotY;
    private static double pivotZ;
    private static double orbitDistance;
    /** Unit world direction grabbed at drag start; it is kept under the cursor for the whole drag. */
    private static double[] grabDirection;

    /** Left-drag photo-viewer pan: the world point grabbed at press stays under the cursor. */
    private static boolean panning;
    private static double panAnchorX;
    private static double panAnchorY;
    private static double panAnchorZ;
    private static double panDistance;

    /** Middle-drag free look, with the vanilla-style crosshair shown while it is active. */
    private static boolean looking;
    private static double lookLastX;
    private static double lookLastY;

    private EditorCameraController() {
    }

    /** Called once per client tick. */
    public static void tick(Minecraft client) {
        if (!EditorViewport.isActive() || client.player == null) {
            // A drag that was in progress when the editor closed must not survive into the next one.
            endOrbit();
            endPan();
            endLook();
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        if (orbiting && !isRightButtonDown(client)) {
            // The release event is lost when the cursor leaves the window; recover on the next tick.
            endOrbit();
        }
        if (panning && !isButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_LEFT)) {
            endPan();
        }
        if (looking && !isButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_MIDDLE)) {
            endLook();
        }
        if (EditorViewport.consumeSnap()) {
            Vec3 eye = client.player.getEyePosition();
            camera.setPosition(eye.x, eye.y, eye.z);
            // Start facing where the player was looking; the viewport mouse owns the rotation after.
            camera.setRotation(client.player.getYRot(1.0f), client.player.getXRot(1.0f));
        }
        // While a screen is open Minecraft stops feeding key presses into KeyMappings, so their
        // isDown() state would freeze at its last value. Read the physical keys directly then. A
        // focused text input means the keys belong to the field, not to the camera.
        boolean screenOpen = client.gui.screen() != null;
        boolean typing = com.norman.client.ldlib.EditorSession.isTextInputFocused();
        Options options = client.options;
        double forward = typing ? 0.0 : axis(client, screenOpen, options.keyUp, GLFW.GLFW_KEY_W)
                - axis(client, screenOpen, options.keyDown, GLFW.GLFW_KEY_S);
        double strafe = typing ? 0.0 : axis(client, screenOpen, options.keyRight, GLFW.GLFW_KEY_D)
                - axis(client, screenOpen, options.keyLeft, GLFW.GLFW_KEY_A);
        double vertical = typing ? 0.0 : axis(client, screenOpen, options.keyJump, GLFW.GLFW_KEY_SPACE)
                - axis(client, screenOpen, options.keyShift, GLFW.GLFW_KEY_LEFT_SHIFT);
        boolean sprint = !typing
                && axis(client, screenOpen, options.keySprint, GLFW.GLFW_KEY_LEFT_CONTROL) > 0;
        double beforeX = camera.x();
        double beforeY = camera.y();
        double beforeZ = camera.z();
        camera.tick(new MovementInput(forward, strafe, vertical, sprint), 0.05);
        if (orbiting) {
            // Keys and the drag can be combined: the pivot must travel with the camera, or the
            // orbit would turn around a point the camera has left behind.
            pivotX += camera.x() - beforeX;
            pivotY += camera.y() - beforeY;
            pivotZ += camera.z() - beforeZ;
        }
        // Must run after the movement: the player is the chunk-loading anchor (see syncPlayer).
        syncPlayer(client, camera);
    }

    /** True while a right-drag trackball orbit is in progress. */
    public static boolean isOrbiting() {
        return orbiting;
    }

    /** True while a left-drag pan is in progress (the world follows the cursor). */
    public static boolean isPanning() {
        return panning;
    }

    /** True while a middle-drag look is in progress; the viewport draws its crosshair then. */
    public static boolean isLooking() {
        return looking;
    }

    /** Sets the free-camera flight speed in blocks per second (the bottom-bar slider). */
    public static void setSpeed(double speed) {
        EditorViewport.camera().setSpeed(speed);
    }

    /** The free-camera flight speed in blocks per second. */
    public static double speed() {
        return EditorViewport.camera().speed();
    }

    /** The facing the camera is locked to; {@link ViewMode#PERSPECTIVE} for free navigation. */
    public static ViewMode viewMode() {
        return viewMode;
    }

    /** Whether right-drag orbit is allowed. A locked view (top / left / right) refuses it. */
    public static boolean canOrbit() {
        return viewMode == ViewMode.PERSPECTIVE;
    }

    /**
     * Locks the camera to one of the view-cube facings, or releases it again.
     *
     * <p>The eye is placed on the new viewing direction at the current pivot distance, keeping the
     * world point that was being looked at: the view turns around that point instead of flying off
     * somewhere else. Movement, dolly and the player follow keep working afterwards — they are
     * expressed in yaw, and the locked yaws are ordinary yaws.
     */
    public static void setViewMode(ViewMode mode) {
        if (mode == null || mode == viewMode) {
            return;
        }
        endOrbit();
        endPan();
        endLook();
        if (mode == ViewMode.PERSPECTIVE) {
            viewMode = ViewMode.PERSPECTIVE;
            return;
        }
        if (!EditorViewport.isActive()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        EditorCamera camera = EditorViewport.camera();
        double distance = Math.max(LOCKED_VIEW_MIN_DISTANCE,
                Math.min(ORBIT_MAX_DISTANCE, pivotDistance(client, camera)));
        double[] oldView = camera.viewVector();
        double pivotX = camera.x() + oldView[0] * distance;
        double pivotY = camera.y() + oldView[1] * distance;
        double pivotZ = camera.z() + oldView[2] * distance;

        viewMode = mode;
        camera.setRotation(mode.yaw, mode.pitch);
        double[] newView = camera.viewVector();
        camera.setPosition(
                pivotX - newView[0] * distance,
                pivotY - newView[1] * distance,
                pivotZ - newView[2] * distance);
        ViewportLog.event("view mode: {} (pivot {}, distance {} blocks)",
                mode, ViewportLog.pos(pivotX, pivotY, pivotZ),
                String.format("%.1f", distance));
    }

    /** Returns to free navigation without moving the camera (used when the editor closes). */
    public static void resetViewMode() {
        viewMode = ViewMode.PERSPECTIVE;
        endOrbit();
        endPan();
        endLook();
    }

    /**
     * Starts a trackball drag at a GUI mouse position: the world direction under the cursor is
     * grabbed and the camera starts orbiting around the geometry on the view axis.
     */
    public static void beginOrbit(Minecraft client, double mouseX, double mouseY) {
        if (!EditorViewport.isActive() || !canOrbit()) {
            return;
        }
        endPan();
        endLook();
        EditorCamera camera = EditorViewport.camera();
        double[] grab = worldDirection(client, camera, mouseX, mouseY);
        if (grab == null) {
            return;
        }
        orbitDistance = pivotDistance(client, camera);
        double[] view = camera.viewVector();
        pivotX = camera.x() + view[0] * orbitDistance;
        pivotY = camera.y() + view[1] * orbitDistance;
        pivotZ = camera.z() + view[2] * orbitDistance;
        grabDirection = grab;
        orbiting = true;
    }

    /** One trackball step towards the current cursor position (called while the right button drags). */
    public static void orbit(Minecraft client, double mouseX, double mouseY) {
        if (!orbiting) {
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] target = worldDirection(client, camera, mouseX, mouseY);
        if (target == null) {
            return;
        }
        // Rotation that brings the grabbed world direction back under the cursor...
        double[] rotation = rotationBetween(target, grabDirection);
        if (rotation == null) {
            return;
        }
        rotation[3] *= ORBIT_SENSITIVITY;
        // ...applied to the camera's offset from the pivot orbits the camera by the same angle, so
        // the grabbed geometry follows the pointer instead of sliding under it.
        double ox = camera.x() - pivotX;
        double oy = camera.y() - pivotY;
        double oz = camera.z() - pivotZ;
        double[] rotated = rotate(ox, oy, oz, rotation);
        double length = Math.max(1.0e-4, orbitDistance);
        double[] view = {-rotated[0] / length, -rotated[1] / length, -rotated[2] / length};
        camera.setRotation(
                (float) Math.toDegrees(Math.atan2(-view[0], view[2])),
                (float) Math.toDegrees(Math.asin(-view[1])));
        // Pitch clamps at the poles, so take the position from the clamped view: the camera then
        // still looks at the pivot instead of drifting off it.
        double[] clamped = camera.viewVector();
        camera.setPosition(
                pivotX - clamped[0] * length,
                pivotY - clamped[1] * length,
                pivotZ - clamped[2] * length);
    }

    public static void endOrbit() {
        orbiting = false;
        grabDirection = null;
    }

    /**
     * Starts a left-drag pan.
     *
     * <p>The world point under the cursor at press time is remembered and kept under the cursor for
     * the whole drag — the photo-viewer gesture: the image moves with the hand, so the camera moves
     * the opposite way. The grabbed point sits on the plane at the current pivot distance (terrain
     * hit when there is one), which gives a scale that matches the geometry being looked at.
     */
    public static void beginPan(Minecraft client, double mouseX, double mouseY) {
        if (!EditorViewport.isActive()) {
            return;
        }
        endOrbit();
        endLook();
        EditorCamera camera = EditorViewport.camera();
        double[] direction = worldDirection(client, camera, mouseX, mouseY);
        if (direction == null) {
            return;
        }
        panDistance = Math.max(ORBIT_MIN_DISTANCE,
                Math.min(ORBIT_MAX_DISTANCE, pivotDistance(client, camera)));
        panAnchorX = camera.x() + direction[0] * panDistance;
        panAnchorY = camera.y() + direction[1] * panDistance;
        panAnchorZ = camera.z() + direction[2] * panDistance;
        panning = true;
        ViewportLog.event("pan begin: anchor {}, distance {} blocks",
                ViewportLog.pos(panAnchorX, panAnchorY, panAnchorZ),
                String.format("%.1f", panDistance));
    }

    /** One pan step towards the current cursor position (left button held). */
    public static void pan(Minecraft client, double mouseX, double mouseY) {
        if (!panning) {
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] direction = worldDirection(client, camera, mouseX, mouseY);
        if (direction == null) {
            return;
        }
        camera.setPosition(
                panAnchorX - direction[0] * panDistance,
                panAnchorY - direction[1] * panDistance,
                panAnchorZ - direction[2] * panDistance);
    }

    public static void endPan() {
        panning = false;
    }

    /**
     * Starts a middle-drag look. Only free perspective accepts it; a locked view stays locked.
     */
    public static void beginLook(Minecraft client, double mouseX, double mouseY) {
        if (!EditorViewport.isActive() || viewMode != ViewMode.PERSPECTIVE) {
            return;
        }
        endOrbit();
        endPan();
        looking = true;
        lookLastX = mouseX;
        lookLastY = mouseY;
        ViewportLog.event("look begin at ({}, {})", String.format("%.0f", mouseX), String.format("%.0f", mouseY));
    }

    /** One vanilla-style look step: dragging right turns right, dragging down looks down. */
    public static void look(double mouseX, double mouseY) {
        if (!looking) {
            return;
        }
        double deltaX = mouseX - lookLastX;
        double deltaY = mouseY - lookLastY;
        lookLastX = mouseX;
        lookLastY = mouseY;
        if (deltaX == 0.0 && deltaY == 0.0) {
            return;
        }
        EditorViewport.camera().look(deltaX * LOOK_SENSITIVITY, deltaY * LOOK_SENSITIVITY);
    }

    public static void endLook() {
        looking = false;
    }

    private static boolean isRightButtonDown(Minecraft client) {
        return isButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
    }

    /** True while a physical mouse button is held (used to recover from a lost release). */
    private static boolean isButtonDown(Minecraft client, int button) {
        long handle = client.getWindow().handle();
        return handle != 0L && GLFW.glfwGetMouseButton(handle, button) == GLFW.GLFW_PRESS;
    }

    /** Moves the camera along its view direction, in blocks (wheel dolly). */
    public static void dolly(double blocks) {
        EditorCamera camera = EditorViewport.camera();
        double[] view = camera.viewVector();
        double dx = view[0] * blocks;
        double dy = view[1] * blocks;
        double dz = view[2] * blocks;
        camera.setPosition(camera.x() + dx, camera.y() + dy, camera.z() + dz);
        if (orbiting) {
            pivotX += dx;
            pivotY += dy;
            pivotZ += dz;
        }
        if (panning) {
            panAnchorX += dx;
            panAnchorY += dy;
            panAnchorZ += dz;
        }
    }

    /**
     * The world-space unit direction of the viewport ray under a GUI mouse position, or {@code null}
     * when the editor is not showing. This is the only place mouse positions become view directions.
     */
    private static double[] worldDirection(Minecraft client, EditorCamera camera, double mouseX, double mouseY) {
        if (!EditorViewport.isActive()) {
            return null;
        }
        // Camera-space ray: x right, y up, z negative forward.
        double[] ray = EditorViewport.viewRay(client, mouseX, mouseY);
        double[] view = camera.viewVector();
        double[] right = camera.rightVector();
        // Minecraft's camera has no roll, so its up vector is right x view.
        double[] up = {
                right[1] * view[2] - right[2] * view[1],
                right[2] * view[0] - right[0] * view[2],
                right[0] * view[1] - right[1] * view[0]
        };
        double[] world = {
                ray[0] * right[0] + ray[1] * up[0] - ray[2] * view[0],
                ray[0] * right[1] + ray[1] * up[1] - ray[2] * view[1],
                ray[0] * right[2] + ray[1] * up[2] - ray[2] * view[2]
        };
        double length = Math.sqrt(world[0] * world[0] + world[1] * world[1] + world[2] * world[2]);
        if (length < 1.0e-9) {
            return null;
        }
        return new double[]{world[0] / length, world[1] / length, world[2] / length};
    }

    /**
     * The orbit radius: the distance to the geometry on the view axis, so orbiting turns around what
     * is actually being looked at (a fixed radius swings the whole scene when standing far away).
     */
    private static double pivotDistance(Minecraft client, EditorCamera camera) {
        if (client.level == null) {
            return ORBIT_FALLBACK_DISTANCE;
        }
        Vec3 from = new Vec3(camera.x(), camera.y(), camera.z());
        double[] view = camera.viewVector();
        Vec3 to = from.add(view[0] * ORBIT_MAX_DISTANCE, view[1] * ORBIT_MAX_DISTANCE,
                view[2] * ORBIT_MAX_DISTANCE);
        BlockHitResult hit = client.level.clip(new ClipContext(
                from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) {
            return ORBIT_FALLBACK_DISTANCE;
        }
        return Math.max(ORBIT_MIN_DISTANCE,
                Math.min(ORBIT_MAX_DISTANCE, from.distanceTo(hit.getLocation())));
    }

    /** Axis-angle rotation taking one unit direction to another; {@code null} when they agree. */
    private static double[] rotationBetween(double[] from, double[] to) {
        double dot = Math.max(-1.0, Math.min(1.0,
                from[0] * to[0] + from[1] * to[1] + from[2] * to[2]));
        double axisX = from[1] * to[2] - from[2] * to[1];
        double axisY = from[2] * to[0] - from[0] * to[2];
        double axisZ = from[0] * to[1] - from[1] * to[0];
        double axisLength = Math.sqrt(axisX * axisX + axisY * axisY + axisZ * axisZ);
        double angle = Math.acos(dot);
        if (axisLength < 1.0e-6) {
            if (angle < 1.0e-4) {
                return null;
            }
            // Opposite directions: any perpendicular axis will do.
            axisX = Math.abs(from[1]) < 0.9 ? -from[2] : 0.0;
            axisY = Math.abs(from[1]) < 0.9 ? 0.0 : from[2];
            axisZ = Math.abs(from[1]) < 0.9 ? from[0] : -from[1];
            axisLength = Math.sqrt(axisX * axisX + axisY * axisY + axisZ * axisZ);
            if (axisLength < 1.0e-6) {
                return null;
            }
        }
        return new double[]{axisX / axisLength, axisY / axisLength, axisZ / axisLength, angle};
    }

    /** Rodrigues rotation of a vector by the axis-angle returned by {@link #rotationBetween}. */
    private static double[] rotate(double x, double y, double z, double[] rotation) {
        double axisX = rotation[0];
        double axisY = rotation[1];
        double axisZ = rotation[2];
        double angle = rotation[3];
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double dot = axisX * x + axisY * y + axisZ * z;
        double crossX = axisY * z - axisZ * y;
        double crossY = axisZ * x - axisX * z;
        double crossZ = axisX * y - axisY * x;
        double oneMinusCos = 1.0 - cos;
        return new double[]{
                x * cos + crossX * sin + axisX * dot * oneMinusCos,
                y * cos + crossY * sin + axisY * dot * oneMinusCos,
                z * cos + crossZ * sin + axisZ * dot * oneMinusCos
        };
    }

    /**
     * Keeps the player entity under the editor camera.
     *
     * <p>The server only loads and streams chunks around a player, so a camera that flies away from
     * the player looks at unloaded terrain (the far view turns into void) — the "render centre follows
     * the camera" requirement of the design guide (§5.1). Moving the player with the camera makes the
     * normal chunk pipeline do the work: the server sends the chunks around the camera, the client
     * renders them, and nothing needs a custom ticket.
     *
     * <p>Two server rules shape this: a single movement packet may not cover more than ten blocks
     * ("moved too quickly", {@code movedDist - expectedDist > 100 * packets}), and a packet that puts
     * the player's box into blocks is rejected as well. So the player follows in small steps and only
     * moves to collision-free positions; when it cannot follow, the chunks simply load a little later.
     *
     * <p>The camera's position is its eye, the player's is its feet, hence the eye-height offset —
     * without it every open/close cycle lifted the player by one eye height.
     */
    private static void syncPlayer(Minecraft client, EditorCamera camera) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            return;
        }
        double targetX = camera.x();
        double targetY = camera.y() - player.getEyeHeight();
        double targetZ = camera.z();
        double stepX = targetX - player.getX();
        double stepY = targetY - player.getY();
        double stepZ = targetZ - player.getZ();
        double distance = Math.sqrt(stepX * stepX + stepY * stepY + stepZ * stepZ);
        if (distance > MAX_PLAYER_STEP) {
            double scale = MAX_PLAYER_STEP / distance;
            stepX *= scale;
            stepY *= scale;
            stepZ *= scale;
        }
        if (!client.level.noCollision(player, player.getBoundingBox().move(stepX, stepY, stepZ))) {
            // fly over obstacles instead of pushing the player into them
            if (client.level.noCollision(player, player.getBoundingBox().move(stepX, 0.0, stepZ))) {
                stepY = 0.0;
            } else if (client.level.noCollision(player, player.getBoundingBox().move(0.0, MAX_PLAYER_STEP, 0.0))) {
                stepX = 0.0;
                stepY = MAX_PLAYER_STEP;
                stepZ = 0.0;
            } else {
                return;
            }
        }
        player.setPos(player.getX() + stepX, player.getY() + stepY, player.getZ() + stepZ);
        player.setYRot(camera.yaw());
        player.setXRot(camera.pitch());
        player.setDeltaMovement(0.0, 0.0, 0.0);
        player.fallDistance = 0.0f;
    }

    /** Blocks the player may travel per tick; must stay below the server's ten-block packet limit. */
    private static final double MAX_PLAYER_STEP = 8.0;

    /** {@code 1} when the binding is down, {@code 0} otherwise. */
    private static double axis(Minecraft client, boolean screenOpen, KeyMapping mapping, int glfwKey) {
        boolean down = screenOpen
                ? InputConstants.isKeyDown(client.getWindow(), glfwKey)
                : mapping.isDown();
        return down ? 1.0 : 0.0;
    }
}
