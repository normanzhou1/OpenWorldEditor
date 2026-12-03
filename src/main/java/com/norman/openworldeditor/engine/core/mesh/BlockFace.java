package com.norman.openworldeditor.engine.core.mesh;

/**
 * The six faces of a block, with outward normal and the four corner offsets.
 *
 * <p>Corners are listed counter-clockwise as seen from <em>outside</em> the block, so the usual
 * {@code (0,1,2), (0,2,3)} triangulation has its front face towards the viewer. Winding is not
 * cosmetic: with back-face culling on, a reversed quad makes a face disappear.
 */
public enum BlockFace {

    WEST(-1, 0, 0,
            0, 0, 0,
            0, 0, 1,
            0, 1, 1,
            0, 1, 0),
    EAST(1, 0, 0,
            1, 0, 0,
            1, 1, 0,
            1, 1, 1,
            1, 0, 1),
    DOWN(0, -1, 0,
            0, 0, 0,
            1, 0, 0,
            1, 0, 1,
            0, 0, 1),
    UP(0, 1, 0,
            0, 1, 0,
            0, 1, 1,
            1, 1, 1,
            1, 1, 0),
    NORTH(0, 0, -1,
            0, 0, 0,
            0, 1, 0,
            1, 1, 0,
            1, 0, 0),
    SOUTH(0, 0, 1,
            0, 0, 1,
            1, 0, 1,
            1, 1, 1,
            0, 1, 1);

    private final int dx;
    private final int dy;
    private final int dz;
    private final float[] corners;

    BlockFace(int dx, int dy, int dz,
              float x0, float y0, float z0,
              float x1, float y1, float z1,
              float x2, float y2, float z2,
              float x3, float y3, float z3) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.corners = new float[]{x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3};
    }

    public int dx() {
        return dx;
    }

    public int dy() {
        return dy;
    }

    public int dz() {
        return dz;
    }

    public float normalX() {
        return dx;
    }

    public float normalY() {
        return dy;
    }

    public float normalZ() {
        return dz;
    }

    /** Twelve floats: four corners of three components each, relative to the block origin. */
    public float[] cornerOffsets() {
        return corners.clone();
    }

    public int cornerComponent(int corner, int axis) {
        return (int) corners[corner * 3 + axis];
    }
}
