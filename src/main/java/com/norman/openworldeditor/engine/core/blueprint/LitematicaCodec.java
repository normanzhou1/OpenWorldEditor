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
 * Pure-Java codec for Litematica ({@code .litematic}) schematic files (versions 4–7), supporting
 * multi-region schematics, negative region sizes, tile entities, and exact {@code LitematicaBitArray}
 * cross-word bit packing.
 */
public final class LitematicaCodec {

    public static final int FORMAT_VERSION = 6;
    public static final int FORMAT_SUBVERSION = 1;
    private static final int MAX_VOLUME = 16_777_216;

    private record ParsedRegion(
            int minX,
            int minY,
            int minZ,
            int sizeX,
            int sizeY,
            int sizeZ,
            List<BlockStateId> palette,
            long[] blockStates,
            NbtTag.ListTag tileEntities) {
    }

    private LitematicaCodec() {
    }

    /** Parses a GZIP-compressed or uncompressed {@code .litematic} file into a {@link Blueprint}. */
    public static Blueprint read(byte[] rawBytes, String fallbackName) throws IOException {
        Objects.requireNonNull(rawBytes, "rawBytes");
        NbtTag.CompoundTag root = NbtBinaryIo.readAuto(rawBytes);

        int version = root.getInt("Version", 0);
        if (version < 4) {
            throw new BlueprintFormatException("Unsupported .litematic Version: " + version);
        }
        NbtTag.CompoundTag regionsTag = root.getCompound("Regions");
        if (regionsTag == null || regionsTag.entries().isEmpty()) {
            throw new BlueprintFormatException(".litematic contains no Regions");
        }

        List<ParsedRegion> regions = new ArrayList<>();
        int gMinX = Integer.MAX_VALUE;
        int gMinY = Integer.MAX_VALUE;
        int gMinZ = Integer.MAX_VALUE;
        int gMaxX = Integer.MIN_VALUE;
        int gMaxY = Integer.MIN_VALUE;
        int gMaxZ = Integer.MIN_VALUE;

        for (Map.Entry<String, NbtTag> entry : regionsTag.entries().entrySet()) {
            if (!(entry.getValue() instanceof NbtTag.CompoundTag regionTag)) {
                continue;
            }
            ParsedRegion region = parseRegion(entry.getKey(), regionTag);
            regions.add(region);
            gMinX = Math.min(gMinX, region.minX());
            gMinY = Math.min(gMinY, region.minY());
            gMinZ = Math.min(gMinZ, region.minZ());
            gMaxX = Math.max(gMaxX, region.minX() + region.sizeX() - 1);
            gMaxY = Math.max(gMaxY, region.minY() + region.sizeY() - 1);
            gMaxZ = Math.max(gMaxZ, region.minZ() + region.sizeZ() - 1);
        }
        if (regions.isEmpty()) {
            throw new BlueprintFormatException(".litematic contains no valid region compounds");
        }

        int gSizeX = gMaxX - gMinX + 1;
        int gSizeY = gMaxY - gMinY + 1;
        int gSizeZ = gMaxZ - gMinZ + 1;
        long globalVol = (long) gSizeX * gSizeY * gSizeZ;
        if (gSizeX <= 0 || gSizeY <= 0 || gSizeZ <= 0 || globalVol > MAX_VOLUME) {
            throw new BlueprintFormatException(".litematic global dimensions out of bounds: "
                    + gSizeX + "x" + gSizeY + "x" + gSizeZ);
        }

        BlockStateId air = BlockStateId.of("minecraft:air");
        PalettedVolume<BlockStateId, byte[]> volume = PalettedVolume.empty(gSizeX, gSizeY, gSizeZ, air);
        SortedMap<String, String> requiredMods = new TreeMap<>();
        boolean hasBlockEntities = false;

        for (ParsedRegion region : regions) {
            int bits = bitsPerEntry(region.palette().size());
            long cellCount = (long) region.sizeX() * region.sizeY() * region.sizeZ();
            long requiredLongs = (cellCount * bits + 63L) / 64L;
            if (region.blockStates().length < requiredLongs) {
                throw new BlueprintFormatException(".litematic BlockStates array too short: expected >= "
                        + requiredLongs + ", got " + region.blockStates().length);
            }

            long mask = (1L << bits) - 1L;
            for (int ly = 0; ly < region.sizeY(); ly++) {
                for (int lz = 0; lz < region.sizeZ(); lz++) {
                    for (int lx = 0; lx < region.sizeX(); lx++) {
                        long idx = ((long) ly * region.sizeZ() + lz) * region.sizeX() + lx;
                        int pIdx = unpackBits(region.blockStates(), idx, bits, mask);
                        if (pIdx < 0 || pIdx >= region.palette().size()) {
                            continue;
                        }
                        BlockStateId state = region.palette().get(pIdx);
                        if (state.isAir()) {
                            continue;
                        }
                        int gx = (region.minX() + lx) - gMinX;
                        int gy = (region.minY() + ly) - gMinY;
                        int gz = (region.minZ() + lz) - gMinZ;
                        volume.set(gx, gy, gz, state);
                        VanillaStructureCodec.collectNamespaceMod(state.id(), requiredMods);
                    }
                }
            }

            for (NbtTag teEl : region.tileEntities().elements()) {
                if (!(teEl instanceof NbtTag.CompoundTag te)) {
                    continue;
                }
                int lx = te.getInt("x", Integer.MIN_VALUE);
                int ly = te.getInt("y", Integer.MIN_VALUE);
                int lz = te.getInt("z", Integer.MIN_VALUE);
                if (lx < 0 || ly < 0 || lz < 0
                        || lx >= region.sizeX() || ly >= region.sizeY() || lz >= region.sizeZ()) {
                    continue;
                }
                int gx = (region.minX() + lx) - gMinX;
                int gy = (region.minY() + ly) - gMinY;
                int gz = (region.minZ() + lz) - gMinZ;
                if (!volume.get(gx, gy, gz).isAir()) {
                    byte[] cleanBe = NbtBinaryIo.writeUncompressed(te.copyWithout("x", "y", "z"));
                    volume.putBlockEntity(gx, gy, gz, cleanBe);
                    hasBlockEntities = true;
                }
            }
        }

        NbtTag.CompoundTag metaTag = root.getCompound("Metadata");
        String fallbackClean = BlueprintFileFormat.stripKnownExtension(
                fallbackName == null || fallbackName.isBlank() ? "Litematica蓝图" : fallbackName);
        String name = metaTag != null ? metaTag.getString("Name", fallbackClean) : fallbackClean;
        if (name.isBlank()) {
            name = fallbackClean.isBlank() ? "Litematica蓝图" : fallbackClean;
        }
        String author = metaTag != null ? metaTag.getString("Author", "") : "";
        BlueprintMetadata metadata = new BlueprintMetadata(
                name,
                author,
                gSizeX,
                gSizeY,
                gSizeZ,
                "26.2",
                requiredMods,
                hasBlockEntities ? CopyStrategy.FULL_DATA : CopyStrategy.SMART_COPY,
                List.of(),
                null);
        return new Blueprint(metadata, volume, List.of());
    }

