package com.norman.openworldeditor.engine.core.placement;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Pure-Java 6-neighbor BFS collector for chain-erasing connected pipes, cables, or identical
 * structural runs up to a bounded block cap.
 */
public final class ChainErasePlanner {

    @FunctionalInterface
    public interface Int3Predicate {
        boolean test(int x, int y, int z);
    }

    public static final int DEFAULT_MAX_BLOCKS = 512;
    public static final int HARD_MAX_BLOCKS = 4096;

    private static final int[][] DIRS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private ChainErasePlanner() {
    }

    /**
     * Collects up to {@code min(maxBlocks, HARD_MAX_BLOCKS)} 6-connected positions starting at
     * {@code (startX, startY, startZ)} where {@code matches.test(x, y, z)} holds.
     */
    public static List<int[]> collectConnected(
            int startX,
            int startY,
            int startZ,
            int maxBlocks,
            Int3Predicate matches) {
        Objects.requireNonNull(matches, "matches");
        int cap = Math.max(1, Math.min(maxBlocks, HARD_MAX_BLOCKS));
        if (!matches.test(startX, startY, startZ)) {
            return List.of();
        }
        List<int[]> result = new ArrayList<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();

        long startKey = packWorldPos(startX, startY, startZ);
        visited.add(startKey);
        queue.addLast(new int[]{startX, startY, startZ});

        while (!queue.isEmpty() && result.size() < cap) {
            int[] cur = queue.removeFirst();
            result.add(cur);
            if (result.size() >= cap) {
                break;
            }
            for (int[] dir : DIRS) {
                int nx = cur[0] + dir[0];
                int ny = cur[1] + dir[1];
                int nz = cur[2] + dir[2];
                long key = packWorldPos(nx, ny, nz);
                if (!visited.add(key)) {
                    continue;
                }
                if (matches.test(nx, ny, nz)) {
                    queue.addLast(new int[]{nx, ny, nz});
                }
            }
        }
        return List.copyOf(result);
    }

    private static long packWorldPos(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38)
                | (((long) z & 0x3FFFFFFL) << 12)
                | ((long) y & 0xFFFL);
    }
}
