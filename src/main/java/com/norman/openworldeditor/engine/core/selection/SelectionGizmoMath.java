package com.norman.openworldeditor.engine.core.selection;

import java.util.Objects;

/**
 * Pure-Java 3D geometry helpers for Axiom-style corner selection gizmos: world positions of
 * adjustable corners, outward arrow directions, ray-to-segment / ray-to-point picking, axial drag
 * projection and normalized corner resizing.
 */
public final class SelectionGizmoMath {

    private static final double MIN_ARROW_LENGTH = 1.5;
    private static final double MAX_ARROW_LENGTH = 12.0;
    private static final double ARROW_DISTANCE_SCALE = 0.14;

    private SelectionGizmoMath() {
    }

    /** World coordinate axes. */
    public enum Axis {
        X(1, 0, 0),
        Y(0, 1, 0),
        Z(0, 0, 1);

        private final int dx;
        private final int dy;
        private final int dz;

        Axis(int dx, int dy, int dz) {
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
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
    }

    /** All 8 vertices of an inclusive {@link BlockBox} (keeping {@link #MIN} and {@link #MAX}). */
    public enum Corner {
        MIN(false, false, false),
        MAX_X_MIN_YZ(true, false, false),
        MIN_X_MAX_Y_MIN_Z(false, true, false),
        MAX_XY_MIN_Z(true, true, false),
        MIN_XY_MAX_Z(false, false, true),
        MAX_X_MIN_Y_MAX_Z(true, false, true),
        MIN_X_MAX_YZ(false, true, true),
        MAX(true, true, true);

        private final boolean maxX;
        private final boolean maxY;
        private final boolean maxZ;

        Corner(boolean maxX, boolean maxY, boolean maxZ) {
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
        }

        public boolean isMaxX() {
            return maxX;
        }

        public boolean isMaxY() {
            return maxY;
        }

        public boolean isMaxZ() {
            return maxZ;
        }

        public boolean isMax(Axis axis) {
            Objects.requireNonNull(axis, "axis");
            return switch (axis) {
                case X -> maxX;
                case Y -> maxY;
                case Z -> maxZ;
            };
        }

        public int signX() {
            return maxX ? 1 : -1;
        }

        public int signY() {
            return maxY ? 1 : -1;
        }

        public int signZ() {
            return maxZ ? 1 : -1;
        }

        /** Outward arrow sign along {@code axis} ({@code -1} on min face, {@code +1} on max face). */
        public int sign(Axis axis) {
            return isMax(axis) ? 1 : -1;
        }

        /** Legacy X-axis sign ({@code -1} for {@link #MIN}, {@code +1} for {@link #MAX}). */
        public int sign() {
            return signX();
        }

        /** Diagonally opposite vertex on the same bounding box. */
        public Corner opposite() {
            for (Corner c : values()) {
                if (c.maxX != maxX && c.maxY != maxY && c.maxZ != maxZ) {
                    return c;
                }
            }
            return MAX;
        }
    }

    /** Screen-friendly world length for corner arrows based on camera distance. */
    public static double arrowLength(double cameraDistance) {
        if (!Double.isFinite(cameraDistance) || cameraDistance <= 0.0) {
            return MIN_ARROW_LENGTH;
        }
        return Math.max(MIN_ARROW_LENGTH, Math.min(MAX_ARROW_LENGTH, cameraDistance * ARROW_DISTANCE_SCALE));
    }

    /**
     * Exact outer world-space vertex position of {@code corner} on an inclusive {@link BlockBox}
     * rendered as {@code [min, max + 1]}.
     */
    public static double[] cornerWorldPos(BlockBox box, Corner corner) {
        Objects.requireNonNull(box, "box");
        Objects.requireNonNull(corner, "corner");
        return new double[]{
                corner.isMaxX() ? box.maxX() + 1.0 : box.minX(),
                corner.isMaxY() ? box.maxY() + 1.0 : box.minY(),
                corner.isMaxZ() ? box.maxZ() + 1.0 : box.minZ()
        };
    }

    /** Exact geometric world center {@code ((min+max+1)*0.5)} of an inclusive {@link BlockBox}. */
    public static double[] boxCenter(BlockBox box) {
        Objects.requireNonNull(box, "box");
        return new double[]{
                (box.minX() + box.maxX() + 1.0) * 0.5,
                (box.minY() + box.maxY() + 1.0) * 0.5,
                (box.minZ() + box.maxZ() + 1.0) * 0.5
        };
    }

