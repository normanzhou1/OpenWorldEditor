package com.norman.openworldeditor.engine.core.placement;

import java.util.Objects;

/**
 * Pure-Java terrain conformity solver for blueprint / multiblock placement.
 *
 * <p>Searches a local vertical window around the raycast hint height {@code hintY} to seat the
 * blueprint's bottom footprint cleanly onto solid terrain without sinking into bumps when a clean
 * elevation exists nearby.
 */
public final class BlueprintTerrainFitter {

    public static final int DEFAULT_SEARCH_WINDOW = 4;

    @FunctionalInterface
    public interface SolidQuery {
        boolean isSolid(int x, int y, int z);
    }

    private BlueprintTerrainFitter() {
    }

    public static int fitY(
            int ox,
            int hintY,
            int oz,
            int sizeX,
            int sizeY,
            int sizeZ,
            SolidQuery solidQuery) {
        return fitY(ox, hintY, oz, sizeX, sizeY, sizeZ, solidQuery, DEFAULT_SEARCH_WINDOW);
    }

    public static int fitY(
            int ox,
            int hintY,
            int oz,
            int sizeX,
            int sizeY,
            int sizeZ,
            SolidQuery solidQuery,
            int searchWindow) {
        Objects.requireNonNull(solidQuery, "solidQuery");
        int sx = Math.max(1, sizeX);
        int sz = Math.max(1, sizeZ);
        int window = Math.max(0, searchWindow);
        int stepX = Math.max(1, (sx + 7) / 8);
        int stepZ = Math.max(1, (sz + 7) / 8);

        int bestY = hintY;
        boolean foundAnySupport = false;
        int bestIntrusion = Integer.MAX_VALUE;
        int bestDistance = Integer.MAX_VALUE;
        int bestSupport = -1;

        for (int dy = -window; dy <= window; dy++) {
            int candidateY = hintY + dy;
            int intrusion = 0;
            int support = 0;
            for (int lz = 0; lz < sz; lz += stepZ) {
                int wz = oz + lz;
                for (int lx = 0; lx < sx; lx += stepX) {
                    int wx = ox + lx;
                    if (solidQuery.isSolid(wx, candidateY, wz)) {
                        intrusion++;
                    }
                    if (solidQuery.isSolid(wx, candidateY - 1, wz)) {
                        support++;
                    }
                }
            }
            // Also always sample far corner when step > 1
            if (stepX > 1 || stepZ > 1) {
                int farX = ox + sx - 1;
                int farZ = oz + sz - 1;
                if (solidQuery.isSolid(farX, candidateY, farZ)) {
                    intrusion++;
                }
                if (solidQuery.isSolid(farX, candidateY - 1, farZ)) {
                    support++;
                }
            }
            if (support == 0) {
                continue;
            }
            foundAnySupport = true;
            int dist = Math.abs(dy);
            boolean better = false;
            if (intrusion < bestIntrusion) {
                better = true;
            } else if (intrusion == bestIntrusion) {
                if (dist < bestDistance) {
                    better = true;
                } else if (dist == bestDistance && support > bestSupport) {
                    better = true;
                }
            }
            if (better) {
                bestY = candidateY;
                bestIntrusion = intrusion;
                bestDistance = dist;
                bestSupport = support;
            }
        }
        return foundAnySupport ? bestY : hintY;
    }
}
