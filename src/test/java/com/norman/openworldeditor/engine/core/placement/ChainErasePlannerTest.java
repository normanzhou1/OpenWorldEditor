package com.norman.openworldeditor.engine.core.placement;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChainErasePlannerTest {

    @Test
    void collectsConnected6NeighborsAndStopsAtCap() {
        // L-shaped run of 5 blocks + 1 disconnected block at (10, 0, 0)
        Set<String> pipeBlocks = Set.of(
                "0,0,0", "1,0,0", "2,0,0", "2,1,0", "2,1,1",
                "10,0,0"
        );
        List<int[]> collected = ChainErasePlanner.collectConnected(
                0, 0, 0,
                ChainErasePlanner.DEFAULT_MAX_BLOCKS,
                (x, y, z) -> pipeBlocks.contains(x + "," + y + "," + z));

        assertEquals(5, collected.size());
        assertTrue(collected.stream().noneMatch(p -> p[0] == 10));

        List<int[]> capped = ChainErasePlanner.collectConnected(
                0, 0, 0,
                3,
                (x, y, z) -> pipeBlocks.contains(x + "," + y + "," + z));
        assertEquals(3, capped.size());

        List<int[]> missed = ChainErasePlanner.collectConnected(
                99, 0, 0,
                16,
                (x, y, z) -> pipeBlocks.contains(x + "," + y + "," + z));
        assertTrue(missed.isEmpty());
    }
}