    /** Encodes {@code blueprint} into a GZIP-compressed {@code .litematic} (Version 6) schematic. */
    public static byte[] write(Blueprint blueprint) throws IOException {
        Objects.requireNonNull(blueprint, "blueprint");
        BlueprintMetadata meta = blueprint.metadata();
        PalettedVolume<BlockStateId, byte[]> volume = blueprint.volume();

        int sx = volume.sizeX();
        int sy = volume.sizeY();
        int sz = volume.sizeZ();

        List<NbtTag.CompoundTag> paletteTags = new ArrayList<>();
        Map<BlockStateId, Integer> paletteIndex = new LinkedHashMap<>();
        BlockStateId air = BlockStateId.of("minecraft:air");
        paletteIndex.put(air, 0);
        paletteTags.add(VanillaStructureCodec.writeBlockState(air));

        int totalBlocks = 0;
        long totalCells = (long) sx * sy * sz;
        int[] indices = new int[(int) totalCells];
        int cursor = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    BlockStateId state = volume.get(x, y, z);
                    if (state == null || state.isAir()) {
                        indices[cursor++] = 0;
                    } else {
                        totalBlocks++;
                        int idx = paletteIndex.computeIfAbsent(state, s -> {
                            int next = paletteTags.size();
                            paletteTags.add(VanillaStructureCodec.writeBlockState(s));
                            return next;
                        });
                        indices[cursor++] = idx;
                    }
                }
            }
        }

        int bits = bitsPerEntry(paletteTags.size());
        long[] packedStates = new long[(int) ((totalCells * bits + 63L) / 64L)];
        long mask = (1L << bits) - 1L;
        for (int i = 0; i < indices.length; i++) {
            packBits(packedStates, i, indices[i], bits, mask);
        }

        List<NbtTag.CompoundTag> tileEntities = new ArrayList<>();
        for (Map.Entry<Long, byte[]> entry : volume.blockEntities().entrySet()) {
            byte[] rawBe = entry.getValue();
            if (rawBe == null || rawBe.length == 0) {
                continue;
            }
            long key = entry.getKey();
            int x = PackedPos.unpackX(key);
            int y = PackedPos.unpackY(key);
            int z = PackedPos.unpackZ(key);
            NbtTag.CompoundTag teTag = NbtBinaryIo.readUncompressed(rawBe).copyWithout("x", "y", "z");
            teTag.putInt("x", x);
            teTag.putInt("y", y);
            teTag.putInt("z", z);
            tileEntities.add(teTag);
        }

        NbtTag.CompoundTag region = new NbtTag.CompoundTag();
        region.put("Position", xyzCompound(0, 0, 0));
        region.put("Size", xyzCompound(sx, sy, sz));
        region.put("BlockStatePalette", NbtTag.ListTag.ofCompounds(paletteTags));
        region.put("BlockStates", new NbtTag.LongArrayTag(packedStates));
        region.put("TileEntities", NbtTag.ListTag.ofCompounds(tileEntities));
        region.put("Entities", NbtTag.ListTag.empty());
        region.put("PendingBlockTicks", NbtTag.ListTag.empty());
        region.put("PendingFluidTicks", NbtTag.ListTag.empty());

        NbtTag.CompoundTag regions = new NbtTag.CompoundTag();
        String regionKey = meta.name().isBlank() ? "Main" : meta.name();
        regions.put(regionKey, region);

        long now = System.currentTimeMillis();
        NbtTag.CompoundTag metadataTag = new NbtTag.CompoundTag();
        metadataTag.putString("Name", meta.name());
        metadataTag.putString("Author", meta.author());
        metadataTag.putString("Description", "Exported by OpenWorldEditor");
        metadataTag.putInt("RegionCount", 1);
        metadataTag.putLong("TimeCreated", now);
        metadataTag.putLong("TimeModified", now);
        metadataTag.putInt("TotalBlocks", totalBlocks);
        metadataTag.putInt("TotalVolume", (int) Math.min(Integer.MAX_VALUE, totalCells));
        metadataTag.put("EnclosingSize", xyzCompound(sx, sy, sz));

        NbtTag.CompoundTag root = new NbtTag.CompoundTag();
        root.putInt("Version", FORMAT_VERSION);
        root.putInt("SubVersion", FORMAT_SUBVERSION);
        root.putInt("MinecraftDataVersion", VanillaStructureCodec.MC_26_2_DATA_VERSION);
        root.put("Metadata", metadataTag);
        root.put("Regions", regions);
        return NbtBinaryIo.writeCompressed(root);
    }

    private static ParsedRegion parseRegion(String regionName, NbtTag.CompoundTag regionTag)
            throws IOException {
        NbtTag.CompoundTag posTag = regionTag.getCompound("Position");
        int px = posTag != null ? posTag.getInt("x", 0) : 0;
        int py = posTag != null ? posTag.getInt("y", 0) : 0;
        int pz = posTag != null ? posTag.getInt("z", 0) : 0;

        NbtTag.CompoundTag sizeTag = regionTag.getCompound("Size");
        if (sizeTag == null) {
            throw new BlueprintFormatException("Region '" + regionName + "' missing Size compound");
        }
        int sx = sizeTag.getInt("x", 0);
        int sy = sizeTag.getInt("y", 0);
        int sz = sizeTag.getInt("z", 0);
        int absX = Math.abs(sx);
        int absY = Math.abs(sy);
        int absZ = Math.abs(sz);
        if (absX <= 0 || absY <= 0 || absZ <= 0) {
            throw new BlueprintFormatException("Region '" + regionName + "' has zero extent");
        }

        // Litematica negative region size spans [pos + size + 1 .. pos].
        int minX = sx >= 0 ? px : px + sx + 1;
        int minY = sy >= 0 ? py : py + sy + 1;
        int minZ = sz >= 0 ? pz : pz + sz + 1;

        NbtTag.ListTag paletteList = regionTag.getList("BlockStatePalette");
        if (paletteList.size() == 0) {
            throw new BlueprintFormatException("Region '" + regionName + "' has empty BlockStatePalette");
        }
        List<BlockStateId> palette = new ArrayList<>(paletteList.size());
        for (NbtTag el : paletteList.elements()) {
            if (!(el instanceof NbtTag.CompoundTag c)) {
                throw new BlueprintFormatException("Invalid palette entry in region '" + regionName + "'");
            }
            palette.add(VanillaStructureCodec.readBlockState(c));
        }

        long[] states = regionTag.getLongArray("BlockStates");
        if (states == null) {
            throw new BlueprintFormatException("Region '" + regionName + "' missing BlockStates array");
        }
        return new ParsedRegion(
                minX, minY, minZ, absX, absY, absZ,
                palette, states, regionTag.getList("TileEntities"));
    }

    static int bitsPerEntry(int paletteSize) {
        return Math.max(2, 32 - Integer.numberOfLeadingZeros(Math.max(1, paletteSize - 1)));
    }

    static int unpackBits(long[] data, long index, int bits, long mask) {
        long bitOffset = index * bits;
        int startLong = (int) (bitOffset >>> 6);
        int startBit = (int) (bitOffset & 63L);
        int endBit = startBit + bits;
        if (endBit <= 64) {
            return (int) ((data[startLong] >>> startBit) & mask);
        }
        long low = data[startLong] >>> startBit;
        long high = data[startLong + 1] << (64 - startBit);
        return (int) ((low | high) & mask);
    }

    static void packBits(long[] data, long index, int value, int bits, long mask) {
        long bitOffset = index * bits;
        int startLong = (int) (bitOffset >>> 6);
        int startBit = (int) (bitOffset & 63L);
        long v = value & mask;
        data[startLong] = (data[startLong] & ~(mask << startBit)) | (v << startBit);
        int endBit = startBit + bits;
        if (endBit > 64) {
            int spill = endBit - 64;
            long spillMask = (1L << spill) - 1L;
            data[startLong + 1] = (data[startLong + 1] & ~spillMask) | (v >>> (64 - startBit));
        }
    }

    private static NbtTag.CompoundTag xyzCompound(int x, int y, int z) {
        NbtTag.CompoundTag c = new NbtTag.CompoundTag();
        c.putInt("x", x);
        c.putInt("y", y);
        c.putInt("z", z);
        return c;
    }
}
