package com.norman.openworldeditor.engine.core.blueprint;

import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintStorageTest {

    @TempDir
    Path tempDir;

    @Test
    void saveListAndLoadRoundTripPreservesUnicodeNameAndBlocks() throws IOException {
        BlockStateId air = BlockStateId.of("minecraft:air");
        BlockStateId iron = BlockStateId.of("minecraft:iron_block");
        PalettedVolume<BlockStateId, byte[]> vol = PalettedVolume.empty(2, 2, 2, air);
        vol.set(0, 0, 0, iron);
        vol.set(1, 1, 1, iron);
        Blueprint bp = new Blueprint(
                BlueprintMetadata.of("锅炉房:1号?", "Tester", 2, 2, 2, "26.2"),
                vol,
                List.of());

        Path saved = BlueprintStorage.save(tempDir, bp);
        assertTrue(Files.exists(saved));
        assertEquals("锅炉房_1号_.indbp", saved.getFileName().toString());

        List<BlueprintStorage.SavedEntry> entries = BlueprintStorage.list(tempDir);
        assertEquals(1, entries.size());
        assertEquals(2, entries.getFirst().metadata().sizeX());

        Blueprint loaded = BlueprintStorage.load(saved);
        assertEquals(iron, loaded.volume().get(1, 1, 1));
    }

    @Test
    void savesListsAndLoadsIndbpLitematicAndVanillaNbtAcrossRoots() throws IOException {
        BlockStateId air = BlockStateId.of("minecraft:air");
        BlockStateId gold = BlockStateId.of("minecraft:gold_block");
        PalettedVolume<BlockStateId, byte[]> vol = PalettedVolume.empty(2, 1, 2, air);
        vol.set(0, 0, 0, gold);
        vol.set(1, 0, 1, gold);

        Path dirA = tempDir.resolve("blueprints");
        Path dirB = tempDir.resolve("schematics").resolve("nested");

        Path pIndbp = BlueprintStorage.save(dirA, new Blueprint(
                BlueprintMetadata.of("本地工程", "N", 2, 1, 2, "26.2"), vol, List.of()), BlueprintFileFormat.INDBP);
        Path pLite = BlueprintStorage.save(dirB, new Blueprint(
                BlueprintMetadata.of("投影导出", "N", 2, 1, 2, "26.2"), vol, List.of()), BlueprintFileFormat.LITEMATIC);
        Path pNbt = BlueprintStorage.save(dirA, new Blueprint(
                BlueprintMetadata.of("原版结构", "N", 2, 1, 2, "26.2"), vol, List.of()), BlueprintFileFormat.VANILLA_NBT);

        assertEquals("本地工程.indbp", pIndbp.getFileName().toString());
        assertEquals("投影导出.litematic", pLite.getFileName().toString());
        assertEquals("原版结构.nbt", pNbt.getFileName().toString());

        List<BlueprintStorage.SavedEntry> entries = BlueprintStorage.listRoots(List.of(
                new BlueprintStorage.SourceRoot(dirA, "蓝图库", 1),
                new BlueprintStorage.SourceRoot(tempDir.resolve("schematics"), "schematics", 3)));
        assertEquals(3, entries.size());
        assertEquals(gold, BlueprintStorage.load(pLite).volume().get(1, 0, 1));
        assertEquals(gold, BlueprintStorage.load(pNbt).volume().get(0, 0, 0));
    }

    @Test
    void rejectsTraversalAndBlankNames() {
        assertThrows(IllegalArgumentException.class, () -> BlueprintStorage.sanitizeName(".."));
        assertThrows(IllegalArgumentException.class, () -> BlueprintStorage.sanitizeName("   "));
        assertThrows(IllegalArgumentException.class, () -> BlueprintStorage.sanitizeName("..."));
    }
}
