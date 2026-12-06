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
        X_Y_Z("先X后Y再Z"),
        Y_X_Z("先Y后X再Z"),
        Z_Y_X("先Z后Y再X"),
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

        /** Swaps the 1st and 2nd priority axes (key {@code G}). */
        public BendOrder swapFirstPriority() {
            return switch (this) {
                case X_Z_Y -> Z_X_Y;
                case Z_X_Y -> X_Z_Y;
                case X_Y_Z -> Y_X_Z;
                case Y_X_Z -> X_Y_Z;
                case Z_Y_X -> Y_Z_X;
                case Y_Z_X -> Z_Y_X;
            };
        }

        /** Swaps the 2nd and 3rd priority axes (key {@code Ctrl+G}). */
        public BendOrder swapSecondPriority() {
            return switch (this) {
                case X_Z_Y -> X_Y_Z;
                case X_Y_Z -> X_Z_Y;
                case Z_X_Y -> Z_Y_X;
                case Z_Y_X -> Z_X_Y;
                case Y_X_Z -> Y_Z_X;
                case Y_Z_X -> Y_X_Z;
            };
        }

        /** Directly swaps horizontal X/Z axis priority while keeping vertical Y ordering intact. */
        public BendOrder toggleHorizontalPriority() {
            return switch (this) {
                case X_Z_Y -> Z_X_Y;
                case Z_X_Y -> X_Z_Y;
                case X_Y_Z -> Z_Y_X;
                case Z_Y_X -> X_Y_Z;
                case Y_X_Z -> Y_Z_X;
                case Y_Z_X -> Y_X_Z;
            };
        }
    }

    public record PipePlan(
            List<PlacementStrokePlanner.GridPoint> cells,
            List<PlacementStrokePlanner.GridPoint> waypoints) {
    }

    public enum HorizontalDir {
        NORTH(0, -1),
        EAST(1, 0),
        SOUTH(0, 1),
        WEST(-1, 0);

        private final int dx;
        private final int dz;

        HorizontalDir(int dx, int dz) {
            this.dx = dx;
            this.dz = dz;
        }

        public int dx() {
            return dx;
        }

        public int dz() {
            return dz;
        }

        public HorizontalDir cw() {
            return values()[(ordinal() + 1) & 3];
        }

        public HorizontalDir ccw() {
            return values()[(ordinal() + 3) & 3];
        }

        public HorizontalDir opposite() {
            return values()[(ordinal() + 2) & 3];
        }

        public static HorizontalDir fromDelta(int dx, int dz) {
            if (dx > 0 && dz == 0) {
                return EAST;
            }
            if (dx < 0 && dz == 0) {
                return WEST;
            }
            if (dz > 0 && dx == 0) {
                return SOUTH;
            }
            if (dz < 0 && dx == 0) {
                return NORTH;
            }
            return null;
        }
    }

    public enum BendKind {
        STRAIGHT("straight"),
        LEFT("left"),
        RIGHT("right");

        private final String serializedName;

        BendKind(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }
    }

    public record OrientedCell(
            int x,
            int y,
            int z,
            HorizontalDir facing,
            BendKind bend) {
    }

    private PipePathPlanner() {
    }

    /**
     * Computes per-cell horizontal facing and 90° bend state along {@code cells} (following
     * conveyor/belt semantics where a 90° corner faces {@code inDir} and bends {@code left} or
     * {@code right} toward {@code outDir}).
     */
    public static List<OrientedCell> orientPath(
            List<PlacementStrokePlanner.GridPoint> cells,
            HorizontalDir initialIncomingDir,
            HorizontalDir fallbackFacing) {
        if (cells == null || cells.isEmpty()) {
            return List.of();
        }
        HorizontalDir fallback = fallbackFacing != null ? fallbackFacing : HorizontalDir.NORTH;
        List<OrientedCell> out = new ArrayList<>(cells.size());
        HorizontalDir lastHoriz = initialIncomingDir;
        for (int i = 0; i < cells.size(); i++) {
            var cur = cells.get(i);
            HorizontalDir inDir = (i == 0)
                    ? initialIncomingDir
                    : HorizontalDir.fromDelta(cur.x() - cells.get(i - 1).x(), cur.z() - cells.get(i - 1).z());
            if (inDir != null) {
                lastHoriz = inDir;
            }
            HorizontalDir outDir = (i + 1 < cells.size())
                    ? HorizontalDir.fromDelta(cells.get(i + 1).x() - cur.x(), cells.get(i + 1).z() - cur.z())
                    : null;

            HorizontalDir facing;
            BendKind bend;
            if (inDir != null && outDir != null && inDir != outDir && inDir != outDir.opposite()) {
                facing = inDir;
                bend = (inDir.cw() == outDir) ? BendKind.RIGHT : BendKind.LEFT;
            } else {
                facing = outDir != null ? outDir : (inDir != null ? inDir : (lastHoriz != null ? lastHoriz : fallback));
                bend = BendKind.STRAIGHT;
            }
            out.add(new OrientedCell(cur.x(), cur.y(), cur.z(), facing, bend));
        }
        return List.copyOf(out);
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
            case X_Y_Z -> new char[]{'X', 'Y', 'Z'};
            case Y_X_Z -> new char[]{'Y', 'X', 'Z'};
            case Z_Y_X -> new char[]{'Z', 'Y', 'X'};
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
