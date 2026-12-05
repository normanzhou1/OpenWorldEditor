package com.norman.openworldeditor.engine.core.placement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java Dyson Sphere Program-inspired drag-stroke planner for both single-block brush
 * placement and tiled blueprint placement, supporting dense 6-connected stepping and reverse-drag
 * erasure of previously placed ghosts.
 */
public final class PlacementStrokePlanner {

    public static final int MAX_BLOCK_STROKE = 16_384;
    public static final int MAX_BLUEPRINT_STAMPS = 128;

    public record GridPoint(int x, int y, int z) {
    }

    public record BlueprintStamp(int ox, int oy, int oz) {
    }

    @FunctionalInterface
    public interface HeightResolver {
        int resolveY(int ox, int hintY, int oz);
    }

    private final List<GridPoint> blockPoints = new ArrayList<>();
    private GridPoint prevBlockCursor;

    private final List<BlueprintStamp> blueprintStamps = new ArrayList<>();
    private int stampSizeX;
    private int stampSizeY;
    private int stampSizeZ;
    private int stampStepX;
    private int stampStepZ;

    public void clear() {
        blockPoints.clear();
        prevBlockCursor = null;
        blueprintStamps.clear();
        stampSizeX = 0;
        stampSizeY = 0;
        stampSizeZ = 0;
        stampStepX = 0;
        stampStepZ = 0;
    }

    public List<GridPoint> blockPoints() {
        return Collections.unmodifiableList(blockPoints);
    }

    public List<BlueprintStamp> blueprintStamps() {
        return Collections.unmodifiableList(blueprintStamps);
    }

    public void beginBlockStroke(int x, int y, int z) {
        clear();
        GridPoint start = new GridPoint(x, y, z);
        blockPoints.add(start);
        prevBlockCursor = start;
    }

    /**
     * Advances a single-block brush stroke to {@code (x, y, z)}.
     *
     * <p>Moving the cursor back onto a previously placed ghost removes it (popping the tail when
     * backing up along the trail, or erasing the touched point); moving forward fills all
     * 6-connected intermediate cells so rapid cursor sweeps never leave gaps.
     */
    public void advanceBlockStroke(int x, int y, int z) {
        if (prevBlockCursor == null) {
            beginBlockStroke(x, y, z);
            return;
        }
        GridPoint target = new GridPoint(x, y, z);
        if (target.equals(prevBlockCursor)) {
            return;
        }
        int existingIdx = blockPoints.indexOf(target);
        if (existingIdx >= 0) {
            if (existingIdx == blockPoints.size() - 2 && blockPoints.size() > 1) {
                blockPoints.remove(blockPoints.size() - 1);
            } else if (blockPoints.size() > 1) {
                blockPoints.remove(existingIdx);
            }
            prevBlockCursor = target;
            return;
        }

        List<GridPoint> steps = step6Connected(prevBlockCursor, target);
        for (GridPoint step : steps) {
            if (blockPoints.size() >= MAX_BLOCK_STROKE) {
                break;
            }
            if (!blockPoints.contains(step)) {
                blockPoints.add(step);
            }
        }
        prevBlockCursor = target;
    }

    public void beginBlueprintStroke(
            int ox, int oy, int oz, int sizeX, int sizeY, int sizeZ, int spacing) {
        clear();
        this.stampSizeX = Math.max(1, sizeX);
        this.stampSizeY = Math.max(1, sizeY);
        this.stampSizeZ = Math.max(1, sizeZ);
        int gap = Math.max(0, spacing);
        this.stampStepX = this.stampSizeX + gap;
        this.stampStepZ = this.stampSizeZ + gap;
        blueprintStamps.add(new BlueprintStamp(ox, oy, oz));
    }

