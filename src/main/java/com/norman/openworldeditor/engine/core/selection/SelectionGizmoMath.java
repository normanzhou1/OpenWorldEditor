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

    /** Opposite diagonal corners of an inclusive {@link BlockBox}. */
    public enum Corner {
        MIN(-1),
        MAX(1);

        private final int sign;

        Corner(int sign) {
            this.sign = sign;
        }

        /** Sign along each axis pointing outward from the box ({@code -1} for MIN, {@code +1} for MAX). */
        public int sign() {
            return sign;
        }

        public Corner opposite() {
            return this == MIN ? MAX : MIN;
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
        return corner == Corner.MIN
                ? new double[]{box.minX(), box.minY(), box.minZ()}
                : new double[]{box.maxX() + 1.0, box.maxY() + 1.0, box.maxZ() + 1.0};
    }

    /** Outward unit direction for {@code axis} at {@code corner}. */
    public static double[] axisDirection(Corner corner, Axis axis) {
        Objects.requireNonNull(corner, "corner");
        Objects.requireNonNull(axis, "axis");
        double s = corner.sign();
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

        int worldDelta = arrowDeltaBlocks * corner.sign();
        if (corner == Corner.MIN) {
            switch (axis) {
                case X -> minX += worldDelta;
                case Y -> minY += worldDelta;
                case Z -> minZ += worldDelta;
            }
        } else {
            switch (axis) {
                case X -> maxX += worldDelta;
                case Y -> maxY += worldDelta;
                case Z -> maxZ += worldDelta;
            }
        }
        return BlockBox.between(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
