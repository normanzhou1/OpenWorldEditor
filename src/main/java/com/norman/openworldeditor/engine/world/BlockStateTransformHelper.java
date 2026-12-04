package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import com.norman.openworldeditor.engine.core.blueprint.Blueprint;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintMetadata;
import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.MirrorAxis;
import com.norman.openworldeditor.engine.core.volume.PackedPos;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.core.volume.Rotation90;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Bridges loader-neutral {@link HorizontalTransform} and {@link Blueprint} volumes to live
 * Minecraft 26.2 {@link BlockState} / {@link CompoundTag} instances.
 */
public final class BlockStateTransformHelper {

    private BlockStateTransformHelper() {
    }

    public static Mirror toMcMirror(MirrorAxis axis) {
        if (axis == null) {
            return Mirror.NONE;
        }
        return switch (axis) {
            case NONE -> Mirror.NONE;
            case LEFT_RIGHT -> Mirror.LEFT_RIGHT;
            case FRONT_BACK -> Mirror.FRONT_BACK;
        };
    }

    public static Rotation toMcRotation(Rotation90 rot) {
        if (rot == null) {
            return Rotation.NONE;
        }
        return switch (rot) {
            case NONE -> Rotation.NONE;
            case CLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            case CLOCKWISE_180 -> Rotation.CLOCKWISE_180;
            case COUNTERCLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
        };
    }

    public static BlockState transformState(BlockState state, HorizontalTransform tx) {
        if (state == null || tx == null || tx.isIdentity()) {
            return state;
        }
        BlockState mirrored = state.mirror(toMcMirror(tx.mirror()));
        return mirrored.rotate(toMcRotation(tx.rotation()));
    }

    /**
     * Applies spatial rotation/mirroring, block-state directional remapping, and NBT sanitization
     * without mutating {@code source}.
     */
    public static PalettedVolume<BlockState, CompoundTag> transformVolume(
            PalettedVolume<BlockState, CompoundTag> source,
            HorizontalTransform tx,
            CopyStrategy strategy) {
        return transformVolume(source, tx, strategy, null);
    }

    /**
     * Applies spatial rotation/mirroring, block-state directional remapping, mod compat data
     * transformation, and NBT sanitization without mutating {@code source}.
     */
    public static PalettedVolume<BlockState, CompoundTag> transformVolume(
            PalettedVolume<BlockState, CompoundTag> source,
            HorizontalTransform tx,
            CopyStrategy strategy,
            HolderLookup.Provider registries) {
        HorizontalTransform effective = tx == null ? HorizontalTransform.IDENTITY : tx;
        PalettedVolume<BlockState, CompoundTag> moved = effective.apply(source);
        PalettedVolume<BlockState, CompoundTag> result = PalettedVolume.empty(
                moved.sizeX(), moved.sizeY(), moved.sizeZ(), Blocks.AIR.defaultBlockState());

        int total = moved.volume();
        for (int i = 0; i < total; i++) {
            BlockState state = moved.valueAt(i);
            if (state != null && !state.isAir()) {
                result.setAt(i, transformState(state, effective));
            }
        }
        for (Map.Entry<Long, CompoundTag> entry : moved.blockEntities().entrySet()) {
            long key = entry.getKey();
            int x = PackedPos.unpackX(key);
            int y = PackedPos.unpackY(key);
            int z = PackedPos.unpackZ(key);
            BlockState atPos = result.get(x, y, z);
            CompoundTag rawTag = entry.getValue();
            if (!atPos.isAir() && (atPos.hasBlockEntity() || ModCompatRegistry.hasCompatData(rawTag))) {
                CompoundTag modSanitized = registries != null
                        ? ModCompatRegistry.sanitizeBlockData(rawTag, atPos, registries, strategy)
                        : rawTag;
                CompoundTag clean = NbtSanitizer.sanitize(modSanitized, strategy);
                if (clean != null) {
                    CompoundTag transformedTag = ModCompatRegistry.transformBlockData(clean, atPos, effective);
                    if (transformedTag != null) {
                        result.putBlockEntity(x, y, z, transformedTag);
                    }
                }
            }
        }
        return result;
    }

