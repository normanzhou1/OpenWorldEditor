package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.client.font.LDFonts;
import com.lowdragmc.lowdraglib2.client.shader.LDLibRenderPipelines;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.IGUIContext;
import com.norman.client.viewport.EditorCameraController;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.joml.Vector2f;

/**
 * The view cube: an isometric cube whose three visible faces are the camera presets.
 *
 * <p>Clicking the top face locks the camera to the top view, the left/right faces to the side views.
 * Clicking the face that is already active goes back to free perspective navigation — the same
 * gesture both ways, no extra button to find. Hovering highlights the face under the cursor.
 *
 * <p>Drawn with LDLib2's coloured-triangle render state, so the faces scale with the pane instead of
 * being a fixed bitmap; the face captions are drawn with the same font the rest of the editor uses.
 */
public class ViewCubeElement extends UIElement {

    public enum Face {
        TOP,
        LEFT,
        RIGHT
    }

    private static final int COLOR_TOP = 0xFF4A5F76;
    private static final int COLOR_LEFT = 0xFF31404F;
    private static final int COLOR_RIGHT = 0xFF3A4B5C;

    private static final int COLOR_TOP_ACTIVE = 0xFF3D7FBE;
    private static final int COLOR_LEFT_ACTIVE = 0xFF2F639A;
    private static final int COLOR_RIGHT_ACTIVE = 0xFF356FA8;

    private static final int COLOR_HOVER = 0xFFB9E0FF;
    private static final int COLOR_EDGE = 0xFF7FA3C4;

    private static final int COLOR_LABEL = 0xFFD7E4F0;
    private static final int COLOR_LABEL_ACTIVE = 0xFFFFFFFF;

    private static final Component LABEL_TOP = Component.translatable("view.openworldeditor.cube.top");
    private static final Component LABEL_LEFT = Component.translatable("view.openworldeditor.cube.left");
    private static final Component LABEL_RIGHT = Component.translatable("view.openworldeditor.cube.right");

    /** Which face the cursor is over, or {@code null}. */
    private Face hovered;

    public ViewCubeElement() {
        // No size here on purpose: the box is sized by the pane that inserts it. A heightPercent(100)
        // left over from a constructor would make it eat the whole pane and push the captions below
        // the screen edge.
        addEventListener(UIEvents.MOUSE_MOVE, this::onMouseMove);
        addEventListener(UIEvents.MOUSE_LEAVE, event -> hovered = null);
        // React on the press, not on CLICK: a tooltip the cube itself owns appears under the pointer
        // while it is hovered, and relying on press/release landing on the same element made the
        // second face click unreliable. The press is also what every other editor tool uses.
        addEventListener(UIEvents.MOUSE_DOWN, this::onMouseDown);
    }

    private void onMouseMove(UIEvent event) {
        hovered = faceAt(event.x, event.y);
    }

    private void onMouseDown(UIEvent event) {
        if (event.button != 0) {
            return;
        }
        Face face = faceAt(event.x, event.y);
        if (face == null) {
            return;
        }
        EditorCameraController.ViewMode target = switch (face) {
            case TOP -> EditorCameraController.ViewMode.TOP;
            case LEFT -> EditorCameraController.ViewMode.LEFT;
            case RIGHT -> EditorCameraController.ViewMode.RIGHT;
        };
        // The active face is its own toggle: clicking it again returns to free perspective.
        if (EditorCameraController.viewMode() == target) {
            target = EditorCameraController.ViewMode.PERSPECTIVE;
        }
        EditorCameraController.setViewMode(target);
        event.stopPropagation();
    }

    private Face faceAt(double mouseX, double mouseY) {
        var geometry = geometry();
        if (geometry == null) {
            return null;
        }
        float x = (float) mouseX;
        float y = (float) mouseY;
        if (contains(geometry.topFace(), x, y)) {
            return Face.TOP;
        }
        if (contains(geometry.leftFace(), x, y)) {
            return Face.LEFT;
        }
        if (contains(geometry.rightFace(), x, y)) {
            return Face.RIGHT;
        }
        return null;
    }

    private Face activeFace() {
        return switch (EditorCameraController.viewMode()) {
            case TOP -> Face.TOP;
            case LEFT -> Face.LEFT;
            case RIGHT -> Face.RIGHT;
            case PERSPECTIVE -> null;
        };
    }

