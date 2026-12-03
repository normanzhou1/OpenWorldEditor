package com.norman.openworldeditor.engine.core.selection;

import java.util.Objects;
import java.util.Optional;

/**
 * Two-corner selection workflow: the first click sets a corner, the second completes the box, the
 * third starts a new selection.
 *
 * <p>Starting a new selection <strong>discards</strong> the previous box immediately. The
 * alternative — keeping the old box until the new one is complete — makes "is this box still the
 * one that will be edited?" ambiguous, and ambiguity in an editor that writes to the world is worse
 * than a flicker in the preview.
 */
public final class CornerSelection {

    private int[] pendingCorner;
    private BlockBox box;

    /** Records a corner click. Returns true when this click completed a selection. */
    public boolean click(int x, int y, int z) {
        if (pendingCorner == null) {
            pendingCorner = new int[]{x, y, z};
            box = null;
            return false;
        }
        box = BlockBox.between(pendingCorner[0], pendingCorner[1], pendingCorner[2], x, y, z);
        pendingCorner = null;
        return true;
    }

    /** The completed selection, if the second corner has been placed. */
    public Optional<BlockBox> box() {
        return Optional.ofNullable(box);
    }

    /**
     * The first corner of an in-progress selection, or empty when idle.
     *
     * @return {@code {x, y, z}}
     */
    public Optional<int[]> pendingCorner() {
        return pendingCorner == null ? Optional.empty() : Optional.of(pendingCorner.clone());
    }

    public boolean isIdle() {
        return pendingCorner == null && box == null;
    }

    public void clear() {
        pendingCorner = null;
        box = null;
    }

    /** Replaces the completed selection, e.g. after a palette/tool operation changed it. */
    public void set(BlockBox replacement) {
        Objects.requireNonNull(replacement, "replacement");
        pendingCorner = null;
        box = replacement;
    }
}
