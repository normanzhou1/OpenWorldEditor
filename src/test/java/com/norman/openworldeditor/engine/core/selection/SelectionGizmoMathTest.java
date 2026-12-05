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

    @Test
    void allEightCornersResizeAlongOwnFacesAndOppositeMatches() {
        BlockBox box = new BlockBox(10, 20, 30, 14, 24, 34);
        assertEquals(8, SelectionGizmoMath.Corner.values().length);

        SelectionGizmoMath.Corner mixed = SelectionGizmoMath.Corner.MAX_X_MIN_Y_MAX_Z;
        assertEquals(SelectionGizmoMath.Corner.MIN_X_MAX_Y_MIN_Z, mixed.opposite());
        assertArrayEquals(new double[]{15.0, 20.0, 35.0},
                SelectionGizmoMath.cornerWorldPos(box, mixed), 1.0e-9);
        assertArrayEquals(new double[]{1.0, 0.0, 0.0},
                SelectionGizmoMath.axisDirection(mixed, SelectionGizmoMath.Axis.X), 1.0e-9);
        assertArrayEquals(new double[]{0.0, -1.0, 0.0},
                SelectionGizmoMath.axisDirection(mixed, SelectionGizmoMath.Axis.Y), 1.0e-9);
        assertArrayEquals(new double[]{0.0, 0.0, 1.0},
                SelectionGizmoMath.axisDirection(mixed, SelectionGizmoMath.Axis.Z), 1.0e-9);

        // Pulling Y arrow (+2 outward -> -Y) expands minY downward from 20 to 18 while keeping maxX/maxZ
        BlockBox yExpanded = SelectionGizmoMath.resizeCorner(box, mixed, SelectionGizmoMath.Axis.Y, 2);
        assertEquals(new BlockBox(10, 18, 30, 14, 24, 34), yExpanded);
        // Pulling X arrow (+3 outward -> +X) expands maxX from 14 to 17
        BlockBox xExpanded = SelectionGizmoMath.resizeCorner(box, mixed, SelectionGizmoMath.Axis.X, 3);
        assertEquals(new BlockBox(10, 20, 30, 17, 24, 34), xExpanded);
    }

    @Test
    void centerAndSizeRoundTripAndRotate90() {
        // Test positive, negative, odd and even dimensions
        BlockBox odd = SelectionGizmoMath.fromCenterAndSize(-5, 64, 12, 5, 3, 7);
        assertEquals(5, odd.sizeX());
        assertEquals(3, odd.sizeY());
        assertEquals(7, odd.sizeZ());
        assertArrayEquals(new int[]{-5, 64, 12}, SelectionGizmoMath.centerBlock(odd));

        BlockBox even = SelectionGizmoMath.fromCenterAndSize(10, 70, -4, 4, 2, 6);
        assertEquals(4, even.sizeX());
        assertEquals(2, even.sizeY());
        assertEquals(6, even.sizeZ());
        assertArrayEquals(new int[]{10, 70, -4}, SelectionGizmoMath.centerBlock(even));

        BlockBox rotated = SelectionGizmoMath.rotateBox90(even);
        assertEquals(6, rotated.sizeX());
        assertEquals(2, rotated.sizeY());
        assertEquals(4, rotated.sizeZ());
        assertArrayEquals(new int[]{10, 70, -4}, SelectionGizmoMath.centerBlock(rotated));
    }

    @Test
    void resizeCornerFreeAdjustsAllThreeAxesAndNormalizesCrossings() {
        BlockBox initial = new BlockBox(10, 20, 30, 15, 25, 35);

        // Dragging MAX by (+3, -2, +4) keeps MIN (10,20,30) anchored
        BlockBox maxMoved = SelectionGizmoMath.resizeCornerFree(
                initial, SelectionGizmoMath.Corner.MAX, 3, -2, 4);
        assertEquals(new BlockBox(10, 20, 30, 18, 23, 39), maxMoved);

        // Dragging MIN by (-2, +1, -3) keeps MAX (15,25,35) anchored
        BlockBox minMoved = SelectionGizmoMath.resizeCornerFree(
                initial, SelectionGizmoMath.Corner.MIN, -2, 1, -3);
        assertEquals(new BlockBox(8, 21, 27, 15, 25, 35), minMoved);

        // Dragging mixed corner MAX_X_MIN_YZ past opposite faces normalizes cleanly
        BlockBox mixedFlipped = SelectionGizmoMath.resizeCornerFree(
                initial, SelectionGizmoMath.Corner.MAX_X_MIN_YZ, -8, 10, 8);
        assertEquals(new BlockBox(7, 25, 35, 10, 30, 38), mixedFlipped);

        // Dragging MIN_X_MAX_YZ keeps MAX_X_MIN_YZ (15,20,30) anchored
        BlockBox mixedOpposite = SelectionGizmoMath.resizeCornerFree(
                initial, SelectionGizmoMath.Corner.MIN_X_MAX_YZ, -1, 2, 1);
        assertEquals(new BlockBox(9, 20, 30, 15, 27, 36), mixedOpposite);
    }
}
