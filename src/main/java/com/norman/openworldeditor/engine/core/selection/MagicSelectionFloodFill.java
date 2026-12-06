package com.norman.openworldeditor.engine.core.selection;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Pure Java 3D connected-component flood fill for the Magic Select tool, with optional diagonal
 * adjacency (6-connected vs 26-connected) and horizontal/vertical/count caps.
 */
public final class MagicSelectionFloodFill {

    @FunctionalInterface
    public interface BlockMatcher {
        boolean matches(int x, int y, int z);
    }

    public record Result(List<int[]> positions, boolean truncated, String stopReason) {
    }

    private MagicSelectionFloodFill() {
    }

    public static Result floodFill(
            int seedX,
            int seedY,
            int seedZ,
            boolean includeDiagonals,
            int maxBlocks,
            int maxHorizontalRadius,
            int maxVerticalRadius,
            BlockMatcher matcher) {
        Objects.requireNonNull(matcher, "matcher");
        if (maxBlocks <= 0 || !matcher.matches(seedX, seedY, seedZ)) {
            return new Result(List.of(), false, "");
        }
        int hRadius = Math.max(0, maxHorizontalRadius);
        int vRadius = Math.max(0, maxVerticalRadius);

        List<int[]> collected = new ArrayList<>(Math.min(maxBlocks, 256));
        HashSet<Long> visited = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();

        long seedKey = packOffset(0, 0, 0);
        visited.add(seedKey);
        queue.add(new int[]{seedX, seedY, seedZ});

        boolean hitRadiusLimit = false;
        boolean hitCountLimit = false;

        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            collected.add(cur);
            if (collected.size() >= maxBlocks) {
                if (!queue.isEmpty()) {
                    hitCountLimit = true;
                }
                break;
            }

            if (includeDiagonals) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) {
                                continue;
                            }
                            if (tryEnqueue(cur[0] + dx, cur[1] + dy, cur[2] + dz,
                                    seedX, seedY, seedZ, hRadius, vRadius,
                                    visited, queue, matcher)) {
                                hitRadiusLimit = true;
                            }
                        }
                    }
                }
            } else {
                if (tryEnqueue(cur[0] + 1, cur[1], cur[2], seedX, seedY, seedZ, hRadius, vRadius, visited, queue, matcher)) hitRadiusLimit = true;
                if (tryEnqueue(cur[0] - 1, cur[1], cur[2], seedX, seedY, seedZ, hRadius, vRadius, visited, queue, matcher)) hitRadiusLimit = true;
                if (tryEnqueue(cur[0], cur[1] + 1, cur[2], seedX, seedY, seedZ, hRadius, vRadius, visited, queue, matcher)) hitRadiusLimit = true;
                if (tryEnqueue(cur[0], cur[1] - 1, cur[2], seedX, seedY, seedZ, hRadius, vRadius, visited, queue, matcher)) hitRadiusLimit = true;
                if (tryEnqueue(cur[0], cur[1], cur[2] + 1, seedX, seedY, seedZ, hRadius, vRadius, visited, queue, matcher)) hitRadiusLimit = true;
                if (tryEnqueue(cur[0], cur[1], cur[2] - 1, seedX, seedY, seedZ, hRadius, vRadius, visited, queue, matcher)) hitRadiusLimit = true;
            }
        }

        boolean truncated = hitCountLimit || hitRadiusLimit;
        String reason = hitCountLimit
                ? "已达最大格数上限 (" + maxBlocks + ")"
                : (hitRadiusLimit ? "已达范围半径上限 (" + hRadius + " 格)" : "");
        return new Result(List.copyOf(collected), truncated, reason);
    }

    /** Returns true if the candidate matched the predicate but exceeded the horizontal/vertical radius cap. */
    private static boolean tryEnqueue(
            int nx, int ny, int nz,
            int seedX, int seedY, int seedZ,
            int hRadius, int vRadius,
            HashSet<Long> visited,
            ArrayDeque<int[]> queue,
            BlockMatcher matcher) {
        int ox = nx - seedX;
        int oy = ny - seedY;
        int oz = nz - seedZ;
        if (Math.abs(ox) > hRadius || Math.abs(oz) > hRadius || Math.abs(oy) > vRadius) {
            return matcher.matches(nx, ny, nz);
        }
        long key = packOffset(ox, oy, oz);
        if (!visited.add(key)) {
            return false;
        }
        if (matcher.matches(nx, ny, nz)) {
            queue.add(new int[]{nx, ny, nz});
        }
        return false;
    }

    private static long packOffset(int ox, int oy, int oz) {
        long x = (ox + 1048576L) & 0x1FFFFFL;
        long y = (oy + 1024L) & 0xFFFL;
        long z = (oz + 1048576L) & 0x1FFFFFL;
        return (x << 33) | (y << 21) | z;
    }
}
