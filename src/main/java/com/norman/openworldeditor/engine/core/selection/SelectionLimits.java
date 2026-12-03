package com.norman.openworldeditor.engine.core.selection;

import java.util.Objects;
import java.util.Optional;

/**
 * Caps on how big a selection may be, checked before anything expensive happens.
 *
 * <p>The limits exist to protect the server: a single 256³ selection is 16.7 million blocks, which
 * would blow both the snapshot and the per-tick budget long before any edit code runs. Refusing
 * early with a readable reason is the difference between "the editor said no" and "the server
 * died".
 *
 * @param maxBlocks     maximum block count of one selection
 * @param maxAxisLength maximum length along any single axis
 */
public record SelectionLimits(int maxBlocks, int maxAxisLength) {

    /** 1 million blocks: a 100³ machine fits comfortably, a whole chunk column does not. */
    public static final SelectionLimits DEFAULT = new SelectionLimits(1_000_000, 512);

    public SelectionLimits {
        if (maxBlocks < 1) {
            throw new IllegalArgumentException("maxBlocks must be >= 1, got " + maxBlocks);
        }
        if (maxAxisLength < 1) {
            throw new IllegalArgumentException("maxAxisLength must be >= 1, got " + maxAxisLength);
        }
    }

    /**
     * Checks a selection.
     *
     * @return empty when acceptable, otherwise a human-readable reason for the refusal
     */
    public Optional<String> validate(BlockBox box) {
        Objects.requireNonNull(box, "box");
        if (box.sizeX() > maxAxisLength) {
            return Optional.of("selection is " + box.sizeX() + " long along X, limit is " + maxAxisLength);
        }
        if (box.sizeY() > maxAxisLength) {
            return Optional.of("selection is " + box.sizeY() + " long along Y, limit is " + maxAxisLength);
        }
        if (box.sizeZ() > maxAxisLength) {
            return Optional.of("selection is " + box.sizeZ() + " long along Z, limit is " + maxAxisLength);
        }
        long volume = box.volume();
        if (volume > maxBlocks) {
            return Optional.of("selection holds " + volume + " blocks, limit is " + maxBlocks);
        }
        return Optional.empty();
    }

    public boolean accepts(BlockBox box) {
        return validate(box).isEmpty();
    }
}
