package com.norman.openworldeditor.engine.core.selection;

import java.util.Objects;

/**
 * Pure Java 3D frustum math for screen-rectangle selection terminated by a horizontal datum plane.
 */
public final class FrustumSelectionMath {

    private FrustumSelectionMath() {
    }

    public static final class Frustum {
        private final double eyeX;
        private final double eyeY;
        private final double eyeZ;
        private final double[] centerDir;
        private final double[] leftNormal;
        private final double[] rightNormal;
        private final double[] topNormal;
        private final double[] bottomNormal;
        private final double[][] cornerDirs;
        private final int datumY;
        private final double maxDistance;
        private final boolean clipBelowDatum;

        /**
         * @param tlDir world-space direction of top-left 2D rectangle corner
         * @param trDir world-space direction of top-right 2D rectangle corner
         * @param brDir world-space direction of bottom-right 2D rectangle corner
         * @param blDir world-space direction of bottom-left 2D rectangle corner
         */
        public Frustum(
                double eyeX,
                double eyeY,
                double eyeZ,
                double[] tlDir,
                double[] trDir,
                double[] brDir,
                double[] blDir,
                int datumY,
                double maxDistance) {
            this.eyeX = eyeX;
            this.eyeY = eyeY;
            this.eyeZ = eyeZ;
            this.datumY = datumY;
            this.maxDistance = Math.max(8.0, maxDistance);
            this.clipBelowDatum = eyeY >= datumY;

            double[] tl = normalize(Objects.requireNonNull(tlDir, "tlDir"));
            double[] tr = normalize(Objects.requireNonNull(trDir, "trDir"));
            double[] br = normalize(Objects.requireNonNull(brDir, "brDir"));
            double[] bl = normalize(Objects.requireNonNull(blDir, "blDir"));
            this.cornerDirs = new double[][]{tl, tr, br, bl};

            this.centerDir = normalize(new double[]{
                    tl[0] + tr[0] + br[0] + bl[0],
                    tl[1] + tr[1] + br[1] + bl[1],
                    tl[2] + tr[2] + br[2] + bl[2]
            });

            this.leftNormal = inwardNormal(cross(bl, tl), centerDir);
            this.rightNormal = inwardNormal(cross(tr, br), centerDir);
            this.topNormal = inwardNormal(cross(tl, tr), centerDir);
            this.bottomNormal = inwardNormal(cross(br, bl), centerDir);
        }

        public boolean containsBlockCenter(int bx, int by, int bz) {
            if (clipBelowDatum) {
                if (by < datumY) {
                    return false;
                }
            } else {
                if (by > datumY) {
                    return false;
                }
            }
            double px = (bx + 0.5) - eyeX;
            double py = (by + 0.5) - eyeY;
            double pz = (bz + 0.5) - eyeZ;
            double forwardDist = px * centerDir[0] + py * centerDir[1] + pz * centerDir[2];
            if (forwardDist < 0.5 || forwardDist > maxDistance) {
                return false;
            }
            return dot(px, py, pz, leftNormal) >= 0.0
                    && dot(px, py, pz, rightNormal) >= 0.0
                    && dot(px, py, pz, topNormal) >= 0.0
                    && dot(px, py, pz, bottomNormal) >= 0.0;
        }

        public BlockBox computeScanBounds(int worldMinY, int worldMaxY, int maxHorizontalRadius) {
            double minX = eyeX, maxX = eyeX;
            double minY = eyeY, maxY = eyeY;
            double minZ = eyeZ, maxZ = eyeZ;

            for (double[] dir : cornerDirs) {
                double t = maxDistance;
                if (Math.abs(dir[1]) > 1e-6) {
                    double planeT = (datumY + 0.5 - eyeY) / dir[1];
                    if (planeT > 0.0 && planeT < maxDistance) {
                        t = planeT;
                    }
                }
                double hx = eyeX + dir[0] * t;
                double hy = eyeY + dir[1] * t;
                double hz = eyeZ + dir[2] * t;
                minX = Math.min(minX, hx);
                maxX = Math.max(maxX, hx);
                minY = Math.min(minY, hy);
                maxY = Math.max(maxY, hy);
                minZ = Math.min(minZ, hz);
                maxZ = Math.max(maxZ, hz);
            }

            int r = Math.max(1, maxHorizontalRadius);
            int bx0 = Math.max((int) Math.floor(eyeX) - r, (int) Math.floor(minX) - 1);
            int bx1 = Math.min((int) Math.floor(eyeX) + r, (int) Math.ceil(maxX) + 1);
            int bz0 = Math.max((int) Math.floor(eyeZ) - r, (int) Math.floor(minZ) - 1);
            int bz1 = Math.min((int) Math.floor(eyeZ) + r, (int) Math.ceil(maxZ) + 1);

            int by0 = (int) Math.floor(minY) - 1;
            int by1 = (int) Math.ceil(maxY) + 1;
            if (clipBelowDatum) {
                by0 = Math.max(by0, datumY);
            } else {
                by1 = Math.min(by1, datumY);
            }
            by0 = Math.max(worldMinY, by0);
            by1 = Math.min(worldMaxY, by1);
            if (by0 > by1) {
                int clamped = Math.max(worldMinY, Math.min(worldMaxY, datumY));
                by0 = clamped;
                by1 = clamped;
            }
            if (bx0 > bx1) {
                bx0 = bx1 = (int) Math.floor(eyeX);
            }
            if (bz0 > bz1) {
                bz0 = bz1 = (int) Math.floor(eyeZ);
            }
            return new BlockBox(bx0, by0, bz0, bx1, by1, bz1);
        }

        private static double[] inwardNormal(double[] n, double[] centerDir) {
            double len = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            if (len < 1e-9) {
                return new double[]{centerDir[0], centerDir[1], centerDir[2]};
            }
            double nx = n[0] / len;
            double ny = n[1] / len;
            double nz = n[2] / len;
            if (nx * centerDir[0] + ny * centerDir[1] + nz * centerDir[2] < 0.0) {
                return new double[]{-nx, -ny, -nz};
            }
            return new double[]{nx, ny, nz};
        }

        private static double[] cross(double[] a, double[] b) {
            return new double[]{
                    a[1] * b[2] - a[2] * b[1],
                    a[2] * b[0] - a[0] * b[2],
                    a[0] * b[1] - a[1] * b[0]
            };
        }

        private static double[] normalize(double[] v) {
            double len = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
            if (len < 1e-9) {
                return new double[]{0.0, 0.0, -1.0};
            }
            return new double[]{v[0] / len, v[1] / len, v[2] / len};
        }

        private static double dot(double x, double y, double z, double[] n) {
            return x * n[0] + y * n[1] + z * n[2];
        }
    }
}