    /** Converts a live volume into an exchangeable {@code .indbp} {@link Blueprint}. */
    public static Blueprint toBlueprint(
            PalettedVolume<BlockState, CompoundTag> source,
            String name,
            String author,
            CopyStrategy strategy) {
        BlockStateId air = BlockStateId.of("minecraft:air");
        PalettedVolume<BlockStateId, byte[]> encoded = PalettedVolume.empty(
                source.sizeX(), source.sizeY(), source.sizeZ(), air);
        int total = source.volume();
        for (int i = 0; i < total; i++) {
            BlockState s = source.valueAt(i);
            if (s != null && !s.isAir()) {
                encoded.setAt(i, BlockStateCodecHelper.toBlockStateId(s));
            }
        }
        for (Map.Entry<Long, CompoundTag> entry : source.blockEntities().entrySet()) {
            CompoundTag sanitized = NbtSanitizer.sanitize(entry.getValue(), strategy);
            if (sanitized != null) {
                long key = entry.getKey();
                encoded.putBlockEntity(
                        PackedPos.unpackX(key),
                        PackedPos.unpackY(key),
                        PackedPos.unpackZ(key),
                        NbtSanitizer.encodeTag(sanitized));
            }
        }
        String safeName = (name == null || name.isBlank()) ? "选区蓝图" : name;
        BlueprintMetadata metadata = new BlueprintMetadata(
                safeName,
                author == null ? "" : author,
                source.sizeX(),
                source.sizeY(),
                source.sizeZ(),
                "26.2",
                Collections.emptySortedMap(),
                strategy,
                List.of(),
                null);
        return new Blueprint(metadata, encoded, List.of());
    }

    /** Decodes a {@link Blueprint} back into live {@link BlockState} / {@link CompoundTag} voxels. */
    public static PalettedVolume<BlockState, CompoundTag> fromBlueprint(Blueprint blueprint) {
        PalettedVolume<BlockStateId, byte[]> src = blueprint.volume();
        PalettedVolume<BlockState, CompoundTag> out = PalettedVolume.empty(
                src.sizeX(), src.sizeY(), src.sizeZ(), Blocks.AIR.defaultBlockState());
        int total = src.volume();
        for (int i = 0; i < total; i++) {
            BlockStateId id = src.valueAt(i);
            if (id != null && !id.isAir()) {
                int idx = i;
                BlockStateCodecHelper.fromBlockStateId(id).ifPresent(state -> out.setAt(idx, state));
            }
        }
        for (Map.Entry<Long, byte[]> entry : src.blockEntities().entrySet()) {
            long key = entry.getKey();
            int x = PackedPos.unpackX(key);
            int y = PackedPos.unpackY(key);
            int z = PackedPos.unpackZ(key);
            BlockState state = out.get(x, y, z);
            CompoundTag tag = NbtSanitizer.decodeTag(entry.getValue());
            if (tag != null && !state.isAir()
                    && (state.hasBlockEntity() || ModCompatRegistry.hasCompatData(tag))) {
                out.putBlockEntity(x, y, z, tag);
            }
        }
        return out;
    }

    /** Counts non-air blocks in {@code blueprint} whose registry ID is not present locally. */
    public static int countUnknownBlocks(Blueprint blueprint) {
        if (blueprint == null) {
            return 0;
        }
        PalettedVolume<BlockStateId, byte[]> src = blueprint.volume();
        int missing = 0;
        int total = src.volume();
        for (int i = 0; i < total; i++) {
            BlockStateId id = src.valueAt(i);
            if (id != null && !id.isAir() && BlockStateCodecHelper.fromBlockStateId(id).isEmpty()) {
                missing++;
            }
        }
        return missing;
    }
}
