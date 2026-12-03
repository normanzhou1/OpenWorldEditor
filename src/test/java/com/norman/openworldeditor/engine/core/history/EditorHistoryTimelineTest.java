package com.norman.openworldeditor.engine.core.history;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorHistoryTimelineTest {

    private record DummyEntry(String name, long bytes) {
    }

    @Test
    void undoRedoAndDirectJumpProduceExactStepOrder() {
        EditorHistoryTimeline<DummyEntry> timeline =
                new EditorHistoryTimeline<>(10, 1024L, DummyEntry::bytes);

        timeline.record(new DummyEntry("e0", 10));
        timeline.record(new DummyEntry("e1", 10));
        timeline.record(new DummyEntry("e2", 10));
        assertEquals(2, timeline.currentIndex());

        // Jump all the way back to initial state (-1)
        var back = timeline.planJumpTo(-1);
        assertTrue(back.undo());
        assertEquals(List.of(
                new DummyEntry("e2", 10),
                new DummyEntry("e1", 10),
                new DummyEntry("e0", 10)), back.steps());
        timeline.commitCursor(back.targetIndex());
        assertFalse(timeline.canUndo());
        assertTrue(timeline.canRedo());

        // Jump forward to e1 (index 1)
        var forward = timeline.planJumpTo(1);
        assertFalse(forward.undo());
        assertEquals(List.of(
                new DummyEntry("e0", 10),
                new DummyEntry("e1", 10)), forward.steps());
        timeline.commitCursor(forward.targetIndex());
        assertEquals(1, timeline.currentIndex());
        assertEquals(30L, timeline.totalBytes());
    }

    @Test
    void recordingAfterUndoTruncatesForwardTailAndUpdatesBytes() {
        EditorHistoryTimeline<DummyEntry> timeline =
                new EditorHistoryTimeline<>(10, 1024L, DummyEntry::bytes);

        timeline.record(new DummyEntry("a", 100));
        timeline.record(new DummyEntry("b", 200));
        timeline.record(new DummyEntry("c", 300));

        var undo = timeline.planUndo();
        timeline.commitCursor(undo.targetIndex());
        assertEquals(1, timeline.currentIndex());

        timeline.record(new DummyEntry("d", 50));
        assertEquals(3, timeline.size());
        assertEquals(2, timeline.currentIndex());
        assertEquals(350L, timeline.totalBytes());
        assertFalse(timeline.canRedo());
    }

    @Test
    void evictionEnforcesCountAndByteCapsWhileKeepingNewestEntry() {
        EditorHistoryTimeline<DummyEntry> timeline =
                new EditorHistoryTimeline<>(3, 250L, DummyEntry::bytes);

        timeline.record(new DummyEntry("a", 100));
        timeline.record(new DummyEntry("b", 100));
        List<DummyEntry> evicted1 = timeline.record(new DummyEntry("c", 100));
        // Total was 300 > 250, so "a" gets evicted -> b, c remain (200 bytes)
        assertEquals(1, evicted1.size());
        assertEquals("a", evicted1.get(0).name());
        assertEquals(2, timeline.size());
        assertEquals(1, timeline.currentIndex());

        // Oversized single entry evicts older ones, still keeps itself
        List<DummyEntry> evicted2 = timeline.record(new DummyEntry("huge", 500));
        assertEquals(2, evicted2.size());
        assertEquals(1, timeline.size());
        assertEquals(0, timeline.currentIndex());
        assertEquals(500L, timeline.totalBytes());
    }
}
