package com.norman.client.viewport;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.EmbeddedMachineGuiHost;
import com.norman.client.history.ClientHistoryEntry;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTools;
import com.norman.openworldeditor.engine.core.camera.CameraSmoothingMath;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import com.norman.openworldeditor.engine.core.camera.MovementInput;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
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

    /** Pivot distance when the view centre hits nothing: orbit around a sensible nearby point. */
    private static final double ORBIT_FALLBACK_DISTANCE = 24.0;
    /** Pivot distance limits, keeping orbit responsive without swinging wildly across chunks. */
    private static final double ORBIT_MIN_DISTANCE = 4.0;
    private static final double ORBIT_MAX_DISTANCE = 64.0;
    /** Degrees of CAD right-drag orbit turn per GUI pixel. */
    private static final double ORBIT_TURN_SENSITIVITY = 0.28;
    /**
     * Degrees of middle-drag look per GUI pixel, matching vanilla mouse look: dragging right turns
     * the view right (yaw increases), dragging down looks down (pitch increases).
     */
    private static final double LOOK_SENSITIVITY = 0.28;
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
    private static double orbitLastX;
    private static double orbitLastY;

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

    /** History recording snapshots for camera drags & coalesced WASD/wheel flight. */
    private static ClientHistoryEntry.CameraPose orbitStartPose;
    private static ClientHistoryEntry.CameraPose panStartPose;
    private static ClientHistoryEntry.CameraPose lookStartPose;
    private static ClientHistoryEntry.CameraPose flightStartPose;
    private static int flightIdleTicks;
    private static final int FLIGHT_COMMIT_IDLE_TICKS = 8;
    private static final double DOLLY_TAU_SECONDS = 0.045;
    private static final double MAX_PENDING_DOLLY_BLOCKS = 64.0;
    private static double pendingDollyBlocks;
    private static long lastFrameNanos;

    private EditorCameraController() {
    }

    /** Captures the active free camera pose and view-cube mode for undo/redo history. */
    public static ClientHistoryEntry.CameraPose capturePose() {
        EditorCamera camera = EditorViewport.camera();
        return new ClientHistoryEntry.CameraPose(
                camera.x(), camera.y(), camera.z(), camera.yaw(), camera.pitch(), viewMode);
    }

    /** Restores a previously captured camera pose without generating a new history entry. */
    public static void restorePose(ClientHistoryEntry.CameraPose pose) {
        if (pose == null) {
            return;
        }
        resetFlightRecording();
        orbiting = false;
        panning = false;
        looking = false;
        pendingDollyBlocks = 0.0;
        lastFrameNanos = 0L;
        orbitStartPose = null;
        panStartPose = null;
        lookStartPose = null;
        pendingDollyBlocks = 0.0;
        lastFrameNanos = 0L;
        viewMode = pose.viewMode() != null ? pose.viewMode() : ViewMode.PERSPECTIVE;
        EditorCamera camera = EditorViewport.camera();
        camera.setPosition(pose.x(), pose.y(), pose.z());
        camera.setRotation(pose.yaw(), pose.pitch());
    }

    /** Called once per client tick. */
    public static void tick(Minecraft client) {
        if (!EditorViewport.isActive() || client.player == null) {
            // A drag that was in progress when the editor closed must not survive into the next one.
            endOrbit();
            endPan();
            endLook();
            pendingDollyBlocks = 0.0;
            lastFrameNanos = 0L;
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
        boolean typing = com.norman.client.ui.mc26.EditorSession.isTextInputFocused()
                || (EmbeddedMachineGuiHost.isHostingActive() && !EmbeddedMachineGuiHost.allowsCameraFlight(client));
        boolean placementEraseModifier = !typing
                && EditorTools.active() == EditorTools.PLACEMENT
                && (InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_LEFT_CONTROL)
                        || InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_RIGHT_CONTROL));
        Options options = client.options;
        double forward = typing ? 0.0 : axis(client, screenOpen, options.keyUp, GLFW.GLFW_KEY_W)
                - axis(client, screenOpen, options.keyDown, GLFW.GLFW_KEY_S);
        double strafe = typing ? 0.0 : axis(client, screenOpen, options.keyRight, GLFW.GLFW_KEY_D)
                - axis(client, screenOpen, options.keyLeft, GLFW.GLFW_KEY_A);
        double descend = placementEraseModifier ? 0.0 : axis(client, screenOpen, options.keyShift, GLFW.GLFW_KEY_LEFT_SHIFT);
        double vertical = typing ? 0.0 : axis(client, screenOpen, options.keyJump, GLFW.GLFW_KEY_SPACE) - descend;
        boolean sprint = !typing && !placementEraseModifier
                && axis(client, screenOpen, options.keySprint, GLFW.GLFW_KEY_LEFT_CONTROL) > 0;
        double beforeX = camera.x();
        double beforeY = camera.y();
        double beforeZ = camera.z();
        camera.tick(new MovementInput(forward, strafe, vertical, sprint), 0.05);
        double dx = camera.x() - beforeX;
        double dy = camera.y() - beforeY;
        double dz = camera.z() - beforeZ;
        if (orbiting) {
            // Keys and the drag can be combined: the pivot must travel with the camera, or the
            // orbit would turn around a point the camera has left behind.
            pivotX += dx;
            pivotY += dy;
            pivotZ += dz;
        } else if (!panning && !looking) {
            if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 1.0e-5) {
                if (flightStartPose == null) {
                    flightStartPose = new ClientHistoryEntry.CameraPose(
                            beforeX, beforeY, beforeZ, camera.yaw(), camera.pitch(), viewMode);
                }
                flightIdleTicks = 0;
            } else if (flightStartPose != null) {
                if (++flightIdleTicks >= FLIGHT_COMMIT_IDLE_TICKS) {
                    ClientHistoryEntry.CameraPose after = capturePose();
                    ClientHistoryEntry.CameraPose start = flightStartPose;
                    resetFlightRecording();
                    ClientHistoryManager.recordCameraChange(start, after, "移动视角");
                }
            }
        }
        // Must run after the movement: the player is the chunk-loading anchor (see syncPlayer).
        if (!EmbeddedMachineGuiHost.isPlayerAnchored()) {
            syncPlayer(client, camera);
        }
    }

    private static void resetFlightRecording() {
        flightStartPose = null;
        flightIdleTicks = 0;
    }

    private static void flushFlightRecording() {
        if (flightStartPose != null) {
            ClientHistoryEntry.CameraPose start = flightStartPose;
            resetFlightRecording();
            ClientHistoryManager.recordCameraChange(start, capturePose(), "移动视角");
        }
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

    /** Whether right-drag orbit is allowed (locked views auto-unlock on drag). */
    public static boolean canOrbit() {
        return true;
    }

    /**
     * Called once per rendered frame from {@link ViewportRenderer} before camera extraction.
     *
     * <p>Drives active mouse drags directly from physical GLFW button state and scaled cursor
     * coordinates so drags stay smooth outside panel borders and never stall if a screen swallows
     * {@code mouseReleased} for right/middle mouse buttons.
     */
    public static void updatePointerDrags(Minecraft client) {
        if (!EditorViewport.isActive() || client.player == null) {
            return;
        }
        if (looking && !isButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_MIDDLE)) {
            endLook();
        }
        if (orbiting && !isButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_RIGHT)) {
            endOrbit();
        }
        if (panning && !isButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_LEFT)) {
            endPan();
        }
        long nowNanos = System.nanoTime();
        double dt = lastFrameNanos == 0L
                ? 0.016
                : Math.max(0.0, Math.min(0.05, (nowNanos - lastFrameNanos) / 1.0e9));
        lastFrameNanos = nowNanos;
        if (Math.abs(pendingDollyBlocks) > 1.0e-5) {
            double step = CameraSmoothingMath.consumeBudget(pendingDollyBlocks, dt, DOLLY_TAU_SECONDS);
            pendingDollyBlocks -= step;
            applyDollyStep(step);
        } else {
            pendingDollyBlocks = 0.0;
        }
        var window = client.getWindow();
        double mx = client.mouseHandler.getScaledXPos(window);
        double my = client.mouseHandler.getScaledYPos(window);
        if (looking) {
            look(mx, my);
        } else if (orbiting) {
            orbit(mx, my);
        } else if (panning) {
            pan(client, mx, my);
        }
        boolean leftDown = isButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        ClientBlueprintPreview.onFrameUpdate(client, mx, my, leftDown);
        if (!ClientBlueprintPreview.isPreviewActive() && !ClientBlueprintPreview.isDraggingGizmo()) {
            EditorTools.active().onFrameUpdate(client, mx, my, leftDown);
        }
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
        flushFlightRecording();
        ClientHistoryEntry.CameraPose beforePose = capturePose();
        endOrbit();
        endPan();
        endLook();
        pendingDollyBlocks = 0.0;
        lastFrameNanos = 0L;
        if (mode == ViewMode.PERSPECTIVE) {
            viewMode = ViewMode.PERSPECTIVE;
            ClientHistoryManager.recordCameraChange(beforePose, capturePose(), "视角 透视");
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
        ClientHistoryManager.recordCameraChange(beforePose, capturePose(), "切换视角 " + mode.name());
        ViewportLog.event("view mode: {} (pivot {}, distance {} blocks)",
                mode, ViewportLog.pos(pivotX, pivotY, pivotZ),
                String.format("%.1f", distance));
    }

    /** Returns to free navigation without moving the camera (used when the editor closes). */
    public static void resetViewMode() {
        viewMode = ViewMode.PERSPECTIVE;
        resetFlightRecording();
        orbitStartPose = null;
        panStartPose = null;
        lookStartPose = null;
        pendingDollyBlocks = 0.0;
        lastFrameNanos = 0L;
        orbiting = false;
        panning = false;
        looking = false;
        pendingDollyBlocks = 0.0;
        lastFrameNanos = 0L;
    }

    /**
     * Starts a CAD turntable orbit drag: orbits around the active selection box when visible in
     * front of the camera, or otherwise around the center geometry hit (clamped to a sane radius).
     * Automatically unlocks TOP/LEFT/RIGHT locked view back to {@link ViewMode#PERSPECTIVE}.
     */
    public static void beginOrbit(Minecraft client, double mouseX, double mouseY) {
        if (!EditorViewport.isActive()) {
            return;
        }
        flushFlightRecording();
        ClientHistoryEntry.CameraPose beforePose = capturePose();
        if (viewMode != ViewMode.PERSPECTIVE) {
            viewMode = ViewMode.PERSPECTIVE;
            ViewportLog.event("view mode unlocked to PERSPECTIVE by right-drag orbit");
        }
        endPan();
        endLook();
        EditorCamera camera = EditorViewport.camera();
        if (!selectSelectionPivot(camera)) {
            orbitDistance = Math.max(ORBIT_MIN_DISTANCE,
                    Math.min(ORBIT_MAX_DISTANCE, pivotDistance(client, camera)));
            double[] view = camera.viewVector();
            pivotX = camera.x() + view[0] * orbitDistance;
            pivotY = camera.y() + view[1] * orbitDistance;
            pivotZ = camera.z() + view[2] * orbitDistance;
        }
        orbitLastX = mouseX;
        orbitLastY = mouseY;
        orbitStartPose = beforePose;
        orbiting = true;
        ViewportLog.event("orbit begin: pivot {}, distance {} blocks",
                ViewportLog.pos(pivotX, pivotY, pivotZ),
                String.format("%.1f", orbitDistance));
    }

    private static boolean selectSelectionPivot(EditorCamera camera) {
        double cx;
        double cy;
        double cz;
        if (ClientBlueprintPreview.isFineTuneStage()) {
            double[] previewCenter = ClientBlueprintPreview.gizmoCenter();
            cx = previewCenter[0];
            cy = previewCenter[1];
            cz = previewCenter[2];
        } else if (ClientBlueprintPreview.isCoarseStage()) {
            return false;
        } else {
            BlockBox box = EditorTools.BOX_SELECT.liveDisplayBox();
            if (box == null) {
                return false;
            }
            cx = (box.minX() + box.maxX() + 1.0) * 0.5;
            cy = (box.minY() + box.maxY() + 1.0) * 0.5;
            cz = (box.minZ() + box.maxZ() + 1.0) * 0.5;
        }
        double vx = cx - camera.x();
        double vy = cy - camera.y();
        double vz = cz - camera.z();
        double dist = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (dist < 2.0 || dist > 96.0) {
            return false;
        }
        double[] view = camera.viewVector();
        double dot = (vx * view[0] + vy * view[1] + vz * view[2]) / dist;
        if (dot <= 0.25) {
            return false;
        }
        pivotX = cx;
        pivotY = cy;
        pivotZ = cz;
        orbitDistance = dist;
        return true;
    }

    /** One CAD turntable orbit step towards the current cursor position (right button held). */
    public static void orbit(double mouseX, double mouseY) {
        if (!orbiting) {
            return;
        }
        double dx = mouseX - orbitLastX;
        double dy = mouseY - orbitLastY;
        orbitLastX = mouseX;
        orbitLastY = mouseY;
        if (dx == 0.0 && dy == 0.0) {
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        camera.look(dx * ORBIT_TURN_SENSITIVITY, dy * ORBIT_TURN_SENSITIVITY);
        double[] view = camera.viewVector();
        camera.setPosition(
                pivotX - view[0] * orbitDistance,
                pivotY - view[1] * orbitDistance,
                pivotZ - view[2] * orbitDistance);
    }

    public static void endOrbit() {
        boolean wasOrbiting = orbiting;
        orbiting = false;
        ClientHistoryEntry.CameraPose start = orbitStartPose;
        orbitStartPose = null;
        if (wasOrbiting && start != null) {
            ClientHistoryManager.recordCameraChange(start, capturePose(), "旋转视角");
        }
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
        flushFlightRecording();
        ClientHistoryEntry.CameraPose beforePose = capturePose();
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
        panStartPose = beforePose;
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
        boolean wasPanning = panning;
        panning = false;
        ClientHistoryEntry.CameraPose start = panStartPose;
        panStartPose = null;
        if (wasPanning && start != null) {
            ClientHistoryManager.recordCameraChange(start, capturePose(), "平移视角");
        }
    }

    /**
     * Starts a middle-drag look, unlocking TOP/LEFT/RIGHT locked view back to free perspective.
     */
    public static void beginLook(Minecraft client, double mouseX, double mouseY) {
        if (!EditorViewport.isActive()) {
            return;
        }
        flushFlightRecording();
        ClientHistoryEntry.CameraPose beforePose = capturePose();
        if (viewMode != ViewMode.PERSPECTIVE) {
            viewMode = ViewMode.PERSPECTIVE;
            ViewportLog.event("view mode unlocked to PERSPECTIVE by middle-drag look");
        }
        endOrbit();
        endPan();
        lookStartPose = beforePose;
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
        boolean wasLooking = looking;
        looking = false;
        ClientHistoryEntry.CameraPose start = lookStartPose;
        lookStartPose = null;
        if (wasLooking && start != null) {
            ClientHistoryManager.recordCameraChange(start, capturePose(), "调整视角");
        }
    }

    private static boolean isRightButtonDown(Minecraft client) {
        return isButtonDown(client, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
    }

    /** True while a physical mouse button is held (used to recover from a lost release). */
    private static boolean isButtonDown(Minecraft client, int button) {
        long handle = client.getWindow().handle();
        return handle != 0L && GLFW.glfwGetMouseButton(handle, button) == GLFW.GLFW_PRESS;
    }

    /** Accumulates smooth wheel dolly distance along the view direction. */
    public static void dolly(double blocks) {
        if (blocks == 0.0 || !Double.isFinite(blocks)) {
            return;
        }
        if (!panning && !orbiting && !looking && flightStartPose == null) {
            flightStartPose = capturePose();
        }
        flightIdleTicks = 0;
        pendingDollyBlocks = Math.max(-MAX_PENDING_DOLLY_BLOCKS,
                Math.min(MAX_PENDING_DOLLY_BLOCKS, pendingDollyBlocks + blocks));
    }

    private static void applyDollyStep(double blocks) {
        if (blocks == 0.0) {
            return;
        }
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
    public static double[] worldDirection(Minecraft client, EditorCamera camera, double mouseX, double mouseY) {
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