    @Override
    protected void drawBackgroundAdditional(IGUIContext context) {
        if (!(context instanceof GUIContext gui)) {
            return;
        }
        var geometry = geometry();
        if (geometry == null) {
            return;
        }
        Face active = activeFace();

        fillPolygon(gui, geometry.leftFace(), faceColor(Face.LEFT, active));
        fillPolygon(gui, geometry.rightFace(), faceColor(Face.RIGHT, active));
        fillPolygon(gui, geometry.topFace(), faceColor(Face.TOP, active));

        // The four diamond edges, the three verticals and the two bottom edges make the cube read as
        // one solid, instead of three polygons that happen to share corners.
        float[][] edges = {
                {geometry.ax(), geometry.ay(), geometry.bx(), geometry.by()},
                {geometry.bx(), geometry.by(), geometry.cx(), geometry.cy()},
                {geometry.cx(), geometry.cy(), geometry.dx(), geometry.dy()},
                {geometry.dx(), geometry.dy(), geometry.ax(), geometry.ay()},
                {geometry.bx(), geometry.by(), geometry.bx(), geometry.b2y()},
                {geometry.cx(), geometry.cy(), geometry.cx(), geometry.c2y()},
                {geometry.dx(), geometry.dy(), geometry.dx(), geometry.d2y()},
                {geometry.b2x(), geometry.b2y(), geometry.c2x(), geometry.c2y()},
                {geometry.c2x(), geometry.c2y(), geometry.d2x(), geometry.d2y()}
        };
        for (float[] edge : edges) {
            line(gui, edge[0], edge[1], edge[2], edge[3], 1.2f, COLOR_EDGE);
        }

        drawLabels(gui, geometry, active);
    }

    private void drawLabels(GUIContext gui, Geometry geometry, Face active) {
        Font font = LDFonts.font();
        drawCenteredText(gui, font, LABEL_TOP,
                geometry.cx(), geometry.ay() + geometry.dh() * 0.5f, 0.0f,
                labelColor(Face.TOP, active));
        // The side captions sit in the middle of their face and are tilted with the face's top edge,
        // so they follow the cube's perspective instead of floating flat over it.
        float angle = (float) Math.atan2(geometry.dh() * 0.5f, geometry.hw());
        float sideCentreY = geometry.ay() + geometry.dh() * 0.75f + geometry.sh() * 0.5f;
        drawCenteredText(gui, font, LABEL_LEFT,
                geometry.cx() - geometry.hw() * 0.5f, sideCentreY, angle,
                labelColor(Face.LEFT, active));
        drawCenteredText(gui, font, LABEL_RIGHT,
                geometry.cx() + geometry.hw() * 0.5f, sideCentreY, -angle,
                labelColor(Face.RIGHT, active));
    }

    private static int labelColor(Face face, Face active) {
        if (face == active) {
            return COLOR_LABEL_ACTIVE;
        }
        return COLOR_LABEL;
    }

    private void drawCenteredText(GUIContext gui, Font font, Component text,
                                  float centreX, float centreY, float angle, int color) {
        float width = font.width(text);
        float height = font.lineHeight;
        var pose = gui.pose;
        pose.pushPose();
        pose.translate(centreX, centreY);
        if (angle != 0.0f) {
            pose.rotate(angle);
        }
        LDFonts.drawText(gui, font, text, -width / 2.0f, -height / 2.0f, color, true);
        pose.popPose();
    }

    private int faceColor(Face face, Face active) {
        int color = switch (face) {
            case TOP -> COLOR_TOP;
            case LEFT -> COLOR_LEFT;
            case RIGHT -> COLOR_RIGHT;
        };
        if (face == active) {
            color = switch (face) {
                case TOP -> COLOR_TOP_ACTIVE;
                case LEFT -> COLOR_LEFT_ACTIVE;
                case RIGHT -> COLOR_RIGHT_ACTIVE;
            };
        }
        if (face == hovered) {
            color = blend(color, COLOR_HOVER, 0.30f);
        }
        return color;
    }

    /** The cube's vertices for the element's current size, in absolute GUI coordinates. */
    private Geometry geometry() {
        float width = getSizeWidth();
        float height = getSizeHeight();
        if (width < 24.0f || height < 24.0f) {
            return null;
        }
        float hw = Math.min(width * 0.42f, height * 0.40f);
        float dh = hw * 0.58f;
        float sh = hw * 0.92f;
        if (dh + sh > height) {
            return null;
        }
        float cx = getPositionX() + width / 2.0f;
        float top = getPositionY() + (height - (dh + sh)) / 2.0f;
        return new Geometry(cx, top, hw, dh, sh);
    }

