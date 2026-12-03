package com.norman.openworldeditor.engine.core.blueprint;

import com.norman.openworldeditor.engine.core.volume.PackedPos;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LitematicaCodecTest {

    @Test
    void roundTripsCrossLongBitPackedPalettesPropertiesAndTileEntities() throws IOException {
        BlockStateId air = BlockStateId.of("minecraft:air");
        // >16 distinct block states forces 5 bits/entry -> crosses 64-bit long boundaries cleanly
        PalettedVolume<BlockStateId, byte[]> vol = PalettedVolume.empty(5, 3, 4, air);
        List<BlockStateId> expectedStates = new ArrayList<>();
        String[] blocks = {
                "minecraft:stone", "minecraft:granite", "minecraft:diorite", "minecraft:andesite",
                "minecraft:oak_planks", "minecraft:spruce_planks", "minecraft:birch_planks",
                "minecraft:bricks", "minecraft:deepslate", "minecraft:tuff", "minecraft:calcite",
                "minecraft:cobblestone", "minecraft:mossy_cobblestone", "minecraft:obsidian",
                "minecraft:copper_block", "minecraft:gold_block", "minecraft:iron_block",
                "minecraft:diamond_block"
        };
        int idx = 0;
        for (int y = 0; y < 3; y++) {
            for (int z = 0; z < 4; z++) {
                for (int x = 0; x < 5; x++) {
                    if ((x + y + z) % 2 == 0) {
                        BlockStateId state = idx == 0
                                ? BlockStateId.of("minecraft:oak_stairs", Map.of("facing", "west", "half", "bottom"))
                                : BlockStateId.of(blocks[idx % blocks.length]);
                        vol.set(x, y, z, state);
                        expectedStates.add(state);
                        idx++;
                    }
                }
            }
        }
        NbtTag.CompoundTag furnaceTag = new NbtTag.CompoundTag();
        furnaceTag.putString("id", "minecraft:furnace");
        furnaceTag.putInt("BurnTime", 200);
        vol.putBlockEntity(4, 2, 2, NbtBinaryIo.writeUncompressed(furnaceTag));

        Blueprint bp = new Blueprint(
                BlueprintMetadata.of("Litematic跨字测试", "LitematicaTester", 5, 3, 4, "26.2"),
                vol,
                List.of());
        byte[] bytes = LitematicaCodec.write(bp);
        assertTrue(NbtBinaryIo.isGzip(bytes));

        Blueprint loaded = LitematicaCodec.read(bytes, "ignored.litematic");
        assertEquals("Litematic跨字测试", loaded.metadata().name());
        assertEquals("LitematicaTester", loaded.metadata().author());
        assertEquals(5, loaded.metadata().sizeX());
        assertEquals(3, loaded.metadata().sizeY());
        assertEquals(4, loaded.metadata().sizeZ());

        for (int y = 0; y < 3; y++) {
            for (int z = 0; z < 4; z++) {
                for (int x = 0; x < 5; x++) {
                    assertEquals(vol.get(x, y, z), loaded.volume().get(x, y, z),
                            "Mismatch at (" + x + "," + y + "," + z + ")");
                }
            }
        }

        byte[] loadedTeBytes = loaded.volume().blockEntities().get(PackedPos.pack(4, 2, 2));
        assertNotNull(loadedTeBytes);
        NbtTag.CompoundTag loadedTe = NbtBinaryIo.readUncompressed(loadedTeBytes);
        assertEquals("minecraft:furnace", loadedTe.getString("id", ""));
        assertEquals(200, loadedTe.getInt("BurnTime", 0));
        assertNull(loadedTe.get("x"));
    }

    @Test
    void unpacksNegativeRegionSizesAndMergesMultipleRegions() throws IOException {
        // Region A at Position(10, 5, 10) with negative Size(-2, 2, -2) -> bounds [9..10, 5..6, 9..10]
        NbtTag.CompoundTag regionA = buildManualRegion(
                10, 5, 10,
                -2, 2, -2,
                List.of("minecraft:air", "minecraft:emerald_block"),
                new int[]{
                        1, 0, 0, 0,
                        0, 0, 0, 1
                },
                List.of());

        // Region B at Position(12, 5, 11) with positive Size(1, 1, 2) -> bounds [12..12, 5..5, 11..12]
        NbtTag.CompoundTag chestTe = new NbtTag.CompoundTag();
        chestTe.putString("id", "minecraft:chest");
        chestTe.putInt("x", 0);
        chestTe.putInt("y", 0);
        chestTe.putInt("z", 1);
        NbtTag.CompoundTag regionB = buildManualRegion(
                12, 5, 11,
                1, 1, 2,
                List.of("minecraft:air", "minecraft:chest"),
                new int[]{0, 1},
                List.of(chestTe));

        NbtTag.CompoundTag regions = new NbtTag.CompoundTag();
        regions.put("WestWing", regionA);
        regions.put("EastWing", regionB);

        NbtTag.CompoundTag meta = new NbtTag.CompoundTag();
        meta.putString("Name", "多区域合并");
        meta.putString("Author", "NTM");

        NbtTag.CompoundTag root = new NbtTag.CompoundTag();
        root.putInt("Version", 6);
        root.put("Metadata", meta);
        root.put("Regions", regions);

        Blueprint merged = LitematicaCodec.read(NbtBinaryIo.writeCompressed(root), "merged.litematic");
        // Global X: 9..12 (4), Y: 5..6 (2), Z: 9..12 (4)
        assertEquals(4, merged.metadata().sizeX());
        assertEquals(2, merged.metadata().sizeY());
        assertEquals(4, merged.metadata().sizeZ());

        assertEquals("minecraft:emerald_block", merged.volume().get(0, 0, 0).id()); // (9,5,9) -> (0,0,0)
        assertEquals("minecraft:emerald_block", merged.volume().get(1, 1, 1).id()); // (10,6,10) -> (1,1,1)
        assertEquals("minecraft:chest", merged.volume().get(3, 0, 3).id());         // (12,5,12) -> (3,0,3)
        assertNotNull(merged.volume().blockEntities().get(PackedPos.pack(3, 0, 3)));
    }

    private static NbtTag.CompoundTag buildManualRegion(
            int px, int py, int pz,
            int sx, int sy, int sz,
            List<String> blockIds,
            int[] linearIndices,
            List<NbtTag.CompoundTag> tileEntities) {
        List<NbtTag.CompoundTag> palette = new ArrayList<>();
        for (String id : blockIds) {
            NbtTag.CompoundTag entry = new NbtTag.CompoundTag();
            entry.putString("Name", id);
            palette.add(entry);
        }
        int bits = LitematicaCodec.bitsPerEntry(palette.size());
        long[] packed = new long[(linearIndices.length * bits + 63) / 64];
        long mask = (1L << bits) - 1L;
        for (int i = 0; i < linearIndices.length; i++) {
            LitematicaCodec.packBits(packed, i, linearIndices[i], bits, mask);
        }

        NbtTag.CompoundTag pos = new NbtTag.CompoundTag();
        pos.putInt("x", px);
        pos.putInt("y", py);
        pos.putInt("z", pz);
        NbtTag.CompoundTag size = new NbtTag.CompoundTag();
        size.putInt("x", sx);
        size.putInt("y", sy);
        size.putInt("z", sz);

        NbtTag.CompoundTag region = new NbtTag.CompoundTag();
        region.put("Position", pos);
        region.put("Size", size);
        region.put("BlockStatePalette", NbtTag.ListTag.ofCompounds(palette));
        region.put("BlockStates", new NbtTag.LongArrayTag(packed));
        region.put("TileEntities", NbtTag.ListTag.ofCompounds(tileEntities));
        return region;
    }
}