    /** Integer center block coordinate corresponding to {@link #fromCenterAndSize}. */
    public static int[] centerBlock(BlockBox box) {
        Objects.requireNonNull(box, "box");
        return new int[]{
                Math.floorDiv(box.minX() + box.maxX(), 2),
                Math.floorDiv(box.minY() + box.maxY(), 2),
                Math.floorDiv(box.minZ() + box.maxZ(), 2)
        };
    }

    /** Builds a {@link BlockBox} from center block coordinate and inclusive dimensions {@code >= 1}. */
    public static BlockBox fromCenterAndSize(int cx, int cy, int cz, int sizeX, int sizeY, int sizeZ) {
        if (sizeX < 1 || sizeY < 1 || sizeZ < 1) {
            throw new IllegalArgumentException("Selection dimensions must be >= 1, got "
                    + sizeX + "x" + sizeY + "x" + sizeZ);
        }
        int minX = cx - Math.floorDiv(sizeX - 1, 2);
        int minY = cy - Math.floorDiv(sizeY - 1, 2);
        int minZ = cz - Math.floorDiv(sizeZ - 1, 2);
        return new BlockBox(minX, minY, minZ, minX + sizeX - 1, minY + sizeY - 1, minZ + sizeZ - 1);
    }

    /** Swaps horizontal {@code X}/{@code Z} dimensions around {@link #centerBlock(BlockBox)}. */
    public static BlockBox rotateBox90(BlockBox box) {
        Objects.requireNonNull(box, "box");
        int[] c = centerBlock(box);
        return fromCenterAndSize(c[0], c[1], c[2], box.sizeZ(), box.sizeY(), box.sizeX());
    }

    /** Outward unit direction for {@code axis} at {@code corner}. */
    public static double[] axisDirection(Corner corner, Axis axis) {
        Objects.requireNonNull(corner, "corner");
        Objects.requireNonNull(axis, "axis");
        double s = corner.sign(axis);
        return new double[]{s * axis.dx(), s * axis.dy(), s * axis.dz()};
    }

    /**
     * Closest Euclidean distance between ray {@code O + s * D} ({@code s >= 0}) and line segment
     * {@code A -> B}.
     */
    public static double raySegmentDistance(
            double ox, double oy, double oz,
            double dx, double dy, double dz,
            double ax, double ay, double az,
            double bx, double by, double bz) {
        double ux = bx - ax;
        double uy = by - ay;
        double uz = bz - az;
        double wx = ax - ox;
        double wy = ay - oy;
        double wz = az - oz;

        double a = ux * ux + uy * uy + uz * uz;
        double b = ux * dx + uy * dy + uz * dz;
        double c = dx * dx + dy * dy + dz * dz;
        double d = ux * wx + uy * wy + uz * wz;
        double e = dx * wx + dy * wy + dz * wz;

        if (a < 1.0e-12) {
            return rayPointDistance(ox, oy, oz, dx, dy, dz, ax, ay, az);
        }

        double bestDistSq = Double.POSITIVE_INFINITY;
        double denom = a * c - b * b;
        if (denom > 1.0e-12) {
            double t = (b * e - c * d) / denom;
            double s = (a * e - b * d) / denom;
            if (t >= 0.0 && t <= 1.0 && s >= 0.0) {
                bestDistSq = Math.min(bestDistSq, distSqRaySeg(ox, oy, oz, dx, dy, dz, ax, ay, az, ux, uy, uz, s, t));
            }
        }

        // Evaluate the three boundary faces of [0, 1] x [0, +inf): t=0, t=1, and s=0.
        if (c > 1.0e-12) {
            double sAtT0 = Math.max(0.0, e / c);
            bestDistSq = Math.min(bestDistSq, distSqRaySeg(ox, oy, oz, dx, dy, dz, ax, ay, az, ux, uy, uz, sAtT0, 0.0));
            double sAtT1 = Math.max(0.0, (e + b) / c);
            bestDistSq = Math.min(bestDistSq, distSqRaySeg(ox, oy, oz, dx, dy, dz, ax, ay, az, ux, uy, uz, sAtT1, 1.0));
        } else {
            bestDistSq = Math.min(bestDistSq, distSqRaySeg(ox, oy, oz, dx, dy, dz, ax, ay, az, ux, uy, uz, 0.0, 0.0));
            bestDistSq = Math.min(bestDistSq, distSqRaySeg(ox, oy, oz, dx, dy, dz, ax, ay, az, ux, uy, uz, 0.0, 1.0));
        }

        double tAtS0 = Math.max(0.0, Math.min(1.0, -d / a));
        bestDistSq = Math.min(bestDistSq, distSqRaySeg(ox, oy, oz, dx, dy, dz, ax, ay, az, ux, uy, uz, 0.0, tAtS0));

        return Math.sqrt(Math.max(0.0, bestDistSq));
    }

