package com.norman.openworldeditor.engine.core.blueprint;

import com.norman.openworldeditor.engine.core.volume.PackedPos;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Pure-Java codec for vanilla Minecraft Structure Block ({@code .nbt}) files.
 */
public final class VanillaStructureCodec {

    public static final int MC_26_2_DATA_VERSION = 4903;
    private static final int MAX_VOLUME = 16_777_216;
    private static final String STRUCTURE_VOID = "minecraft:structure_void";

    private VanillaStructureCodec() {
    }

    /** Parses a vanilla {@code .nbt} structure (GZIP or uncompressed) into a {@link Blueprint}. */
    public static Blueprint read(byte[] rawBytes, String fallbackName) throws IOException {
        Objects.requireNonNull(rawBytes, "rawBytes");
        NbtTag.CompoundTag root = NbtBinaryIo.readAuto(rawBytes);

        int[] size = root.getIntList3("size");
        if (size == null || size[0] <= 0 || size[1] <= 0 || size[2] <= 0) {
            throw new BlueprintFormatException("Vanilla .nbt missing valid 3D 'size' list");
        }
        int sx = size[0];
        int sy = size[1];
        int sz = size[2];
        long total = (long) sx * sy * sz;
        if (total > MAX_VOLUME) {
            throw new BlueprintFormatException("Vanilla .nbt exceeds max volume " + MAX_VOLUME + ": " + total);
        }

        NbtTag.ListTag paletteTag = root.getList("palette");
        if (paletteTag.size() == 0) {
            NbtTag.ListTag multi = root.getList("palettes");
            if (multi.size() > 0 && multi.elements().getFirst() instanceof NbtTag.ListTag firstPalette) {
                paletteTag = firstPalette;
            }
        }
        if (paletteTag.size() == 0) {
            throw new BlueprintFormatException("Vanilla .nbt contains no 'palette' entries");
        }

        List<BlockStateId> palette = new ArrayList<>(paletteTag.size());
        for (NbtTag el : paletteTag.elements()) {
            if (!(el instanceof NbtTag.CompoundTag entry)) {
                throw new BlueprintFormatException("Vanilla .nbt palette entry is not TAG_Compound");
            }
            palette.add(readBlockState(entry));
        }

        BlockStateId air = BlockStateId.of("minecraft:air");
        PalettedVolume<BlockStateId, byte[]> volume = PalettedVolume.empty(sx, sy, sz, air);
        SortedMap<String, String> requiredMods = new TreeMap<>();
        boolean hasBlockEntities = false;

        NbtTag.ListTag blocks = root.getList("blocks");
        for (NbtTag el : blocks.elements()) {
            if (!(el instanceof NbtTag.CompoundTag blockTag)) {
                continue;
            }
            int[] pos = blockTag.getIntList3("pos");
            if (pos == null) {
                continue;
            }
            int x = pos[0];
            int y = pos[1];
            int z = pos[2];
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) {
                continue;
            }
            int stateIdx = blockTag.getInt("state", -1);
            if (stateIdx < 0 || stateIdx >= palette.size()) {
                continue;
            }
            BlockStateId state = palette.get(stateIdx);
            if (state.isAir() || STRUCTURE_VOID.equals(state.id())) {
                continue;
            }
            volume.set(x, y, z, state);
            collectNamespaceMod(state.id(), requiredMods);

            NbtTag.CompoundTag be = blockTag.getCompound("nbt");
            if (be != null) {
                byte[] cleanBe = NbtBinaryIo.writeUncompressed(be.copyWithout("x", "y", "z"));
                volume.putBlockEntity(x, y, z, cleanBe);
                hasBlockEntities = true;
            }
        }

