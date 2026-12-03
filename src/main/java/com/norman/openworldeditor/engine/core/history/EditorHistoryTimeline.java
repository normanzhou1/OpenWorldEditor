package com.norman.openworldeditor.engine.core.history;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.ToLongFunction;

/**
 * Bounded, pure-Java undo/redo timeline supporting step-by-step undo/redo as well as arbitrary
 * direct jumps to any recorded index (or {@code -1} for the initial state before the first entry).
 *
 * <p>No Minecraft types are referenced so all timeline invariants (branch truncation, byte/count
 * eviction, multi-step jump ordering) are unit tested directly.
 */
public final class EditorHistoryTimeline<T> {

    private final List<T> entries = new ArrayList<>();
    private final int maxEntries;
    private final long maxBytes;
    private final ToLongFunction<T> byteSizer;

    private int currentIndex = -1;
    private long totalBytes;

    public EditorHistoryTimeline(int maxEntries, long maxBytes, ToLongFunction<T> byteSizer) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries must be >= 1, got " + maxEntries);
        }
        if (maxBytes < 1L) {
            throw new IllegalArgumentException("maxBytes must be >= 1, got " + maxBytes);
        }
        this.maxEntries = maxEntries;
        this.maxBytes = maxBytes;
        this.byteSizer = Objects.requireNonNull(byteSizer, "byteSizer");
    }

    /**
     * Sequence of steps needed to move from {@link #currentIndex()} to {@code targetIndex}.
     *
     * @param undo        true if moving backward in history, false if moving forward
     * @param targetIndex resulting cursor index in {@code [-1, size() - 1]}
     * @param steps       ordered steps to reverse (if {@code undo}) or re-apply (if redo)
     */
    public record JumpPlan<T>(boolean undo, int targetIndex, List<T> steps) {
        public boolean isEmpty() {
            return steps.isEmpty();
        }
    }

    /**
     * Appends {@code entry} after discarding any forward redo tail, then evicts the oldest entries
     * whenever capacity or memory limits are exceeded (always retaining at least the newest entry).
     *
     * @return evicted oldest entries, in eviction order
     */
    public List<T> record(T entry) {
        Objects.requireNonNull(entry, "entry");
        if (currentIndex < entries.size() - 1) {
            List<T> tail = entries.subList(currentIndex + 1, entries.size());
            for (T dropped : tail) {
                totalBytes -= Math.max(0L, byteSizer.applyAsLong(dropped));
            }
            tail.clear();
        }
        entries.add(entry);
        totalBytes += Math.max(0L, byteSizer.applyAsLong(entry));
        currentIndex = entries.size() - 1;

        List<T> evicted = new ArrayList<>();
        while (entries.size() > maxEntries || (totalBytes > maxBytes && entries.size() > 1)) {
            T oldest = entries.remove(0);
            totalBytes = Math.max(0L, totalBytes - Math.max(0L, byteSizer.applyAsLong(oldest)));
            currentIndex = Math.max(-1, currentIndex - 1);
            evicted.add(oldest);
        }
        return evicted;
    }

    public boolean canUndo() {
        return currentIndex >= 0;
    }

    public boolean canRedo() {
        return currentIndex < entries.size() - 1;
    }

    public int currentIndex() {
        return currentIndex;
    }

    public int size() {
        return entries.size();
    }

    public long totalBytes() {
        return totalBytes;
    }

    public List<T> entries() {
        return Collections.unmodifiableList(entries);
    }

    /** Computes the ordered jump plan to {@code targetIndex} without mutating {@link #currentIndex()}. */
    public JumpPlan<T> planJumpTo(int targetIndex) {
        if (targetIndex < -1 || targetIndex >= entries.size()) {
            throw new IndexOutOfBoundsException("targetIndex " + targetIndex + " outside [-1, " + (entries.size() - 1) + "]");
        }
        if (targetIndex == currentIndex) {
            return new JumpPlan<>(false, targetIndex, List.of());
        }
        List<T> steps = new ArrayList<>();
        if (targetIndex < currentIndex) {
            for (int i = currentIndex; i > targetIndex; i--) {
                steps.add(entries.get(i));
            }
            return new JumpPlan<>(true, targetIndex, Collections.unmodifiableList(steps));
        }
        for (int i = currentIndex + 1; i <= targetIndex; i++) {
            steps.add(entries.get(i));
        }
        return new JumpPlan<>(false, targetIndex, Collections.unmodifiableList(steps));
    }

    public JumpPlan<T> planUndo() {
        return canUndo() ? planJumpTo(currentIndex - 1) : new JumpPlan<>(true, currentIndex, List.of());
    }

    public JumpPlan<T> planRedo() {
        return canRedo() ? planJumpTo(currentIndex + 1) : new JumpPlan<>(false, currentIndex, List.of());
    }

    /** Advances or rewinds the active cursor after a planned jump has been applied or dispatched. */
    public void commitCursor(int targetIndex) {
        if (targetIndex < -1 || targetIndex >= entries.size()) {
            throw new IndexOutOfBoundsException("targetIndex " + targetIndex + " outside [-1, " + (entries.size() - 1) + "]");
        }
        this.currentIndex = targetIndex;
    }

    public void clear() {
        entries.clear();
        currentIndex = -1;
        totalBytes = 0L;
    }
}
