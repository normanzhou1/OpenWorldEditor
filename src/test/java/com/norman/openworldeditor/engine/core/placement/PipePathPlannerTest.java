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
}
