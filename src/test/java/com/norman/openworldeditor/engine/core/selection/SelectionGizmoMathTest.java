package com.norman.openworldeditor.engine.core.selection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SelectionGizmoMathTest {

    @Test
    void cornerWorldPosAccountsForInclusiveMaxBlock() {
        BlockBox box = new BlockBox(10, 20, 30, 14, 22, 35);
        assertArrayEquals(new double[]{10.0, 20.0, 30.0},
                SelectionGizmoMath.cornerWorldPos(box, SelectionGizmoMath.Corner.MIN), 1.0e-9);
        assertArrayEquals(new double[]{15.0, 23.0, 36.0},
                SelectionGizmoMath.cornerWorldPos(box, SelectionGizmoMath.Corner.MAX), 1.0e-9);
    }

    @Test
    void axisDirectionPointsOutwardFromEachCorner() {
        assertArrayEquals(new double[]{1.0, 0.0, 0.0},
                SelectionGizmoMath.axisDirection(SelectionGizmoMath.Corner.MAX, SelectionGizmoMath.Axis.X), 1.0e-9);
        assertArrayEquals(new double[]{-1.0, 0.0, 0.0},
                SelectionGizmoMath.axisDirection(SelectionGizmoMath.Corner.MIN, SelectionGizmoMath.Axis.X), 1.0e-9);
        assertArrayEquals(new double[]{0.0, -1.0, 0.0},
                SelectionGizmoMath.axisDirection(SelectionGizmoMath.Corner.MIN, SelectionGizmoMath.Axis.Y), 1.0e-9);
    }

    @Test
    void raySegmentDistanceMeasuresExactOffsetAndClampsBehindOrigin() {
        // Ray along +Z through (2, 0.5, 0); segment along X from (0, 0, 10) to (5, 0, 10).
        double dist = SelectionGizmoMath.raySegmentDistance(
                2.0, 0.5, 0.0,
                0.0, 0.0, 1.0,
                0.0, 0.0, 10.0,
                5.0, 0.0, 10.0);
        assertEquals(0.5, dist, 1.0e-9);

        // Segment behind ray origin should measure distance to ray origin, not backward along -Z.
        double behindDist = SelectionGizmoMath.raySegmentDistance(
                2.0, 0.0, 0.0,
                0.0, 0.0, 1.0,
                0.0, 0.0, -4.0,
                5.0, 0.0, -4.0);
        assertEquals(4.0, behindDist, 1.0e-9);
    }

    @Test
    void closestAxisParameterRecoversAxisCoordinateAndRejectsParallelRays() {
        // Axis line starts at (10, 5, 0) along +X; ray from (14, 5, -8) pointing toward (14, 5, 0).
        double t = SelectionGizmoMath.closestAxisParameter(
                14.0, 5.0, -8.0,
                0.0, 0.0, 1.0,
                10.0, 5.0, 0.0,
                1.0, 0.0, 0.0);
        assertEquals(4.0, t, 1.0e-9);

        double parallel = SelectionGizmoMath.closestAxisParameter(
                0.0, 5.0, 0.0,
                1.0, 0.0, 0.0,
                10.0, 5.0, 0.0,
                1.0, 0.0, 0.0);
        assertTrue(Double.isNaN(parallel));
    }

    @Test
    void resizeCornerNormalizesWhenDraggedPastOppositeFace() {
        BlockBox initial = new BlockBox(10, 20, 30, 15, 25, 35);

        // Expand MAX along +X by +3
        BlockBox expanded = SelectionGizmoMath.resizeCorner(
                initial, SelectionGizmoMath.Corner.MAX, SelectionGizmoMath.Axis.X, 3);
        assertEquals(new BlockBox(10, 20, 30, 18, 25, 35), expanded);

        // Expand MIN outward along -X (arrowDelta = +4 moves minX by -4)
        BlockBox minExpanded = SelectionGizmoMath.resizeCorner(
                initial, SelectionGizmoMath.Corner.MIN, SelectionGizmoMath.Axis.X, 4);
        assertEquals(new BlockBox(6, 20, 30, 15, 25, 35), minExpanded);

        // Drag MAX inward by -8 (past minX=10 down to 7) -> normalizes bounds cleanly
        BlockBox flipped = SelectionGizmoMath.resizeCorner(
                initial, SelectionGizmoMath.Corner.MAX, SelectionGizmoMath.Axis.X, -8);
        assertEquals(new BlockBox(7, 20, 30, 10, 25, 35), flipped);
    }
}
