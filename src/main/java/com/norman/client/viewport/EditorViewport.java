package com.norman.client.viewport;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Shared state of the editor viewport: whether it is showing, the free camera, the dock geometry and
 * the off-screen target the world is rendered into.
 *
 * <p>Both the renderer (which renders the world into the target) and the screen (which blits the
 * target into the viewport rectangle) read from here, so they cannot disagree about the rectangle or
 * the target's pixel size.
 */
public final class EditorViewport {

    /** Top and bottom dock bar thickness in GUI pixels; the viewport is what is left in the middle. */
    public static final int PANEL_TOP = 20;
    public static final int PANEL_BOTTOM = 22;

    /**
     * The side panels take a share of the GUI width instead of a fixed number of pixels.
     *
     * <p>With a fixed width they took 62% of the screen at GUI scale 6 (a 2880 px window), which
     * left a narrow strip of viewport; a narrow viewport needs a very wide vertical field of view to
     * keep the main view's horizontal span, and that shows as badly stretched ground at the bottom.
     */
    private static final float PANEL_LEFT_FRACTION = 0.18f;
    private static final float PANEL_RIGHT_FRACTION = 0.20f;
    /** Keep the side panels wide enough for their title on tiny GUI sizes. */
    private static final int PANEL_SIDE_MIN = 64;

    private static final EditorCamera CAMERA = EditorCamera.atOrigin();

    private static boolean active;
    private static boolean snapPending = true;
    private static TextureTarget target;
    /**
     * Set by the host that currently presents the world view (the LDLib2 editor's viewport element)
     * to report the rectangle it draws the view into; {@code null} while the built-in dock layout is
     * in charge.
     */
    private static Rect presentationRect;

    // Where the player was when the editor opened, so closing the editor puts them back.
    private static Vec3 entryPosition;
    private static float entryYaw;
    private static float entryPitch;
    private static boolean entryFlying;

    private EditorViewport() {
    }

    /** A rectangle in GUI-scaled pixels. */
    public record Rect(int x, int y, int width, int height) {

        public int right() {
            return x + width;
        }

        public int bottom() {
            return y + height;
        }

        public boolean contains(double pointX, double pointY) {
            return pointX >= x && pointX < right() && pointY >= y && pointY < bottom();
        }
    }

    /**
     * How the world view is fitted into the docked viewport rectangle.
     *
     * <p>The viewport is narrower than the game window (the dock panels take their share of the
     * screen), while a game frame is wider than it is tall. Showing the complete game frame inside
     * such a rectangle without stretching it is only possible in two ways — bars, or a wider
     * vertical field of view — so the mode is a user choice (the P key while the editor is open).
     * The accepted default is {@link #WIDEN}.
     */
    public enum FrameMode {

        /**
         * The main view's whole frame, uniformly scaled down to the viewport width and letterboxed.
         * Every pixel covers the same world as in the main view; the bars show the panel colour.
         */
        LETTERBOX("letterbox"),

        /**
         * The main view's whole frame stays visible, but the vertical field of view widens until
         * the viewport is full: the same world scale as {@link #LETTERBOX} horizontally, no bars,
         * and more sky and ground above and below the main frame.
         */
        WIDEN("widen"),

        /**
         * The main view's vertical field of view at the viewport's own aspect ratio: fills the
         * viewport, but the horizontal field is narrower than the main view's (the old behaviour).
         */
        NATIVE("native");

        private final String label;

