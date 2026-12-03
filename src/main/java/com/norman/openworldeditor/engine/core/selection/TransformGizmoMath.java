package com.norman.openworldeditor.engine.core.selection;

import java.util.Objects;

/**
 * Pure math for picking and snapping the Axiom-style 3D translation arrows and horizontal Y
 * rotation ring on an active blueprint/paste preview.
 */
public final class TransformGizmoMath {

    private static final double MIN_ARROW_LEN = 2.0;
    private static final double MAX_ARROW_LEN = 14.0;
    private static final double ARROW_PICK_TOLERANCE = 0.16;
    private static final double RING_PICK_TOLERANCE = 0.18;

    private TransformGizmoMath() {
    }

    public static double arrowLength(double cameraDistance) {
        if (!Double.isFinite(cameraDistance) || cameraDistance < 0.0) {
            return MIN_ARROW_LEN;
        }
        return Math.max(MIN_ARROW_LEN, Math.min(MAX_ARROW_LEN, cameraDistance * 0.20));
    }

    public static double ringRadius(double cameraDistance) {
        return arrowLength(cameraDistance) * 0.85;
    }

    /** Picks the center translation cube around {@code center}. */
    public static boolean pickCenterHandle(
            double[] rayOrigin, double[] rayDir, double[] center, double cubeHalf) {
        Objects.requireNonNull(rayOrigin, "rayOrigin");
        Objects.requireNonNull(rayDir, "rayDir");
        Objects.requireNonNull(center, "center");
        double threshold = Math.max(cubeHalf * 1.9, 0.35);
        double dist = SelectionGizmoMath.rayPointDistance(
                rayOrigin[0], rayOrigin[1], rayOrigin[2],
                rayDir[0], rayDir[1], rayDir[2],
                center[0], center[1], center[2]);
        return dist <= threshold;
    }

    /** Intersects ray with a view-aligned plane passing through {@code planePoint}, or {@code null}. */
    public static double[] intersectViewPlane(
            double[] rayOrigin, double[] rayDir, double[] planePoint, double[] planeNormal) {
        Objects.requireNonNull(rayOrigin, "rayOrigin");
        Objects.requireNonNull(rayDir, "rayDir");
        Objects.requireNonNull(planePoint, "planePoint");
        Objects.requireNonNull(planeNormal, "planeNormal");
        double denom = dot(rayDir, planeNormal);
        if (Math.abs(denom) <= 1.0e-5) {
            return null;
        }
        double[] diff = {
                planePoint[0] - rayOrigin[0],
                planePoint[1] - rayOrigin[1],
                planePoint[2] - rayOrigin[2]
        };
        double t = dot(diff, planeNormal) / denom;
        if (!Double.isFinite(t) || t <= 0.1 || t > 512.0) {
            return null;
        }
        return new double[]{
                rayOrigin[0] + rayDir[0] * t,
                rayOrigin[1] + rayDir[1] * t,
                rayOrigin[2] + rayDir[2] * t
        };
    }

    /** Picks the closest translation arrow ({@code X/Y/Z}) from {@code center}, or {@code null}. */
    public static SelectionGizmoMath.Axis pickArrowAxis(
            double[] rayOrigin, double[] rayDir, double[] center, double arrowLen) {
        Objects.requireNonNull(rayOrigin, "rayOrigin");
        Objects.requireNonNull(rayDir, "rayDir");
        Objects.requireNonNull(center, "center");
        double threshold = arrowLen * ARROW_PICK_TOLERANCE;
        double startOffset = arrowLen * 0.25;
        double segLen = Math.max(0.2, arrowLen - startOffset);
        double bestDist = threshold;
        SelectionGizmoMath.Axis best = null;
        for (SelectionGizmoMath.Axis axis : SelectionGizmoMath.Axis.values()) {
            double[] dir = axisUnit(axis);
            double[] segStart = {
                    center[0] + dir[0] * startOffset,
                    center[1] + dir[1] * startOffset,
                    center[2] + dir[2] * startOffset
            };
            double dist = rayToSegmentDistance(rayOrigin, rayDir, segStart, dir, segLen);
            if (dist < bestDist) {
                bestDist = dist;
                best = axis;
            }
        }
        return best;
    }

