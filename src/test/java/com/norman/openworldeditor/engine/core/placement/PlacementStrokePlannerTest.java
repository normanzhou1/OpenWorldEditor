package com.norman.openworldeditor.engine.core.placement;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlacementStrokePlannerTest {

    @Test
    void blockStrokeSteps6ConnectedWithoutGapsAndSupportsReverseErase() {
        PlacementStrokePlanner planner = new PlacementStrokePlanner();
        planner.beginBlockStroke(0, 64, 0);
        planner.advanceBlockStroke(4, 66, 2);

        List<PlacementStrokePlanner.GridPoint> pts = planner.blockPoints();
        assertEquals(new PlacementStrokePlanner.GridPoint(0, 64, 0), pts.get(0));
        assertEquals(new PlacementStrokePlanner.GridPoint(4, 66, 2), pts.get(pts.size() - 1));
        assertEquals(4 + 2 + 2 + 1, pts.size());

        // Every consecutive pair shares a face (Manhattan distance == 1)
        for (int i = 1; i < pts.size(); i++) {
            var a = pts.get(i - 1);
            var b = pts.get(i);
            int manhattan = Math.abs(b.x() - a.x()) + Math.abs(b.y() - a.y()) + Math.abs(b.z() - a.z());
            assertEquals(1, manhattan);
        }

        // Pulling straight back pops the tail ghost
        var secondLast = pts.get(pts.size() - 2);
        int countBefore = pts.size();
        planner.advanceBlockStroke(secondLast.x(), secondLast.y(), secondLast.z());
        assertEquals(countBefore - 1, planner.blockPoints().size());
        assertEquals(secondLast, planner.blockPoints().get(planner.blockPoints().size() - 1));

        // Touching an earlier ghost removes it while keeping start
        var mid = planner.blockPoints().get(2);
        int beforeMidErase = planner.blockPoints().size();
        planner.advanceBlockStroke(mid.x(), mid.y(), mid.z());
        assertEquals(beforeMidErase - 1, planner.blockPoints().size());
    }

    @Test
    void blueprintStrokeTilesWithSpacingAndTruncatesWhenPulledBack() {
        PlacementStrokePlanner planner = new PlacementStrokePlanner();
        // 4x3x4 blueprint with spacing=2 -> step=6
        planner.beginBlueprintStroke(10, 64, 20, 4, 3, 4, 2);
        planner.advanceBlueprintStroke(24, 64, 20, (ox, hintY, oz) -> hintY);

        List<PlacementStrokePlanner.BlueprintStamp> stamps = planner.blueprintStamps();
        assertEquals(List.of(
                new PlacementStrokePlanner.BlueprintStamp(10, 64, 20),
                new PlacementStrokePlanner.BlueprintStamp(16, 64, 20),
                new PlacementStrokePlanner.BlueprintStamp(22, 64, 20)), stamps);

        // Pulling cursor back onto the first stamp removes stamps 2 and 3
        planner.advanceBlueprintStroke(10, 64, 20, (ox, hintY, oz) -> hintY);
        assertEquals(List.of(new PlacementStrokePlanner.BlueprintStamp(10, 64, 20)), planner.blueprintStamps());
    }

    @Test
    void terrainFitterLiftsOntoRaisedTerrainAndFallsBackInMidAir() {
        // Flat ground at y=63 (so resting surface is y=64), with a bump at (5, 64, 5)
        BlueprintTerrainFitter.SolidQuery query = (x, y, z) ->
                y <= 63 || (x == 5 && z == 5 && y == 64);

        // Footprint 4..7 x 4..7 includes the bump at y=64 -> should lift to y=65
        int fitted = BlueprintTerrainFitter.fitY(4, 64, 4, 4, 3, 4, query);
        assertEquals(65, fitted);

        // Footprint 20..23 x 20..23 on flat ground -> stays at y=64
        int flatFitted = BlueprintTerrainFitter.fitY(20, 64, 20, 4, 3, 4, query);
        assertEquals(64, flatFitted);

        // Mid-air void -> preserves hintY
        int voidFitted = BlueprintTerrainFitter.fitY(0, 120, 0, 4, 3, 4, (x, y, z) -> false);
        assertEquals(120, voidFitted);
    }

    @Test
    void step6ConnectedProducesUniquePoints() {
        List<PlacementStrokePlanner.GridPoint> steps = PlacementStrokePlanner.step6Connected(
                new PlacementStrokePlanner.GridPoint(-3, 10, 5),
                new PlacementStrokePlanner.GridPoint(2, 7, 9));
        Set<PlacementStrokePlanner.GridPoint> unique = new HashSet<>(steps);
        assertEquals(steps.size(), unique.size());
        assertEquals(5 + 3 + 4, steps.size());
    }
}
