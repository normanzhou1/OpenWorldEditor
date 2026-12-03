package com.norman.openworldeditor.engine.core.selection;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockBoxTest {

    @Test
    void betweenNormalisesCorners() {
        BlockBox box = BlockBox.between(10, 20, 30, 1, 2, 3);

        assertEquals(1, box.minX());
        assertEquals(2, box.minY());
        assertEquals(3, box.minZ());
        assertEquals(10, box.maxX());
        assertEquals(20, box.maxY());
        assertEquals(30, box.maxZ());
    }

    @Test
    void sizesAreInclusiveOnBothEnds() {
        BlockBox box = BlockBox.single(5, 6, 7);

        assertEquals(1, box.sizeX());
        assertEquals(1, box.sizeY());
        assertEquals(1, box.sizeZ());
        assertEquals(1L, box.volume());

        BlockBox larger = BlockBox.between(0, 0, 0, 2, 3, 4);
        assertEquals(3, larger.sizeX());
        assertEquals(4, larger.sizeY());
        assertEquals(5, larger.sizeZ());
        assertEquals(60L, larger.volume());
    }

    @Test
    void volumeDoesNotOverflowForLargeSelections() {
        BlockBox box = BlockBox.between(0, 0, 0, 1999, 1999, 1999);

        assertEquals(2000, box.sizeX());
        assertEquals(8_000_000_000L, box.volume(), "8e9 exceeds int range and must still be correct");
    }

    @Test
    void containsChecksEachAxisInclusively() {
        BlockBox box = BlockBox.between(0, 0, 0, 2, 2, 2);

        assertTrue(box.contains(0, 0, 0));
        assertTrue(box.contains(2, 2, 2));
        assertFalse(box.contains(3, 2, 2));
        assertFalse(box.contains(-1, 0, 0));
    }

    @Test
    void containmentOfAnotherBox() {
        BlockBox outer = BlockBox.between(0, 0, 0, 4, 4, 4);
        BlockBox inner = BlockBox.between(1, 1, 1, 3, 3, 3);
        BlockBox overlapping = BlockBox.between(3, 3, 3, 6, 6, 6);

        assertTrue(outer.contains(inner));
        assertFalse(inner.contains(outer));
        assertFalse(outer.contains(overlapping));
    }

    @Test
    void intersectionAndDisjointness() {
        BlockBox a = BlockBox.between(0, 0, 0, 3, 3, 3);
        BlockBox b = BlockBox.between(2, 2, 2, 5, 5, 5);

        BlockBox overlap = a.intersection(b).orElseThrow();
        assertEquals(2, overlap.minX());
        assertEquals(3, overlap.maxX());

        BlockBox far = BlockBox.between(10, 10, 10, 12, 12, 12);
        assertFalse(a.intersects(far));
        assertEquals(Optional.empty(), a.intersection(far));
    }

    @Test
    void expandAndGrowChangeEveryFace() {
        BlockBox box = BlockBox.between(0, 0, 0, 1, 1, 1);

        BlockBox expanded = box.expand(1, 2, 3);
        assertEquals(-1, expanded.minX());
        assertEquals(-2, expanded.minY());
        assertEquals(-3, expanded.minZ());
        assertEquals(2, expanded.maxX());
        assertEquals(3, expanded.maxY());
        assertEquals(4, expanded.maxZ());

        BlockBox grown = box.grow(2);
        assertEquals(6, grown.sizeX());
        assertEquals(6, grown.sizeY());
        assertEquals(6, grown.sizeZ());
    }

    @Test
    void shrinkCollapsesWhenTooSmall() {
        BlockBox box = BlockBox.between(0, 0, 0, 4, 4, 4);

        BlockBox shrunk = box.shrink(1).orElseThrow();
        assertEquals(1, shrunk.minX());
        assertEquals(3, shrunk.maxX());

        assertEquals(Optional.empty(), BlockBox.single(0, 0, 0).shrink(1));
        assertThrows(IllegalArgumentException.class, () -> box.shrink(-1));
    }

    @Test
    void includeAndUnion() {
        BlockBox box = BlockBox.between(0, 0, 0, 1, 1, 1);

        BlockBox included = box.include(5, -5, 2);
        assertEquals(5, included.maxX());
        assertEquals(-5, included.minY());
        assertEquals(2, included.maxZ());

        BlockBox union = box.union(BlockBox.between(10, 10, 10, 11, 11, 11));
        assertEquals(12, union.sizeX());
        assertEquals(0, union.minX());
        assertEquals(11, union.maxX());
    }

    @Test
    void translateMovesWithoutResizing() {
        BlockBox box = BlockBox.between(0, 0, 0, 1, 1, 1);

        BlockBox moved = box.translate(100, -20, 3);

        assertEquals(100, moved.minX());
        assertEquals(-20, moved.minY());
        assertEquals(3, moved.minZ());
        assertEquals(box.sizeX(), moved.sizeX());
    }

    @Test
    void touchedChunksAlignToTheSixteenGrid() {
        assertEquals(1L, BlockBox.between(0, 0, 0, 15, 0, 15).touchedChunkCount());
        assertEquals(4L, BlockBox.between(0, 0, 0, 16, 0, 16).touchedChunkCount());
        assertEquals(1L, BlockBox.between(0, 0, 0, 0, 15, 0).touchedChunkCount());
        assertEquals(2L, BlockBox.between(-1, 0, 0, 0, 0, 0).touchedChunkCount(),
                "a box straddling x=-1..0 touches two chunk columns");
    }

    @Test
    void rejectsInvertedBounds() {
        assertThrows(IllegalArgumentException.class, () -> new BlockBox(5, 0, 0, 4, 0, 0));
    }
}
