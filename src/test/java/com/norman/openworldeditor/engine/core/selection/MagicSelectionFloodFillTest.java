package com.norman.openworldeditor.engine.core.selection;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MagicSelectionFloodFillTest {

    @Test
    void respectsDiagonalToggle() {
        Set<String> blocks = Set.of("0,0,0", "1,0,1", "2,0,2");
        MagicSelectionFloodFill.BlockMatcher matcher = (x, y, z) -> blocks.contains(x + "," + y + "," + z);

        var r6 = MagicSelectionFloodFill.floodFill(0, 0, 0, false, 100, 32, 32, matcher);
        assertEquals(1, r6.positions().size());
        assertFalse(r6.truncated());

        var r26 = MagicSelectionFloodFill.floodFill(0, 0, 0, true, 100, 32, 32, matcher);
        assertEquals(3, r26.positions().size());
        assertFalse(r26.truncated());
    }

    @Test
    void truncatesAtRadiusAndMaxBlocks() {
        MagicSelectionFloodFill.BlockMatcher plane = (x, y, z) -> y == 0;

        var radiusLimited = MagicSelectionFloodFill.floodFill(0, 0, 0, false, 10_000, 2, 1, plane);
        assertEquals(25, radiusLimited.positions().size());
        assertTrue(radiusLimited.truncated());

        var countLimited = MagicSelectionFloodFill.floodFill(0, 0, 0, false, 10, 32, 32, plane);
        assertEquals(10, countLimited.positions().size());
        assertTrue(countLimited.truncated());
    }

    @Test
    void returnsEmptyWhenSeedDoesNotMatch() {
        var r = MagicSelectionFloodFill.floodFill(0, 0, 0, false, 100, 32, 32, (x, y, z) -> false);
        assertTrue(r.positions().isEmpty());
        assertFalse(r.truncated());
    }
}
