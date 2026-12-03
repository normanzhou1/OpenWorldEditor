package com.norman.openworldeditor.engine.core.world;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;

import java.util.Objects;

/**
 * Pure-Java datum-plane foundation planner.
 *
 * <p>Given a captured {@link PalettedVolume} snapshot of {@code region}, computes the desired post-edit
 * volume without mutating {@code beforeVolume}: clearing natural hills/obstacles above
 * {@link PlanarizeOptions#datumY()}, laying a flat foundation deck at {@code datumY}, and filling
 * hollow ground beneath either solidly or with world-aligned pillars while optionally preserving
 * player structures and block entities.
 */
public final class TerrainPlanarizer {

    @FunctionalInterface
    public interface BlockClassifier<S> {
        BlockTerrainClass classify(S state, boolean hasBlockEntity);
    }

    public record Plan<S, E>(
            PalettedVolume<S, E> targetVolume,
            int clearedBlocks,
            int filledBlocks,
            int skippedProtectedBlocks) {
    }

    private TerrainPlanarizer() {
    }

    /** Computes the target volume and edit statistics for {@code region}. */
    public static <S, E> Plan<S, E> compute(
            BlockBox region,
            PalettedVolume<S, E> beforeVolume,
            S airState,
            S foundationState,
            PlanarizeOptions options,
            BlockClassifier<S> classifier) {
        Objects.requireNonNull(region, "region");
        Objects.requireNonNull(beforeVolume, "beforeVolume");
        Objects.requireNonNull(airState, "airState");
        Objects.requireNonNull(foundationState, "foundationState");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(classifier, "classifier");

        if (beforeVolume.sizeX() != region.sizeX()
                || beforeVolume.sizeY() != region.sizeY()
                || beforeVolume.sizeZ() != region.sizeZ()) {
            throw new IllegalArgumentException(String.format(
                    "beforeVolume %dx%dx%d does not match region %dx%dx%d",
                    beforeVolume.sizeX(), beforeVolume.sizeY(), beforeVolume.sizeZ(),
                    region.sizeX(), region.sizeY(), region.sizeZ()));
        }

        PalettedVolume<S, E> target = beforeVolume.copy();
        int cleared = 0;
        int filled = 0;
        int skippedProtected = 0;

        int datumY = options.datumY();
        int minX = region.minX();
        int minY = region.minY();
        int minZ = region.minZ();
        int maxY = region.maxY();
        int sizeX = region.sizeX();
        int sizeZ = region.sizeZ();

        for (int lz = 0; lz < sizeZ; lz++) {
            int worldZ = minZ + lz;
            for (int lx = 0; lx < sizeX; lx++) {
                int worldX = minX + lx;

                if (options.clearAbove()) {
                    int clearStartY = Math.max(minY, datumY + 1);
                    for (int worldY = clearStartY; worldY <= maxY; worldY++) {
                        int ly = worldY - minY;
                        S oldState = beforeVolume.get(lx, ly, lz);
                        boolean hasBe = beforeVolume.hasBlockEntity(lx, ly, lz);
                        BlockTerrainClass cls = classifier.classify(oldState, hasBe);
                        if (cls == BlockTerrainClass.UNBREAKABLE) {
                            continue;
                        }
                        if (cls == BlockTerrainClass.PROTECTED_STRUCTURE && options.protectStructures()) {
                            skippedProtected++;
                            continue;
                        }
                        if (cls == BlockTerrainClass.AIR_OR_REPLACEABLE && oldState.equals(airState) && !hasBe) {
                            continue;
                        }
                        target.set(lx, ly, lz, airState);
                        target.removeBlockEntity(lx, ly, lz);
                        cleared++;
                    }
                }

                if (options.fillBelow() && datumY >= minY && datumY <= maxY) {
                    int ly = datumY - minY;
                    S oldState = beforeVolume.get(lx, ly, lz);
                    boolean hasBe = beforeVolume.hasBlockEntity(lx, ly, lz);
                    BlockTerrainClass cls = classifier.classify(oldState, hasBe);
                    if (cls == BlockTerrainClass.PROTECTED_STRUCTURE && options.protectStructures()) {
                        skippedProtected++;
                    } else if (cls != BlockTerrainClass.UNBREAKABLE
                            && (!oldState.equals(foundationState) || hasBe)) {
                        target.set(lx, ly, lz, foundationState);
                        target.removeBlockEntity(lx, ly, lz);
                        filled++;
                    }
                }

                if (options.fillBelow()) {
                    boolean wantsSupport = options.fillMode() == FoundationFillMode.SOLID
                            || (Math.floorMod(worldX, options.pillarSpacing()) == 0
                                    && Math.floorMod(worldZ, options.pillarSpacing()) == 0);
                    if (wantsSupport) {
                        int supportTopY = Math.min(maxY, datumY - 1);
                        for (int worldY = supportTopY; worldY >= minY; worldY--) {
                            int ly = worldY - minY;
                            S oldState = beforeVolume.get(lx, ly, lz);
                            boolean hasBe = beforeVolume.hasBlockEntity(lx, ly, lz);
                            BlockTerrainClass cls = classifier.classify(oldState, hasBe);
                            if (cls == BlockTerrainClass.AIR_OR_REPLACEABLE) {
                                target.set(lx, ly, lz, foundationState);
                                target.removeBlockEntity(lx, ly, lz);
                                filled++;
                            } else if (options.stopAtSolidGround()) {
                                break;
                            }
                        }
                    }
                }
            }
        }

        return new Plan<>(target, cleared, filled, skippedProtected);
    }
}
