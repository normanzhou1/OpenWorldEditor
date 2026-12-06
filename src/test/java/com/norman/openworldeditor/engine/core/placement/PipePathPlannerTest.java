package com.norman.openworldeditor.engine.core.placement;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PipePathPlannerTest {

    @Test
    void orthogonalOrdersProduce6ConnectedUniqueCellsAndExactWaypoints() {
        for (PipePathPlanner.BendOrder order : PipePathPlanner.BendOrder.values()) {
            PipePathPlanner.PipePlan plan = PipePathPlanner.plan(10, 64, 20, 14, 67, 17, order);
            List<PlacementStrokePlanner.GridPoint> cells = plan.cells();
            Set<PlacementStrokePlanner.GridPoint> unique = new HashSet<>(cells);
            assertEquals(cells.size(), unique.size());
            assertEquals(4 + 3 + 3 + 1, cells.size());
            assertEquals(new PlacementStrokePlanner.GridPoint(10, 64, 20), cells.get(0));
            assertEquals(new PlacementStrokePlanner.GridPoint(14, 67, 17), cells.get(cells.size() - 1));
            assertEquals(4, plan.waypoints().size());
            assertEquals(cells.get(0), plan.waypoints().get(0));
            assertEquals(cells.get(cells.size() - 1), plan.waypoints().get(3));

            for (int i = 1; i < cells.size(); i++) {
                var a = cells.get(i - 1);
                var b = cells.get(i);
                int dist = Math.abs(b.x() - a.x()) + Math.abs(b.y() - a.y()) + Math.abs(b.z() - a.z());
                assertEquals(1, dist);
            }
        }
    }

    @Test
    void straightLineProducesOnlyTwoWaypoints() {
        PipePathPlanner.PipePlan plan = PipePathPlanner.plan(0, 64, 0, 0, 64, 5, PipePathPlanner.BendOrder.X_Z_Y);
        assertEquals(6, plan.cells().size());
        assertEquals(2, plan.waypoints().size());
    }

    @Test
    void orientPathComputesStraightAndLeftRightBends() {
        // East 2 steps then South 2 steps -> clockwise (RIGHT) bend at (2, 64, 0)
        PipePathPlanner.PipePlan cwPlan = PipePathPlanner.plan(0, 64, 0, 2, 64, 2, PipePathPlanner.BendOrder.X_Z_Y);
        List<PipePathPlanner.OrientedCell> cw = PipePathPlanner.orientPath(
                cwPlan.cells(), PipePathPlanner.HorizontalDir.NORTH, PipePathPlanner.HorizontalDir.NORTH);
        assertEquals(5, cw.size());
        // Node 0 came from NORTH and goes EAST -> RIGHT bend facing NORTH
        assertEquals(PipePathPlanner.HorizontalDir.NORTH, cw.get(0).facing());
        assertEquals(PipePathPlanner.BendKind.RIGHT, cw.get(0).bend());
        // Straight East cell
        assertEquals(PipePathPlanner.HorizontalDir.EAST, cw.get(1).facing());
        assertEquals(PipePathPlanner.BendKind.STRAIGHT, cw.get(1).bend());
        // Corner at (2, 64, 0): came EAST, goes SOUTH -> RIGHT bend facing EAST
        assertEquals(PipePathPlanner.HorizontalDir.EAST, cw.get(2).facing());
        assertEquals(PipePathPlanner.BendKind.RIGHT, cw.get(2).bend());
        // Straight South cells
        assertEquals(PipePathPlanner.HorizontalDir.SOUTH, cw.get(3).facing());
        assertEquals(PipePathPlanner.BendKind.STRAIGHT, cw.get(3).bend());
        assertEquals(PipePathPlanner.HorizontalDir.SOUTH, cw.get(4).facing());
        assertEquals(PipePathPlanner.BendKind.STRAIGHT, cw.get(4).bend());

        // East 2 steps then North 2 steps -> counter-clockwise (LEFT) bend at (2, 64, 0)
        PipePathPlanner.PipePlan ccwPlan = PipePathPlanner.plan(0, 64, 0, 2, 64, -2, PipePathPlanner.BendOrder.X_Z_Y);
        List<PipePathPlanner.OrientedCell> ccw = PipePathPlanner.orientPath(
                ccwPlan.cells(), null, PipePathPlanner.HorizontalDir.NORTH);
        assertEquals(PipePathPlanner.HorizontalDir.EAST, ccw.get(0).facing());
        assertEquals(PipePathPlanner.BendKind.STRAIGHT, ccw.get(0).bend());
        assertEquals(PipePathPlanner.HorizontalDir.EAST, ccw.get(2).facing());
        assertEquals(PipePathPlanner.BendKind.LEFT, ccw.get(2).bend());
        assertEquals(PipePathPlanner.HorizontalDir.NORTH, ccw.get(4).facing());
        assertEquals(PipePathPlanner.BendKind.STRAIGHT, ccw.get(4).bend());
    }

    @Test
    void toggleHorizontalPrioritySwapsXzWithoutTouchingYOrder() {
        assertEquals(PipePathPlanner.BendOrder.Z_X_Y,
                PipePathPlanner.BendOrder.X_Z_Y.toggleHorizontalPriority());
        assertEquals(PipePathPlanner.BendOrder.X_Z_Y,
                PipePathPlanner.BendOrder.Z_X_Y.toggleHorizontalPriority());
        assertEquals(PipePathPlanner.BendOrder.Y_Z_X,
                PipePathPlanner.BendOrder.Y_X_Z.toggleHorizontalPriority());
        assertEquals(PipePathPlanner.BendOrder.Y_X_Z,
                PipePathPlanner.BendOrder.Y_Z_X.toggleHorizontalPriority());
    }

    @Test
    void swapFirstAndSecondPriorityReachAllSixPermutationsAndAreInvolutions() {
        for (PipePathPlanner.BendOrder order : PipePathPlanner.BendOrder.values()) {
            assertEquals(order, order.swapFirstPriority().swapFirstPriority());
            assertEquals(order, order.swapSecondPriority().swapSecondPriority());
        }
        assertEquals(PipePathPlanner.BendOrder.Z_X_Y, PipePathPlanner.BendOrder.X_Z_Y.swapFirstPriority());
        assertEquals(PipePathPlanner.BendOrder.X_Y_Z, PipePathPlanner.BendOrder.X_Z_Y.swapSecondPriority());
        assertEquals(PipePathPlanner.BendOrder.Y_X_Z, PipePathPlanner.BendOrder.X_Y_Z.swapFirstPriority());
        assertEquals(PipePathPlanner.BendOrder.Y_Z_X, PipePathPlanner.BendOrder.Y_X_Z.swapSecondPriority());
        assertEquals(PipePathPlanner.BendOrder.Z_Y_X, PipePathPlanner.BendOrder.Y_Z_X.swapFirstPriority());
    }
}