    /**
     * Advances a blueprint tiling brush stroke toward {@code (targetOx, targetOy, targetOz)}.
     *
     * <p>Dragging back over an earlier stamp truncates the trailing stamps (DSP pull-back erase);
     * dragging forward tiles non-overlapping stamps along the dominant horizontal axis at
     * {@code size + spacing} stride, snapping each new stamp's Y via {@code heightResolver}.
     */
    public void advanceBlueprintStroke(
            int targetOx, int targetOy, int targetOz, HeightResolver heightResolver) {
        if (blueprintStamps.isEmpty()) {
            return;
        }
        int centerX = targetOx + stampSizeX / 2;
        int centerZ = targetOz + stampSizeZ / 2;
        for (int i = 0; i < blueprintStamps.size() - 1; i++) {
            BlueprintStamp s = blueprintStamps.get(i);
            if (centerX >= s.ox() && centerX < s.ox() + stampSizeX
                    && centerZ >= s.oz() && centerZ < s.oz() + stampSizeZ) {
                while (blueprintStamps.size() > i + 1) {
                    blueprintStamps.remove(blueprintStamps.size() - 1);
                }
                return;
            }
        }

        BlueprintStamp tail = blueprintStamps.get(blueprintStamps.size() - 1);
        while (blueprintStamps.size() < MAX_BLUEPRINT_STAMPS) {
            int dx = targetOx - tail.ox();
            int dz = targetOz - tail.oz();
            boolean stepXReady = Math.abs(dx) >= stampStepX;
            boolean stepZReady = Math.abs(dz) >= stampStepZ;
            if (!stepXReady && !stepZReady) {
                break;
            }
            double ratioX = stepXReady ? Math.abs(dx) / (double) stampStepX : 0.0;
            double ratioZ = stepZReady ? Math.abs(dz) / (double) stampStepZ : 0.0;
            int nextOx = tail.ox();
            int nextOz = tail.oz();
            if (ratioX >= ratioZ) {
                nextOx += (dx > 0 ? stampStepX : -stampStepX);
            } else {
                nextOz += (dz > 0 ? stampStepZ : -stampStepZ);
            }
            if (overlapsAnyStamp(nextOx, nextOz)) {
                break;
            }
            int nextOy = heightResolver != null ? heightResolver.resolveY(nextOx, targetOy, nextOz) : targetOy;
            BlueprintStamp next = new BlueprintStamp(nextOx, nextOy, nextOz);
            blueprintStamps.add(next);
            tail = next;
        }
    }

    private boolean overlapsAnyStamp(int ox, int oz) {
        int maxX = ox + stampSizeX - 1;
        int maxZ = oz + stampSizeZ - 1;
        for (BlueprintStamp s : blueprintStamps) {
            int sMaxX = s.ox() + stampSizeX - 1;
            int sMaxZ = s.oz() + stampSizeZ - 1;
            if (ox <= sMaxX && maxX >= s.ox() && oz <= sMaxZ && maxZ >= s.oz()) {
                return true;
            }
        }
        return false;
    }

    /** Steps from {@code a} to {@code b} with 1-axis-at-a-time 6-connected integer moves. */
    static List<GridPoint> step6Connected(GridPoint a, GridPoint b) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        int x = a.x();
        int y = a.y();
        int z = a.z();
        int dx = Math.abs(b.x() - x);
        int dy = Math.abs(b.y() - y);
        int dz = Math.abs(b.z() - z);
        int sx = Integer.compare(b.x(), x);
        int sy = Integer.compare(b.y(), y);
        int sz = Integer.compare(b.z(), z);
        int total = dx + dy + dz;
        if (total == 0) {
            return List.of();
        }
        List<GridPoint> out = new ArrayList<>(total);
        double errX = 0.0;
        double errY = 0.0;
        double errZ = 0.0;
        double stepRateX = dx / (double) total;
        double stepRateY = dy / (double) total;
        double stepRateZ = dz / (double) total;

        for (int i = 0; i < total; i++) {
            errX += stepRateX;
            errY += stepRateY;
            errZ += stepRateZ;
            boolean canX = x != b.x();
            boolean canY = y != b.y();
            boolean canZ = z != b.z();

            double scoreX = canX ? errX : -1.0;
            double scoreY = canY ? errY : -1.0;
            double scoreZ = canZ ? errZ : -1.0;

            if (scoreX >= scoreY && scoreX >= scoreZ) {
                x += sx;
                errX -= 1.0;
            } else if (scoreY >= scoreZ) {
                y += sy;
                errY -= 1.0;
            } else {
                z += sz;
                errZ -= 1.0;
            }
            out.add(new GridPoint(x, y, z));
        }
        return out;
    }
}
