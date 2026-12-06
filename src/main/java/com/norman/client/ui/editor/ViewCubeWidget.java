package com.norman.client.ui.editor;

import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.viewport.EditorCameraController;

/**
 * Isometric 3-face view cube drawn purely with {@link UiCanvas} primitives.
 */
public class ViewCubeWidget extends UiNode {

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

    private Face hovered;

    public ViewCubeWidget() {
        setTooltip("点击三面切换正交视角，再次点击返回透视");
    }

    @Override
    public void onMouseMove(float mouseX, float mouseY) {
        hovered = faceAt(mouseX, mouseY);
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (event.button() != UiKeyCodes.MOUSE_LEFT) {
            return false;
        }
        Face face = faceAt(event.x(), event.y());
        if (face == null) {
            return false;
        }
        EditorCameraController.ViewMode target = switch (face) {
            case TOP -> EditorCameraController.ViewMode.TOP;
            case LEFT -> EditorCameraController.ViewMode.LEFT;
            case RIGHT -> EditorCameraController.ViewMode.RIGHT;
        };
        if (EditorCameraController.viewMode() == target) {
            target = EditorCameraController.ViewMode.PERSPECTIVE;
        }
        EditorCameraController.setViewMode(target);
        return true;
    }

    @Override
    protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        if (!bounds().contains(mouseX, mouseY)) {
            hovered = null;
        } else {
            hovered = faceAt(mouseX, mouseY);
        }
        Geometry g = geometry();
        if (g == null) {
            return;
        }
        Face active = activeFace();

        fillQuadFace(canvas, g.leftFace(), faceColor(Face.LEFT, active));
        fillQuadFace(canvas, g.rightFace(), faceColor(Face.RIGHT, active));
        fillQuadFace(canvas, g.topFace(), faceColor(Face.TOP, active));

        float[][] edges = {
                {g.ax, g.ay, g.bx, g.by},
                {g.bx, g.by, g.cx, g.cy()},
                {g.cx, g.cy(), g.dx, g.dy},
                {g.dx, g.dy, g.ax, g.ay},
                {g.bx, g.by, g.bx, g.b2y},
                {g.cx, g.cy(), g.cx, g.c2y},
                {g.dx, g.dy, g.dx, g.d2y},
                {g.b2x, g.b2y, g.c2x, g.c2y},
                {g.c2x, g.c2y, g.d2x, g.d2y}
        };
        for (float[] e : edges) {
            canvas.drawLine(e[0], e[1], e[2], e[3], 1.2f, COLOR_EDGE);
        }

        UiRoot root = findRoot();
        String topTxt = translate(root, "view.openworldeditor.cube.top", "俯视");
        String leftTxt = translate(root, "view.openworldeditor.cube.left", "左视");
        String rightTxt = translate(root, "view.openworldeditor.cube.right", "右视");

        canvas.drawTextRotated(topTxt, g.cx, g.ay + g.dh * 0.5f, 0.0f, labelColor(Face.TOP, active), true);
        float angle = (float) Math.atan2(g.dh * 0.5f, g.hw);
        float sideY = g.ay + g.dh * 0.75f + g.sh * 0.5f;
        canvas.drawTextRotated(leftTxt, g.cx - g.hw * 0.5f, sideY, angle, labelColor(Face.LEFT, active), true);
        canvas.drawTextRotated(rightTxt, g.cx + g.hw * 0.5f, sideY, -angle, labelColor(Face.RIGHT, active), true);
    }

    private static String translate(UiRoot root, String key, String fallback) {
        if (root == null || root.platform() == null) {
            return fallback;
        }
        String res = root.platform().translate(key);
        return res == null || res.equals(key) ? fallback : res;
    }

    private static void fillQuadFace(UiCanvas canvas, float[] poly, int color) {
        canvas.fillQuad(poly[0], poly[1], poly[2], poly[3], poly[4], poly[5], poly[6], poly[7], color);
    }

    private Face activeFace() {
        return switch (EditorCameraController.viewMode()) {
            case TOP -> Face.TOP;
            case LEFT -> Face.LEFT;
            case RIGHT -> Face.RIGHT;
            case PERSPECTIVE -> null;
        };
    }

    private int labelColor(Face face, Face active) {
        return face == active ? COLOR_LABEL_ACTIVE : COLOR_LABEL;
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

    private Face faceAt(float x, float y) {
        Geometry g = geometry();
        if (g == null) {
            return null;
        }
        if (contains(g.topFace(), x, y)) {
            return Face.TOP;
        }
        if (contains(g.leftFace(), x, y)) {
            return Face.LEFT;
        }
        if (contains(g.rightFace(), x, y)) {
            return Face.RIGHT;
        }
        return null;
    }

    private Geometry geometry() {
        UiRect b = bounds();
        float w = b.width();
        float h = b.height();
        if (w < 24.0f || h < 24.0f) {
            return null;
        }
        float hw = Math.min(w * 0.42f, h * 0.40f);
        float dh = hw * 0.58f;
        float sh = hw * 0.92f;
        if (dh + sh > h) {
            return null;
        }
        float cx = b.x() + w * 0.5f;
        float top = b.y() + (h - (dh + sh)) * 0.5f;
        return new Geometry(cx, top, hw, dh, sh);
    }

    private static boolean contains(float[] polygon, float px, float py) {
        boolean inside = false;
        int count = polygon.length / 2;
        for (int i = 0, j = count - 1; i < count; j = i++) {
            float xi = polygon[i * 2], yi = polygon[i * 2 + 1];
            float xj = polygon[j * 2], yj = polygon[j * 2 + 1];
            boolean crosses = (yi > py) != (yj > py)
                    && px < (xj - xi) * (py - yi) / (yj - yi) + xi;
            if (crosses) {
                inside = !inside;
            }
        }
        return inside;
    }

    private static int blend(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private record Geometry(
            float cx, float top, float hw, float dh, float sh,
            float ax, float ay, float bx, float by, float dx, float dy,
            float b2x, float b2y, float c2x, float c2y, float d2x, float d2y) {

        private Geometry(float cx, float top, float hw, float dh, float sh) {
            this(cx, top, hw, dh, sh,
                    cx, top,
                    cx - hw, top + dh * 0.5f,
                    cx + hw, top + dh * 0.5f,
                    cx - hw, top + dh * 0.5f + sh,
                    cx, top + dh + sh,
                    cx + hw, top + dh * 0.5f + sh);
        }

        private float cy() {
            return top + dh;
        }

        private float[] topFace() {
            return new float[]{ax, ay, dx, dy, cx, cy(), bx, by};
        }

        private float[] leftFace() {
            return new float[]{bx, by, cx, cy(), c2x, c2y, b2x, b2y};
        }

        private float[] rightFace() {
            return new float[]{cx, cy(), dx, dy, d2x, d2y, c2x, c2y};
        }
    }
}