        FrameMode(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * Upper bound for {@link FrameMode#WIDEN}'s vertical field of view.
     *
     * <p>The perspective stretch at the top/bottom edge grows with the secant squared of half the
     * field of view: about 2.4x at 100° but 4.2x at 122° (the user reported the bottom of the
     * viewport looking badly stretched at 122°). Past this bound the frame is letterboxed instead of
     * widening further, so the image keeps the main view's horizontal span without extreme edges.
     */
    private static final float MAX_VIEW_FOV = 100.0f;

    /** {@link FrameMode#WIDEN} is the accepted presentation (user decision, 2026-11-27). */
    private static FrameMode frameMode = FrameMode.WIDEN;

    /** The main view's vertical FOV; the editor view derives its own field of view from it. */
    private static float lastMainFov = 70.0f;

    public static FrameMode frameMode() {
        return frameMode;
    }

    /** Cycles letterbox -> widen -> native (bound to P while the editor is open). */
    public static void cycleFrameMode() {
        FrameMode[] modes = FrameMode.values();
        frameMode = modes[(frameMode.ordinal() + 1) % modes.length];
    }

    /**
     * Records the main view's vertical FOV for {@link #presentation}.
     *
     * <p>Called by the view renderer every frame before the GUI is drawn, so the screen and the
     * renderer always derive the same rectangle from the same numbers.
     */
    public static void setMainFov(float fov) {
        if (fov > 1.0f) {
            lastMainFov = fov;
        }
    }

    public static boolean isActive() {
        return active;
    }

    public static void setActive(boolean value) {
        if (active == value) {
            return;
        }
        active = value;
        // Activation starts from the player again; deactivation makes the next activation do the same.
        snapPending = true;
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player == null) {
            return;
        }
        if (value) {
            // The player travels with the camera while the editor is open (chunk loading, see
            // EditorCameraController#syncPlayer); remember its exact pose so closing can put it back.
            entryPosition = player.position();
            entryYaw = player.getYRot();
            entryPitch = player.getXRot();
            entryFlying = player.getAbilities().flying;
            // Free flight: otherwise the player keeps falling while the camera is being moved, and the
            // F3 coordinates wobble every tick.
            player.getAbilities().flying = true;
            ViewportLog.event("editor open: player pose saved at {} yaw={} pitch={}",
                    ViewportLog.pos(entryPosition.x, entryPosition.y, entryPosition.z),
                    String.format("%.1f", entryYaw), String.format("%.1f", entryPitch));
        } else {
            player.getAbilities().flying = entryFlying;
            if (entryPosition != null) {
                ViewportLog.event("editor closing: player was at {} yaw={} pitch={}",
                        ViewportLog.pos(player.getX(), player.getY(), player.getZ()),
                        String.format("%.1f", player.getYRot()),
                        String.format("%.1f", player.getXRot()));
                // Straight back, no interpolation: the view must teleport home, not slide through the
                // world. The server accepts it because the editor session disables the movement check
                // (see OpenWorldEditor#onInitialize). Rotation is restored at every interpolation step
                // (body, head and the *O origins), so the main camera snaps to the saved pose on the
                // next frame instead of easing in from the editor view.
                player.setPos(entryPosition.x, entryPosition.y, entryPosition.z);
                player.setYRot(entryYaw);
                player.setXRot(entryPitch);
                player.setYHeadRot(entryYaw);
                player.yRotO = entryYaw;
                player.xRotO = entryPitch;
                player.xo = entryPosition.x;
                player.yo = entryPosition.y;
                player.zo = entryPosition.z;
                player.xOld = entryPosition.x;
                player.yOld = entryPosition.y;
                player.zOld = entryPosition.z;
                ViewportLog.event("editor closed: player pose restored to {} yaw={} pitch={}",
                        ViewportLog.pos(entryPosition.x, entryPosition.y, entryPosition.z),
                        String.format("%.1f", entryYaw), String.format("%.1f", entryPitch));
            }
        }
        player.setDeltaMovement(0.0, 0.0, 0.0);
        player.fallDistance = 0.0f;
    }

    public static EditorCamera camera() {
        return CAMERA;
    }

    /** True exactly once after activation, so the camera starts at the player's eyes. */
    public static boolean consumeSnap() {
        if (!snapPending) {
            return false;
        }
        snapPending = false;
        return true;
    }

    /** Left toolbox width in GUI pixels. */
    public static int panelLeft(int guiWidth) {
        return Math.max(PANEL_SIDE_MIN, Math.round(guiWidth * PANEL_LEFT_FRACTION));
    }

    /** Right inspector width in GUI pixels. */
    public static int panelRight(int guiWidth) {
        return Math.max(PANEL_SIDE_MIN, Math.round(guiWidth * PANEL_RIGHT_FRACTION));
    }

    /** The viewport rectangle for the current GUI size, in GUI-scaled pixels. */
    public static Rect viewportRect(int guiWidth, int guiHeight) {
        int left = panelLeft(guiWidth);
        int right = panelRight(guiWidth);
        return new Rect(
                left,
                PANEL_TOP,
                Math.max(0, guiWidth - left - right),
                Math.max(0, guiHeight - PANEL_TOP - PANEL_BOTTOM));
    }

    /** The current viewport rectangle for the live GUI size. */
    public static Rect viewportRect() {
        if (presentationRect != null && presentationRect.width() > 0 && presentationRect.height() > 0) {
            return presentationRect;
        }
        Minecraft client = Minecraft.getInstance();
        return viewportRect(client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScaledHeight());
    }

    /**
     * Reports the rectangle the world view is currently presented in, for hosts that are not the
     * built-in dock layout (the LDLib2 editor view). {@code null} restores the dock layout.
     */
    public static void setPresentationRect(Rect rect) {
        presentationRect = rect;
    }

    /** The world texture's rectangle and the vertical field of view it is rendered with. */
    public record Presentation(Rect rect, float fov) {
    }

    /**
     * The presentation for the current frame: where the world texture goes and which vertical field
     * of view to render it with.
     *
     * <p>All three modes keep the main view's horizontal world span visible; they differ only in how
     * the rest of the viewport is used:
     *
     * <ul>
     *   <li>{@link FrameMode#WIDEN}: the vertical field widens until the viewport is full (up to
     *       {@link #MAX_VIEW_FOV}); past the cap the frame is letterboxed instead.
     *   <li>{@link FrameMode#LETTERBOX}: the main view's frame exactly, letterboxed.
     *   <li>{@link FrameMode#NATIVE}: the main view's vertical field at the viewport's own aspect
     *       ratio, which narrows the horizontal span (the old behaviour).
     * </ul>
     *
     * <p>The image aspect is always derived from the vertical field of view, so the world is
     * rendered for the shape it is shown in — it is never stretched.
     */
    public static Presentation presentation(Window window, Rect viewport) {
        float mainFov = lastMainFov;
        if (viewport.width() <= 0 || viewport.height() <= 0) {
            return new Presentation(viewport, mainFov);
        }
        float windowAspect = (float) window.getWidth() / window.getHeight();
        if (!(windowAspect > 0.0f) || !Float.isFinite(windowAspect)) {
            return new Presentation(viewport, mainFov);
        }
        if (frameMode == FrameMode.NATIVE) {
            // The main vertical field at the viewport's aspect ratio; fills the viewport.
            return new Presentation(viewport, mainFov);
        }
        if (frameMode == FrameMode.LETTERBOX) {
            // The main view's whole frame: same aspect ratio as the window, letterboxed.
            return new Presentation(fit(viewport, windowAspect), mainFov);
        }
        // Half-height of the main view's horizontal span at unit distance; every mode keeps it.
        double horizontalHalfTan = Math.tan(Math.toRadians(mainFov) * 0.5) * windowAspect;
        float viewportAspect = (float) viewport.width() / viewport.height();
        if (viewportAspect >= windowAspect) {
            // Wider than the game frame: keep the vertical field, the sides simply show more world.
            return new Presentation(viewport, mainFov);
        }
        float widened = (float) Math.toDegrees(2.0 * Math.atan(horizontalHalfTan / viewportAspect));
        if (widened <= MAX_VIEW_FOV) {
            return new Presentation(viewport, widened);
        }
        // The cap bites: keep the horizontal span and letterbox the leftover height.
        float cappedAspect = (float) (horizontalHalfTan / Math.tan(Math.toRadians(MAX_VIEW_FOV) * 0.5));
        return new Presentation(fit(viewport, cappedAspect), MAX_VIEW_FOV);
    }

    /** The largest rectangle with the given aspect ratio that fits inside the viewport, centered. */
    private static Rect fit(Rect viewport, float aspect) {
        int width = viewport.width();
        int height = Math.round(width / aspect);
        if (height > viewport.height()) {
            height = viewport.height();
            width = Math.round(height * aspect);
        }
        width = Math.max(1, Math.min(viewport.width(), width));
        height = Math.max(1, Math.min(viewport.height(), height));
        return new Rect(
                viewport.x() + (viewport.width() - width) / 2,
                viewport.y() + (viewport.height() - height) / 2,
                width,
                height);
    }

    /** How far outside the image rectangle a mouse position may reach before the ray is clamped. */
    private static final double RAY_OVERSHOOT = 3.0;

    /**
     * The direction the cursor points at in the viewport view, in camera space: {@code x} right,
     * {@code y} up, {@code z} negative forward (so {@code (0,0,-1)} is the centre of the view).
     *
     * <p>Everything mouse-driven must be projected through the viewport's own projection — the
     * widened vertical FOV and the image rectangle — so that an operation matches what the viewport
     * shows instead of what the main screen's projection would show: the right-drag trackball now,
     * block picking later.
     */
    public static double[] viewRay(Minecraft client, double mouseX, double mouseY) {
        Presentation presentation = presentation(client.getWindow(), viewportRect());
        Rect image = presentation.rect();
        if (image.width() <= 0 || image.height() <= 0) {
            return new double[]{0.0, 0.0, -1.0};
        }
        double aspect = (double) image.width() / image.height();
        double halfTan = Math.tan(Math.toRadians(presentation.fov()) * 0.5);
        double nx = (mouseX - (image.x() + image.width() * 0.5)) / (image.width() * 0.5);
        double ny = ((image.y() + image.height() * 0.5) - mouseY) / (image.height() * 0.5);
        // Drags may leave the image; clamp so a wild excursion cannot produce a near-180° jump.
        nx = Math.max(-RAY_OVERSHOOT, Math.min(RAY_OVERSHOOT, nx));
        ny = Math.max(-RAY_OVERSHOOT, Math.min(RAY_OVERSHOOT, ny));
        double x = nx * halfTan * aspect;
        double y = ny * halfTan;
        double length = Math.sqrt(x * x + y * y + 1.0);
        return new double[]{x / length, y / length, -1.0 / length};
    }

    /**
     * The target's pixel size: the viewport rectangle converted from GUI-scaled pixels to window
     * pixels, so the world is rendered at native resolution rather than upscaled.
     *
     * @return {@code {width, height}}, or {@code null} when the window has no usable size yet
     */
    public static int[] targetSize(Rect rect) {
        var window = Minecraft.getInstance().getWindow();
        int guiWidth = window.getGuiScaledWidth();
        int guiHeight = window.getGuiScaledHeight();
        if (guiWidth <= 0 || guiHeight <= 0 || rect.width() <= 0 || rect.height() <= 0) {
            return null;
        }
        float scaleX = (float) window.getWidth() / guiWidth;
        float scaleY = (float) window.getHeight() / guiHeight;
        return new int[]{
                Math.max(1, Math.round(rect.width() * scaleX)),
                Math.max(1, Math.round(rect.height() * scaleY))
        };
    }

    /** The off-screen target, created or resized to the given pixel size. */
    public static TextureTarget target(int width, int height) {
        if (target == null) {
            target = new TextureTarget("OpenWorldEditor viewport", width, height, true, GpuFormat.RGBA8_UNORM);
        } else if (target.width != width || target.height != height) {
            target.resize(width, height);
        }
        return target;
    }

    /** The target last used, or {@code null} before the first viewport frame. */
    public static TextureTarget targetOrNull() {
        return target;
    }

    /** Releases the target's GPU resources (window shutdown / screen closed for good). */
    public static void destroyTarget() {
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }
}
