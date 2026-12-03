package com.norman.openworldeditor.engine.core.selection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CornerSelectionTest {

    @Test
    void firstClickOnlyRecordsACorner() {
        CornerSelection selection = new CornerSelection();

        assertFalse(selection.click(1, 2, 3));
        assertTrue(selection.box().isEmpty());
        assertTrue(selection.pendingCorner().isPresent());
        assertArrayEquals(new int[]{1, 2, 3}, selection.pendingCorner().orElseThrow());
    }

    @Test
    void secondClickCompletesANormalisedBox() {
        CornerSelection selection = new CornerSelection();

        selection.click(10, 20, 30);

        assertTrue(selection.click(1, 2, 3));
        BlockBox box = selection.box().orElseThrow();
        assertEquals(1, box.minX());
        assertEquals(30, box.maxZ());
        assertEquals(10, box.sizeX());
        assertTrue(selection.pendingCorner().isEmpty());
    }

    @Test
    void clickingASinglePointTwiceYieldsOneBlock() {
        CornerSelection selection = new CornerSelection();
        selection.click(4, 5, 6);
        selection.click(4, 5, 6);

        BlockBox box = selection.box().orElseThrow();
        assertEquals(1L, box.volume());
    }

    @Test
    void thirdClickStartsANewSelectionAndDropsTheOldBox() {
        CornerSelection selection = new CornerSelection();
        selection.click(0, 0, 0);
        selection.click(1, 1, 1);
        assertTrue(selection.box().isPresent());

        assertFalse(selection.click(50, 50, 50));
        assertTrue(selection.box().isEmpty(), "a new selection must not keep the previous box alive");
        assertArrayEquals(new int[]{50, 50, 50}, selection.pendingCorner().orElseThrow());
    }

    @Test
    void clearDropsEverything() {
        CornerSelection selection = new CornerSelection();
        selection.click(0, 0, 0);

        selection.clear();

        assertTrue(selection.isIdle());
        assertTrue(selection.box().isEmpty());
        assertTrue(selection.pendingCorner().isEmpty());
    }

    @Test
    void pendingCornerIsDefensivelyCopied() {
        CornerSelection selection = new CornerSelection();
        selection.click(1, 2, 3);

        int[] corner = selection.pendingCorner().orElseThrow();
        corner[0] = 999;

        assertArrayEquals(new int[]{1, 2, 3}, selection.pendingCorner().orElseThrow());
    }

    @Test
    void setReplacesTheBoxAndClearsThePendingCorner() {
        CornerSelection selection = new CornerSelection();
        selection.click(0, 0, 0);

        selection.set(BlockBox.between(7, 7, 7, 8, 8, 8));

        assertEquals(7, selection.box().orElseThrow().minX());
        assertTrue(selection.pendingCorner().isEmpty());
        assertFalse(selection.isIdle());
    }
}
