package com.norman.openworldeditor.engine.core.placement;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java orthogonal pipe/cable routing planner between two 3D nodes, yielding both the
 * 6-connected voxel cells to place and the exact bend waypoints for live wireframe preview.
 */
public final class PipePathPlanner {

    public enum BendOrder {
        X_Z_Y("先X后Z再Y"),
        Z_X_Y("先Z后X再Y"),
        Y_X_Z("先Y后X再Z"),
        Y_Z_X("先Y后Z再X");

        private final String displayName;

        BendOrder(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public BendOrder next() {
            BendOrder[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    public record PipePlan(
            List<PlacementStrokePlanner.GridPoint> cells,
            List<PlacementStrokePlanner.GridPoint> waypoints) {
    }

    private PipePathPlanner() {
    }

    public static PipePlan plan(
            int x0, int y0, int z0,
            int x1, int y1, int z1,
            BendOrder order) {
        Objects.requireNonNull(order, "order");
        List<PlacementStrokePlanner.GridPoint> cells = new ArrayList<>();
        List<PlacementStrokePlanner.GridPoint> waypoints = new ArrayList<>(4);

        PlacementStrokePlanner.GridPoint start = new PlacementStrokePlanner.GridPoint(x0, y0, z0);
        cells.add(start);
        waypoints.add(start);

        int[] cur = {x0, y0, z0};
        char[] axes = switch (order) {
            case X_Z_Y -> new char[]{'X', 'Z', 'Y'};
            case Z_X_Y -> new char[]{'Z', 'X', 'Y'};
            case Y_X_Z -> new char[]{'Y', 'X', 'Z'};
            case Y_Z_X -> new char[]{'Y', 'Z', 'X'};
        };
        int[] target = {x1, y1, z1};

        for (char axis : axes) {
            int idx = switch (axis) {
                case 'X' -> 0;
                case 'Y' -> 1;
                case 'Z' -> 2;
                default -> throw new IllegalStateException("Unexpected axis: " + axis);
            };
            int delta = target[idx] - cur[idx];
            if (delta == 0) {
                continue;
            }
            int step = Integer.compare(delta, 0);
            while (cur[idx] != target[idx]) {
                cur[idx] += step;
                cells.add(new PlacementStrokePlanner.GridPoint(cur[0], cur[1], cur[2]));
            }
            PlacementStrokePlanner.GridPoint bend =
                    new PlacementStrokePlanner.GridPoint(cur[0], cur[1], cur[2]);
            if (!bend.equals(waypoints.get(waypoints.size() - 1))) {
                waypoints.add(bend);
            }
        }
        return new PipePlan(List.copyOf(cells), List.copyOf(waypoints));
    }
}
