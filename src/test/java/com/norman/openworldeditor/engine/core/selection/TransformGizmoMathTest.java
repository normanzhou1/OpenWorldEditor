package com.norman.openworldeditor.engine.core.selection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformGizmoMathTest {

    @Test
    void picksTranslationArrowAndHorizontalRingSeparately() {
        double[] center = {10.0, 64.0, 20.0};
        double arrowLen = 4.0;
        double ringRadius = 3.4;

        // Ray aiming directly near the +X arrow tip (13.0, 64.0, 20.0)
        SelectionGizmoMath.Axis picked = TransformGizmoMath.pickArrowAxis(
                new double[]{13.0, 74.0, 20.0},
                new double[]{0.0, -1.0, 0.0},
                center,
                arrowLen);
        assertEquals(SelectionGizmoMath.Axis.X, picked);

        // Ray aiming at diagonal circle radius on XZ plane (cos(45°)*3.4, sin(45°)*3.4)
        double offset = ringRadius / Math.sqrt(2.0);
        assertTrue(TransformGizmoMath.pickHorizontalRing(
                new double[]{10.0 + offset, 74.0, 20.0 + offset},
                new double[]{0.0, -1.0, 0.0},
                center,
                ringRadius));
        assertFalse(TransformGizmoMath.pickHorizontalRing(
                new double[]{10.0 + 10.0, 74.0, 20.0},
                new double[]{0.0, -1.0, 0.0},
                center,
                ringRadius));
    }

    @Test
    void snapsQuarterTurnsAndRecentersAsymmetricExtents() {
        assertEquals(1, TransformGizmoMath.snapQuarterTurns(Math.toRadians(80)));
        assertEquals(-1, TransformGizmoMath.snapQuarterTurns(Math.toRadians(-95)));
        assertEquals(2, TransformGizmoMath.snapQuarterTurns(Math.toRadians(170)));

        int[] origin = TransformGizmoMath.recenterOrigin(100, 200, 10, 4, 4, 10);
        assertArrayEquals(new int[]{103, 197}, origin);
    }

    @Test
    void picksCenterHandleAndIntersectsViewPlane() {
        double[] center = {12.5, 65.0, -4.5};
        double cubeHalf = 0.25;

        assertTrue(TransformGizmoMath.pickCenterHandle(
                new double[]{12.5, 65.0, -14.5},
                new double[]{0.0, 0.0, 1.0},
                center,
                cubeHalf));
        assertFalse(TransformGizmoMath.pickCenterHandle(
                new double[]{15.0, 65.0, -14.5},
                new double[]{0.0, 0.0, 1.0},
                center,
                cubeHalf));

        // Non-axis oblique ray aimed straight at center should not be stolen by any arrow base
        double inv = 1.0 / Math.sqrt(3.0);
        SelectionGizmoMath.Axis pickedAtCenter = TransformGizmoMath.pickArrowAxis(
                new double[]{center[0] - 5.0, center[1] + 5.0, center[2] - 5.0},
                new double[]{inv, -inv, inv},
                center,
                4.0);
        assertNull(pickedAtCenter);

        double[] hit = TransformGizmoMath.intersectViewPlane(
                new double[]{10.0, 70.0, -20.0},
                new double[]{0.0, 0.0, 1.0},
                center,
                new double[]{0.0, 0.0, -1.0});
        assertNotNull(hit);
        assertArrayEquals(new double[]{10.0, 70.0, -4.5}, hit, 1.0e-6);

        // Parallel ray returns null
        assertNull(TransformGizmoMath.intersectViewPlane(
                new double[]{10.0, 70.0, -20.0},
                new double[]{1.0, 0.0, 0.0},
                center,
                new double[]{0.0, 0.0, -1.0}));
    }
}
