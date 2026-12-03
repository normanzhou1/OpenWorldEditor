package com.norman.openworldeditor.engine.core.blueprint;

import com.norman.openworldeditor.engine.core.volume.PackedPos;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaStructureCodecTest {

    @Test
    void roundTripsPropertiesBlockEntitiesAndStripsWorldCoords() throws IOException {
        BlockStateId air = BlockStateId.of("minecraft:air");
        BlockStateId stairs = BlockStateId.of("minecraft:oak_stairs",
                Map.of("facing", "east", "half", "top", "shape", "straight", "waterlogged", "false"));
        BlockStateId chest = BlockStateId.of("minecraft:chest", Map.of("facing", "north"));
        BlockStateId modded = BlockStateId.of("ntm:machine_press");

        PalettedVolume<BlockStateId, byte[]> vol = PalettedVolume.empty(3, 2, 2, air);
        vol.set(0, 0, 0, stairs);
        vol.set(2, 1, 1, chest);
        vol.set(1, 0, 1, modded);

        NbtTag.CompoundTag chestTag = new NbtTag.CompoundTag();
        chestTag.putString("id", "minecraft:chest");
        chestTag.putInt("x", 999);
        chestTag.putInt("y", 64);
        chestTag.putInt("z", -42);
        chestTag.put("Items", NbtTag.ListTag.empty());
        vol.putBlockEntity(2, 1, 1, NbtBinaryIo.writeUncompressed(chestTag));

        Blueprint source = new Blueprint(
                BlueprintMetadata.of("测试原版结构", "Builder", 3, 2, 2, "26.2"),
                vol,
                List.of());

        byte[] nbtBytes = VanillaStructureCodec.write(source);
        assertTrue(NbtBinaryIo.isGzip(nbtBytes));

        Blueprint loaded = VanillaStructureCodec.read(nbtBytes, "测试原版结构.nbt");
        assertEquals(3, loaded.metadata().sizeX());
        assertEquals(2, loaded.metadata().sizeY());
        assertEquals(2, loaded.metadata().sizeZ());
        assertEquals("Builder", loaded.metadata().author());
        assertEquals("*", loaded.metadata().requiredMods().get("ntm"));
        assertEquals(stairs, loaded.volume().get(0, 0, 0));
        assertEquals(chest, loaded.volume().get(2, 1, 1));
        assertEquals(modded, loaded.volume().get(1, 0, 1));
        assertTrue(loaded.volume().get(1, 1, 0).isAir());

        byte[] loadedBeBytes = loaded.volume().blockEntities().get(PackedPos.pack(2, 1, 1));
        assertNotNull(loadedBeBytes);
        NbtTag.CompoundTag loadedBe = NbtBinaryIo.readUncompressed(loadedBeBytes);
        assertEquals("minecraft:chest", loadedBe.getString("id", ""));
        assertNull(loadedBe.get("x"));
        assertNull(loadedBe.get("y"));
        assertNull(loadedBe.get("z"));
    }

    @Test
    void readsUncompressedMultiPaletteAndMapsStructureVoidToAir() throws IOException {
        NbtTag.CompoundTag voidState = new NbtTag.CompoundTag();
        voidState.putString("Name", "minecraft:structure_void");
        NbtTag.CompoundTag stoneState = new NbtTag.CompoundTag();
        stoneState.putString("Name", "minecraft:stone");

        NbtTag.ListTag palette0 = NbtTag.ListTag.ofCompounds(List.of(voidState, stoneState));
        NbtTag.ListTag palettes = new NbtTag.ListTag(NbtTag.ID_LIST, List.of(palette0));

        NbtTag.CompoundTag b0 = new NbtTag.CompoundTag();
        b0.put("pos", NbtTag.ListTag.ofInts(0, 0, 0));
        b0.putInt("state", 0);
        NbtTag.CompoundTag b1 = new NbtTag.CompoundTag();
        b1.put("pos", NbtTag.ListTag.ofInts(1, 0, 0));
        b1.putInt("state", 1);

        NbtTag.CompoundTag root = new NbtTag.CompoundTag();
        root.put("size", NbtTag.ListTag.ofInts(2, 1, 1));
        root.put("palettes", palettes);
        root.put("blocks", NbtTag.ListTag.ofCompounds(List.of(b0, b1)));

        byte[] uncompressed = NbtBinaryIo.writeUncompressed(root);
        Blueprint bp = VanillaStructureCodec.read(uncompressed, "multi_palette.nbt");
        assertEquals("multi_palette", bp.metadata().name());
        assertTrue(bp.volume().get(0, 0, 0).isAir());
        assertEquals("minecraft:stone", bp.volume().get(1, 0, 0).id());
    }
}