    /** True if the ray hits near the horizontal Y-axis circle ring around {@code center}. */
    public static boolean pickHorizontalRing(
            double[] rayOrigin, double[] rayDir, double[] center, double ringRadius) {
        Objects.requireNonNull(rayOrigin, "rayOrigin");
        Objects.requireNonNull(rayDir, "rayDir");
        Objects.requireNonNull(center, "center");
        if (Math.abs(rayDir[1]) <= 1e-6) {
            return false;
        }
        double t = (center[1] - rayOrigin[1]) / rayDir[1];
        if (t <= 0.1) {
            return false;
        }
        double hx = rayOrigin[0] + rayDir[0] * t - center[0];
        double hz = rayOrigin[2] + rayDir[2] * t - center[2];
        double r = Math.hypot(hx, hz);
        return Math.abs(r - ringRadius) <= ringRadius * RING_PICK_TOLERANCE;
    }

    /** Computes the signed angle (radians) on the horizontal plane {@code y = center[1]}. */
    public static double intersectHorizontalAngle(double[] rayOrigin, double[] rayDir, double[] center) {
        Objects.requireNonNull(rayOrigin, "rayOrigin");
        Objects.requireNonNull(rayDir, "rayDir");
        Objects.requireNonNull(center, "center");
        if (Math.abs(rayDir[1]) <= 1e-6) {
            return Double.NaN;
        }
        double t = (center[1] - rayOrigin[1]) / rayDir[1];
        if (t <= 0.1) {
            return Double.NaN;
        }
        double hx = rayOrigin[0] + rayDir[0] * t - center[0];
        double hz = rayOrigin[2] + rayDir[2] * t - center[2];
        if (Math.hypot(hx, hz) < 1e-4) {
            return Double.NaN;
        }
        return Math.atan2(hz, hx);
    }

    /** Wraps signed angle delta into {@code [-pi, pi]} and snaps to integer 90-degree quarter turns. */
    public static int snapQuarterTurns(double deltaRadians) {
        if (!Double.isFinite(deltaRadians)) {
            return 0;
        }
        double wrapped = Math.atan2(Math.sin(deltaRadians), Math.cos(deltaRadians));
        return (int) Math.round(wrapped / (Math.PI / 2.0));
    }

    /** Re-anchors the preview min-corner so rotating/swapping axes preserves horizontal center. */
    public static int[] recenterOrigin(
            int oldOriginX, int oldOriginZ,
            int oldSizeX, int oldSizeZ,
            int newSizeX, int newSizeZ) {
        int newX = oldOriginX + Math.floorDiv(oldSizeX - newSizeX, 2);
        int newZ = oldOriginZ + Math.floorDiv(oldSizeZ - newSizeZ, 2);
        return new int[]{newX, newZ};
    }

    public static double[] axisUnit(SelectionGizmoMath.Axis axis) {
        return switch (axis) {
            case X -> new double[]{1.0, 0.0, 0.0};
            case Y -> new double[]{0.0, 1.0, 0.0};
            case Z -> new double[]{0.0, 0.0, 1.0};
        };
    }

    private static double rayToSegmentDistance(
            double[] r0, double[] rd, double[] s0, double[] sd, double sLen) {
        double[] w = {r0[0] - s0[0], r0[1] - s0[1], r0[2] - s0[2]};
        double a = dot(rd, rd);
        double b = dot(rd, sd);
        double c = dot(sd, sd);
        double d = dot(rd, w);
        double e = dot(sd, w);
        double denom = a * c - b * b;

        double sc;
        double tc;
        if (denom < 1e-8) {
            sc = 0.0;
            tc = b > c ? d / b : e / c;
        } else {
            sc = (b * e - c * d) / denom;
            tc = (a * e - b * d) / denom;
        }
        tc = Math.max(0.0, Math.min(sLen, tc));
        sc = Math.max(0.0, (tc * b - d) / a);

        double dx = (r0[0] + rd[0] * sc) - (s0[0] + sd[0] * tc);
        double dy = (r0[1] + rd[1] * sc) - (s0[1] + sd[1] * tc);
        double dz = (r0[2] + rd[2] * sc) - (s0[2] + sd[2] * tc);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double dot(double[] u, double[] v) {
        return u[0] * v[0] + u[1] * v[1] + u[2] * v[2];
    }
}
