package com.norman.openworldeditor.engine.world.compat;

import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Pluggable runtime compatibility bridge for external mods whose blocks maintain auxiliary world
 * indices, graph networks, or multi-block structures outside vanilla {@code BlockEntity} NBT.
 */
public interface ModCompatBridge {

    /** Recorded world mutation for one cell inside a single 2PC transaction. */
    record CellChange(
            BlockPos pos,
            BlockState oldState,
            BlockState newState,
            CompoundTag placedTag) {
    }

    /** Stable identifier for diagnostics (e.g. {@code "hbm"}). */
    String id();

    /** True if the target mod and its bulk integration entry points are loaded at runtime. */
    boolean isAvailable();

    /** True if this bridge manages specialized placement/teardown semantics for {@code state}. */
    boolean owns(BlockState state);

    /** True if {@code state} participates in this mod's network/multiblock/auxiliary graphs. */
    boolean isRelevant(BlockState state);

    /**
     * True if {@code tag} contains compat metadata handled by this bridge. Implementations may
     * return {@code true} even when {@link #isAvailable()} is {@code false} so blueprint codecs
     * can preserve foreign metadata cleanly.
     */
    boolean hasCompatData(CompoundTag tag);

    /** Captures block-entity and auxiliary mod data for {@code pos}, or {@code null} if none. */
    CompoundTag captureBlockData(
            ServerLevel level,
            BlockPos pos,
            BlockState state,
            LevelChunk chunk,
            HolderLookup.Provider registries,
            CopyStrategy strategy);

    /** Applies mod-specific {@link CopyStrategy} sanitization (e.g. clearing internal buffers). */
    default CompoundTag sanitizeBlockData(
            CompoundTag tag,
            BlockState state,
            HolderLookup.Provider registries,
            CopyStrategy strategy) {
        return tag;
    }

    /** Transforms relative compat offsets/facings/links inside {@code tag} under {@code tx}. */
    default CompoundTag transformBlockData(
            CompoundTag tag,
            BlockState state,
            HorizontalTransform tx) {
        return tag;
    }

    /** Optional refusal message if {@code targetState} cannot be safely bulk-filled in {@code box}. */
    default Optional<String> validateFillTarget(BlockState targetState, BlockBox box) {
        return Optional.empty();
    }

    /** Captures lightweight client-side compat metadata when the eyedropper samples {@code pos}. */
    default CompoundTag captureClientFillData(Level level, BlockPos pos, BlockState state) {
        return null;
    }

    /**
     * Resolves a picked world block (such as a multiblock dummy or folded cell) to a clean
     * placeable core {@link BlockState}, or returns {@code state} unchanged.
     */
    default BlockState resolvePalettePick(Level level, BlockPos pos, BlockState state) {
        return state;
    }

    /**
     * Synthesizes a tight-fitting placement blueprint volume for single-item multiblock machines
     * (e.g. NTM machines and RBMK columns), or returns {@code null} for ordinary 1×1×1 blocks.
     */
    default PalettedVolume<BlockState, CompoundTag> synthesizePlacementVolume(BlockState state) {
        return null;
    }

    /** Optional formatted palette display label combining {@code state} and {@code compatTag}. */
    default Component formatPaletteLabel(BlockState state, CompoundTag compatTag) {
        return null;
    }

    /** Optional formatted palette icon stack combining {@code state} and {@code compatTag}. */
    default ItemStack formatPaletteIcon(BlockState state, CompoundTag compatTag) {
        return ItemStack.EMPTY;
    }

    /** Sanitizes/rebuilds server-side fill compat data for {@code targetState} from client bytes. */
    default CompoundTag sanitizeFillCompatTag(BlockState targetState, CompoundTag rawCompatTag) {
        return null;
    }

    /**
     * Resolves all loaded world positions belonging to the same multiblock structure as
     * {@code (pos, state)} (including the core and all dummy/folded cells), or an empty list
     * if {@code state} is not a multiblock managed by this bridge.
     */
    default List<BlockPos> resolveMultiblockFootprint(Level level, BlockPos pos, BlockState state) {
        return List.of();
    }

    /** Resolves a multiblock dummy/folded cell to its core position, or returns {@code pos}. */
    default BlockPos resolveCorePos(Level level, BlockPos pos, BlockState state) {
        return pos;
    }

    /** Collects read-only telemetry for {@code (pos, state)}, or empty if not owned/supported. */
    default Optional<MachineTelemetry> inspectMachine(ServerLevel level, BlockPos pos, BlockState state) {
        return Optional.empty();
    }

    /**
     * Atomically publishes/retires compat state on the server thread after Phase A silent block
     * writes complete (and during rollback/undo restoration).
     */
    void publishChanges(ServerLevel level, Collection<CellChange> changes);
}
