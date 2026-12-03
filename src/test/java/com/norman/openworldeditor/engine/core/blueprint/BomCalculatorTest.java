package com.norman.openworldeditor.engine.core.blueprint;

import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BomCalculatorTest {

    @Test
    void aggregatesSameBlockIdsIgnoresPropertiesAndAir() {
        BlockStateId air = BlockStateId.of("minecraft:air");
        BlockStateId stairNorth = BlockStateId.of("minecraft:oak_stairs", Map.of("facing", "north"));
        BlockStateId stairEast = BlockStateId.of("minecraft:oak_stairs", Map.of("facing", "east"));
        BlockStateId stone = BlockStateId.of("minecraft:stone");

        PalettedVolume<BlockStateId, byte[]> vol = PalettedVolume.empty(3, 1, 2, air);
        vol.set(0, 0, 0, stairNorth);
        vol.set(1, 0, 0, stairEast);
        vol.set(2, 0, 0, stairEast);
        vol.set(0, 0, 1, stone);
        vol.set(1, 0, 1, stone);

        BomCalculator.Bom bom = BomCalculator.compute(vol);
        assertEquals(5, bom.totalNonAirBlocks());
        assertEquals(List.of(
                new BomCalculator.Entry("minecraft:oak_stairs", 3),
                new BomCalculator.Entry("minecraft:stone", 2)),
                bom.entries());
    }
}