    private void fillPolygon(GUIContext gui, float[] polygon, int color) {
        // The GUI pipeline culls back faces. Our polygon order is clockwise on screen (the intuitive
        // order for a cube drawing), which is the culled side once y is flipped into clip space, so
        // reverse it before the triangle fan. The line helper below happens to be wound the other way,
        // which is why the edges drew while the faces did not.
        int vertices = polygon.length / 2;
        float area = 0.0f;
        for (int i = 0; i < vertices; i++) {
            int next = (i + 1) % vertices;
            area += polygon[i * 2] * polygon[next * 2 + 1] - polygon[next * 2] * polygon[i * 2 + 1];
        }
        boolean reverse = area > 0.0f;
        for (int i = 1; i + 1 < vertices; i++) {
            int i1 = reverse ? vertices - i : i;
            int i2 = reverse ? vertices - i - 1 : i + 1;
            triangle(gui,
                    polygon[0], polygon[1],
                    polygon[i1 * 2], polygon[i1 * 2 + 1],
                    polygon[i2 * 2], polygon[i2 * 2 + 1],
                    color);
        }
    }

    private void triangle(GUIContext gui, float x0, float y0, float x1, float y1, float x2, float y2, int color) {
        gui.fillTriangle(LDLibRenderPipelines.GUI_TRIANGLE,
                new Vector2f(x0, y0), new Vector2f(x1, y1), new Vector2f(x2, y2), color);
    }

    private void line(GUIContext gui, float x0, float y0, float x1, float y1, float thickness, int color) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 1.0E-4f) {
            return;
        }
        float nx = -dy / length * thickness * 0.5f;
        float ny = dx / length * thickness * 0.5f;
        triangle(gui, x0 + nx, y0 + ny, x1 + nx, y1 + ny, x1 - nx, y1 - ny, color);
        triangle(gui, x0 + nx, y0 + ny, x1 - nx, y1 - ny, x0 - nx, y0 - ny, color);
    }

    private static boolean contains(float[] polygon, float x, float y) {
        int vertices = polygon.length / 2;
        int sign = 0;
        for (int i = 0; i < vertices; i++) {
            int next = (i + 1) % vertices;
            float ax = polygon[i * 2];
            float ay = polygon[i * 2 + 1];
            float bx = polygon[next * 2];
            float by = polygon[next * 2 + 1];
            float cross = (bx - ax) * (y - ay) - (by - ay) * (x - ax);
            if (Math.abs(cross) < 1.0E-6f) {
                continue;
            }
            int current = cross > 0.0f ? 1 : -1;
            if (sign == 0) {
                sign = current;
            } else if (sign != current) {
                return false;
            }
        }
        return true;
    }

    private static int blend(int from, int to, float amount) {
        float t = Math.max(0.0f, Math.min(1.0f, amount));
        int a = (int) (((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
        int r = (int) (((from >>> 16) & 0xFF) * (1 - t) + ((to >>> 16) & 0xFF) * t);
        int g = (int) (((from >>> 8) & 0xFF) * (1 - t) + ((to >>> 8) & 0xFF) * t);
        int b = (int) ((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Isometric cube vertices. {@code a}/{@code b}/{@code c}/{@code d} are the top diamond (north,
     * east, south, west); the {@code *2} ones are the bottom corners below them.
     */
    private record Geometry(float cx, float top, float hw, float dh, float sh) {
        float ax() {
            return cx;
        }

        float ay() {
            return top;
        }

        float bx() {
            return cx + hw;
        }

        float by() {
            return top + dh * 0.5f;
        }

        float cy() {
            return top + dh;
        }

        float dx() {
            return cx - hw;
        }

        float dy() {
            return top + dh * 0.5f;
        }

        float b2x() {
            return cx + hw;
        }

        float b2y() {
            return top + dh * 0.5f + sh;
        }

        float c2x() {
            return cx;
        }

        float c2y() {
            return top + dh + sh;
        }

        float d2x() {
            return cx - hw;
        }

        float d2y() {
            return top + dh * 0.5f + sh;
        }

        float[] topFace() {
            return new float[]{ax(), ay(), bx(), by(), cx(), cy(), dx(), dy()};
        }

        float[] leftFace() {
            return new float[]{dx(), dy(), cx(), cy(), c2x(), c2y(), d2x(), d2y()};
        }

        float[] rightFace() {
            return new float[]{cx(), cy(), bx(), by(), b2x(), b2y(), c2x(), c2y()};
        }
    }
}