    private static double distSqRaySeg(
            double ox, double oy, double oz,
            double dx, double dy, double dz,
            double ax, double ay, double az,
            double ux, double uy, double uz,
            double s, double t) {
        double rx = (ax + t * ux) - (ox + s * dx);
        double ry = (ay + t * uy) - (oy + s * dy);
        double rz = (az + t * uz) - (oz + s * dz);
        return rx * rx + ry * ry + rz * rz;
    }

    /** Closest Euclidean distance from ray {@code O + s * D} ({@code s >= 0}) to point {@code P}. */
    public static double rayPointDistance(
            double ox, double oy, double oz,
            double dx, double dy, double dz,
            double px, double py, double pz) {
        double c = dx * dx + dy * dy + dz * dz;
        double s = c < 1.0e-12
                ? 0.0
                : Math.max(0.0, ((px - ox) * dx + (py - oy) * dy + (pz - oz) * dz) / c);
        double rx = px - (ox + s * dx);
        double ry = py - (oy + s * dy);
        double rz = pz - (oz + s * dz);
        return Math.sqrt(rx * rx + ry * ry + rz * rz);
    }

    /**
     * Parameter {@code t} along infinite axis line {@code P + t * U} closest to unit ray
     * {@code O + s * D}, or {@link Double#NaN} when the ray is near-parallel to the axis or the
     * closest point lies behind the ray origin.
     */
    public static double closestAxisParameter(
            double ox, double oy, double oz,
            double dx, double dy, double dz,
            double px, double py, double pz,
            double ux, double uy, double uz) {
        double wx = px - ox;
        double wy = py - oy;
        double wz = pz - oz;

        double b = ux * dx + uy * dy + uz * dz;
        double denom = 1.0 - b * b;
        if (denom < 1.0e-5) {
            return Double.NaN;
        }
        double d = ux * wx + uy * wy + uz * wz;
        double e = dx * wx + dy * wy + dz * wz;
        double t = (b * e - d) / denom;
        double s = (e - b * d) / denom;
        if (s < 0.0 || !Double.isFinite(t)) {
            return Double.NaN;
        }
        return t;
    }

    /**
     * Moves {@code corner} along {@code axis} by {@code arrowDeltaBlocks} (signed relative to that
     * corner's outward arrow direction), returning a normalized {@link BlockBox}.
     */
    public static BlockBox resizeCorner(BlockBox initial, Corner corner, Axis axis, int arrowDeltaBlocks) {
        Objects.requireNonNull(initial, "initial");
        Objects.requireNonNull(corner, "corner");
        Objects.requireNonNull(axis, "axis");
        int minX = initial.minX();
        int minY = initial.minY();
        int minZ = initial.minZ();
        int maxX = initial.maxX();
        int maxY = initial.maxY();
        int maxZ = initial.maxZ();

        int worldDelta = arrowDeltaBlocks * corner.sign(axis);
        boolean editMax = corner.isMax(axis);
        switch (axis) {
            case X -> {
                if (editMax) {
                    maxX += worldDelta;
                } else {
                    minX += worldDelta;
                }
            }
            case Y -> {
                if (editMax) {
                    maxY += worldDelta;
                } else {
                    minY += worldDelta;
                }
            }
            case Z -> {
                if (editMax) {
                    maxZ += worldDelta;
                } else {
                    minZ += worldDelta;
                }
            }
        }
        return BlockBox.between(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Moves {@code corner} freely in 3D world space by {@code (dx, dy, dz)} while keeping the
     * diagonally opposite corner anchored, returning a normalized {@link BlockBox}.
     */
    public static BlockBox resizeCornerFree(BlockBox initial, Corner corner, int dx, int dy, int dz) {
        Objects.requireNonNull(initial, "initial");
        Objects.requireNonNull(corner, "corner");
        int minX = initial.minX();
        int minY = initial.minY();
        int minZ = initial.minZ();
        int maxX = initial.maxX();
        int maxY = initial.maxY();
        int maxZ = initial.maxZ();

        if (corner.isMaxX()) {
            maxX += dx;
        } else {
            minX += dx;
        }
        if (corner.isMaxY()) {
            maxY += dy;
        } else {
            minY += dy;
        }
        if (corner.isMaxZ()) {
            maxZ += dz;
        } else {
            minZ += dz;
        }
        return BlockBox.between(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