        String name = BlueprintFileFormat.stripKnownExtension(
                fallbackName == null || fallbackName.isBlank() ? "原版结构" : fallbackName);
        if (name.isBlank()) {
            name = "原版结构";
        }
        String author = root.getString("author", "");
        BlueprintMetadata meta = new BlueprintMetadata(
                name,
                author,
                sx,
                sy,
                sz,
                "26.2",
                requiredMods,
                hasBlockEntities ? CopyStrategy.FULL_DATA : CopyStrategy.SMART_COPY,
                List.of(),
                null);
        return new Blueprint(meta, volume, List.of());
    }

    /** Encodes {@code blueprint} into a GZIP-compressed vanilla Minecraft {@code .nbt} structure. */
    public static byte[] write(Blueprint blueprint) throws IOException {
        Objects.requireNonNull(blueprint, "blueprint");
        BlueprintMetadata meta = blueprint.metadata();
        PalettedVolume<BlockStateId, byte[]> volume = blueprint.volume();

        Map<BlockStateId, Integer> paletteIndex = new LinkedHashMap<>();
        List<NbtTag.CompoundTag> paletteEntries = new ArrayList<>();
        List<NbtTag.CompoundTag> blockEntries = new ArrayList<>();
        Map<Long, byte[]> blockEntities = volume.blockEntities();

        int sx = volume.sizeX();
        int sy = volume.sizeY();
        int sz = volume.sizeZ();
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    BlockStateId state = volume.get(x, y, z);
                    if (state == null || state.isAir()) {
                        continue;
                    }
                    int idx = paletteIndex.computeIfAbsent(state, s -> {
                        int next = paletteEntries.size();
                        paletteEntries.add(writeBlockState(s));
                        return next;
                    });
                    NbtTag.CompoundTag blockTag = new NbtTag.CompoundTag();
                    blockTag.put("pos", NbtTag.ListTag.ofInts(x, y, z));
                    blockTag.putInt("state", idx);
                    byte[] rawBe = blockEntities.get(PackedPos.pack(x, y, z));
                    if (rawBe != null && rawBe.length > 0) {
                        NbtTag.CompoundTag beTag = NbtBinaryIo.readUncompressed(rawBe).copyWithout("x", "y", "z");
                        blockTag.put("nbt", beTag);
                    }
                    blockEntries.add(blockTag);
                }
            }
        }

        if (paletteEntries.isEmpty()) {
            paletteEntries.add(writeBlockState(BlockStateId.of("minecraft:air")));
        }

        NbtTag.CompoundTag root = new NbtTag.CompoundTag();
        root.putInt("DataVersion", MC_26_2_DATA_VERSION);
        root.put("size", NbtTag.ListTag.ofInts(meta.sizeX(), meta.sizeY(), meta.sizeZ()));
        if (!meta.author().isEmpty()) {
            root.putString("author", meta.author());
        }
        root.put("palette", NbtTag.ListTag.ofCompounds(paletteEntries));
        root.put("blocks", NbtTag.ListTag.ofCompounds(blockEntries));
        root.put("entities", NbtTag.ListTag.empty());
        return NbtBinaryIo.writeCompressed(root);
    }

    static BlockStateId readBlockState(NbtTag.CompoundTag compound) {
        String id = compound.getString("Name", "minecraft:air");
        if (id.isBlank()) {
            id = "minecraft:air";
        }
        NbtTag.CompoundTag propsTag = compound.getCompound("Properties");
        if (propsTag == null || propsTag.entries().isEmpty()) {
            return BlockStateId.of(id);
        }
        Map<String, String> props = new TreeMap<>();
        for (Map.Entry<String, NbtTag> entry : propsTag.entries().entrySet()) {
            String value = entry.getValue().asPropertyValue();
            if (!entry.getKey().isBlank() && !value.isEmpty()) {
                props.put(entry.getKey(), value);
            }
        }
        return BlockStateId.of(id, props);
    }

    static NbtTag.CompoundTag writeBlockState(BlockStateId state) {
        NbtTag.CompoundTag compound = new NbtTag.CompoundTag();
        compound.putString("Name", state.id());
        if (!state.properties().isEmpty()) {
            NbtTag.CompoundTag props = new NbtTag.CompoundTag();
            for (Map.Entry<String, String> entry : state.properties().entrySet()) {
                props.putString(entry.getKey(), entry.getValue());
            }
            compound.put("Properties", props);
        }
        return compound;
    }

    static void collectNamespaceMod(String blockId, SortedMap<String, String> requiredMods) {
        int colon = blockId.indexOf(':');
        if (colon > 0) {
            String namespace = blockId.substring(0, colon);
            if (!"minecraft".equals(namespace)) {
                requiredMods.putIfAbsent(namespace, "*");
            }
        }
    }
}
