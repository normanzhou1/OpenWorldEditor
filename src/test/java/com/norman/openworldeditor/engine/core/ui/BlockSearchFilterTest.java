package com.norman.openworldeditor.engine.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockSearchFilterTest {

    @Test
    void matchesEmptyMultiTokenAndModNamespace() {
        assertTrue(BlockSearchFilter.matches("", "石砖", "minecraft:stone_bricks", "minecraft"));
        assertTrue(BlockSearchFilter.matches("  ", "石砖", "minecraft:stone_bricks", "minecraft"));
        assertTrue(BlockSearchFilter.matches("石砖", "石砖", "minecraft:stone_bricks", "minecraft"));
        assertTrue(BlockSearchFilter.matches("stone bricks", "石砖", "minecraft:stone_bricks", "minecraft"));
        assertTrue(BlockSearchFilter.matches("@hbm 压缩机", "压缩机", "hbm:machine_compressor", "hbm"));
        assertFalse(BlockSearchFilter.matches("@minecraft 压缩机", "压缩机", "hbm:machine_compressor", "hbm"));
        assertFalse(BlockSearchFilter.matches("stone wood", "石砖", "minecraft:stone_bricks", "minecraft"));
    }
}
