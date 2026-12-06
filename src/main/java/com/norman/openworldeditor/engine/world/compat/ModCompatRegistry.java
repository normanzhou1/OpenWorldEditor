package com.norman.openworldeditor.engine.world.compat;

import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.world.NbtSanitizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Central registry routing block capture, sanitization, transform, validation, and Phase B
 * publication across active {@link ModCompatBridge} instances, falling back to vanilla BE NBT
 * handling for unmanaged blocks.
 */
public final class ModCompatRegistry {

    private static final CopyOnWriteArrayList<ModCompatBridge> BRIDGES =
            new CopyOnWriteArrayList<>(List.of(NtmNextCompatBridge.INSTANCE));

    private ModCompatRegistry() {
    }

    public static void register(ModCompatBridge bridge) {
        if (bridge != null && !BRIDGES.contains(bridge)) {
            BRIDGES.add(bridge);
        }
    }

    public static void unregister(ModCompatBridge bridge) {
        if (bridge != null) {
            BRIDGES.remove(bridge);
        }
    }

    public static boolean owns(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable() && bridge.owns(state)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isRelevant(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable() && bridge.isRelevant(state)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasCompatData(CompoundTag tag) {
        if (tag == null) {
            return false;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.hasCompatData(tag)) {
                return true;
            }
        }
        return false;
    }

    public static CompoundTag captureBlockData(
            ServerLevel level,
            BlockPos pos,
            BlockState state,
            LevelChunk chunk,
            HolderLookup.Provider registries,
            CopyStrategy strategy) {
        if (state == null || state.isAir()) {
            return null;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable() && bridge.owns(state)) {
                return bridge.captureBlockData(level, pos, state, chunk, registries, strategy);
            }
        }
        if (state.hasBlockEntity() && chunk != null) {
            BlockEntity be = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
            if (be != null) {
                return NbtSanitizer.sanitize(be.saveWithFullMetadata(registries), strategy);
            }
        }
        return null;
    }

    public static CompoundTag sanitizeBlockData(
            CompoundTag tag,
            BlockState state,
            HolderLookup.Provider registries,
            CopyStrategy strategy) {
        if (tag == null) {
            return null;
        }
        CompoundTag current = tag;
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable() && (bridge.owns(state) || bridge.hasCompatData(current))) {
                current = bridge.sanitizeBlockData(current, state, registries, strategy);
            }
        }
        return current;
    }

    public static CompoundTag transformBlockData(
            CompoundTag tag,
            BlockState state,
            HorizontalTransform tx) {
        if (tag == null) {
            return null;
        }
        CompoundTag current = tag;
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable() && (bridge.owns(state) || bridge.hasCompatData(current))) {
                current = bridge.transformBlockData(current, state, tx);
            }
        }
        return current;
    }

    public static Optional<String> validateFillTarget(BlockState targetState, BlockBox box) {
        if (targetState == null) {
            return Optional.empty();
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                Optional<String> refusal = bridge.validateFillTarget(targetState, box);
                if (refusal.isPresent()) {
                    return refusal;
                }
            }
        }
        return Optional.empty();
    }

    public static CompoundTag captureClientFillData(Level level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir()) {
            return null;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                CompoundTag captured = bridge.captureClientFillData(level, pos, state);
                if (captured != null) {
                    return captured;
                }
            }
        }
        return null;
    }

    public static BlockState resolvePalettePick(Level level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir()) {
            return state;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                BlockState resolved = bridge.resolvePalettePick(level, pos, state);
                if (resolved != null && !resolved.equals(state)) {
                    return resolved;
                }
            }
        }
        return state;
    }

    public static PalettedVolume<BlockState, CompoundTag> synthesizePlacementVolume(BlockState state) {
        if (state == null || state.isAir()) {
            return null;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                PalettedVolume<BlockState, CompoundTag> volume = bridge.synthesizePlacementVolume(state);
                if (volume != null) {
                    return volume;
                }
            }
        }
        return null;
    }

    /**
     * Resolves all world positions belonging to the same logical structure as {@code (pos, state)}
     * (NTM multiblocks, vanilla beds, doors/double plants), or {@code List.of(pos)} for single
     * blocks.
     */
    public static List<BlockPos> resolveWholeStructurePositions(Level level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir()) {
            return List.of();
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                List<BlockPos> footprint = bridge.resolveMultiblockFootprint(level, pos, state);
                if (footprint != null && !footprint.isEmpty()) {
                    return footprint;
                }
            }
        }
        if (state.getBlock() instanceof BedBlock) {
            BlockPos other = pos.relative(BedBlock.getConnectedDirection(state));
            BlockState otherState = level.getBlockState(other);
            if (otherState.is(state.getBlock())) {
                Set<BlockPos> pair = new LinkedHashSet<>(2);
                pair.add(pos.immutable());
                pair.add(other.immutable());
                return List.copyOf(pair);
            }
        }
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            DoubleBlockHalf half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
            BlockPos other = half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            BlockState otherState = level.getBlockState(other);
            if (otherState.is(state.getBlock())
                    && otherState.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                    && otherState.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) != half) {
                Set<BlockPos> pair = new LinkedHashSet<>(2);
                pair.add(pos.immutable());
                pair.add(other.immutable());
                return List.copyOf(pair);
            }
        }
        return List.of(pos.immutable());
    }

    public static Component formatPaletteLabel(BlockState state, CompoundTag compatTag) {
        if (state == null) {
            return Component.empty();
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                Component formatted = bridge.formatPaletteLabel(state, compatTag);
                if (formatted != null) {
                    return formatted;
                }
            }
        }
        return state.getBlock().getName();
    }

    public static ItemStack formatPaletteIcon(BlockState state, CompoundTag compatTag) {
        if (state == null || state.isAir()) {
            return ItemStack.EMPTY;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                ItemStack icon = bridge.formatPaletteIcon(state, compatTag);
                if (icon != null && !icon.isEmpty()) {
                    return icon;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    public static CompoundTag sanitizeFillCompatTag(BlockState targetState, CompoundTag rawCompatTag) {
        if (targetState == null || targetState.isAir()) {
            return null;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable() && bridge.owns(targetState)) {
                return bridge.sanitizeFillCompatTag(targetState, rawCompatTag);
            }
        }
        return null;
    }

    public static void publishChanges(ServerLevel level, Collection<ModCompatBridge.CellChange> changes) {
        if (level == null || changes == null || changes.isEmpty()) {
            return;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                bridge.publishChanges(level, changes);
            }
        }
    }

    public static BlockPos resolveCorePos(Level level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir()) {
            return pos;
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                BlockPos core = bridge.resolveCorePos(level, pos, state);
                if (core != null && !core.equals(pos)) {
                    return core;
                }
            }
        }
        return pos;
    }

    public static Optional<MachineTelemetry> inspectMachine(ServerLevel level, BlockPos pos, BlockState state) {
        if (level == null || pos == null || state == null || state.isAir()) {
            return Optional.empty();
        }
        for (ModCompatBridge bridge : BRIDGES) {
            if (bridge.isAvailable()) {
                Optional<MachineTelemetry> telemetry = bridge.inspectMachine(level, pos, state);
                if (telemetry.isPresent()) {
                    return telemetry;
                }
            }
        }
        return Optional.empty();
    }
}
