package com.norman.openworldeditor.engine.world.compat;

import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.world.BlockStateTransformHelper;
import com.norman.openworldeditor.engine.world.NbtSanitizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Zero-hard-dependency runtime bridge to NTM NEXT's official {@code com.hbm.world.bulk.*} API
 * ({@code BulkAction}, {@code BulkSnapshot}, {@code BulkTransform}). Uses {@link MethodHandle}
 * bindings resolved lazily at runtime and degrades cleanly to inactive when NTM NEXT is absent.
 */
public final class NtmNextCompatBridge implements ModCompatBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");
    public static final String BULK_KEY = "hbm_bulk";
    private static final CompoundTag FOLDED_CELL_GUARD_TAG = createFoldedCellGuardTag();
    public static final NtmNextCompatBridge INSTANCE = new NtmNextCompatBridge();

    private final boolean available;
    private final MethodHandle bulkActionBegin;
    private final MethodHandle bulkActionOwns;
    private final MethodHandle bulkActionRelevant;
    private final MethodHandle bulkActionRecord;
    private final MethodHandle bulkActionImported;
    private final MethodHandle bulkSnapshotCapture;
    private final MethodHandle bulkSnapshotTransform;
    private final MethodHandle bulkSnapshotWithoutInventory;
    private final MethodHandle bulkTransformOf;
    private final Class<?> multiblockCoreClass;
    private final Class<?> multiblockCellClass;
    private final MethodHandle multiblockCoreIsCellState;
    private final MethodHandle multiblockCoreReindexLoadedCells;
    private final MethodHandle multiblockCoreFootprint;
    private final MethodHandle multiblockCoreGetDirModified;
    private final MethodHandle footprintLayoutOffsets;
    private final MethodHandle footprintLayoutStates;
    private final MethodHandle multiblockSurfaceCoreOfAny;
    private final Class<?> machineBlockEntityClass;
    private final MethodHandle machineSyncToTracking;
    private final Class<?> fluidDuctClass;
    private final Class<?> fluidPipeClass;
    private final Class<?> fluidPipeItemClass;
    private final MethodHandle fluidDuctRetypable;
    private final MethodHandle fluidPipeFluidAt;
    private final MethodHandle fluidPipeRetypeNode;
    private final MethodHandle fluidPipeItemOf;
    private final MethodHandle ntmFluidDisplayName;

    private NtmNextCompatBridge() {
        boolean ok = false;
        MethodHandle mBegin = null;
        MethodHandle mOwns = null;
        MethodHandle mRelevant = null;
        MethodHandle mRecord = null;
        MethodHandle mImported = null;
        MethodHandle mCapture = null;
        MethodHandle mTransform = null;
        MethodHandle mWithoutInventory = null;
        MethodHandle mTransformOf = null;
        Class<?> cCore = null;
        Class<?> cCell = null;
        MethodHandle mCoreIsCellState = null;
        MethodHandle mCoreReindexLoadedCells = null;
        MethodHandle mCoreFootprint = null;
        MethodHandle mCoreGetDirModified = null;
        MethodHandle mLayoutOffsets = null;
        MethodHandle mLayoutStates = null;
        MethodHandle mSurfaceCoreOfAny = null;
        Class<?> cMachineBe = null;
        MethodHandle mMachineSyncToTracking = null;
        Class<?> cFluidDuct = null;
        Class<?> cFluidPipe = null;
        Class<?> cFluidPipeItem = null;
        MethodHandle mDuctRetypable = null;
        MethodHandle mPipeFluidAt = null;
        MethodHandle mPipeRetypeNode = null;
        MethodHandle mPipeItemOf = null;
        MethodHandle mFluidDisplayName = null;

        try {
            ClassLoader cl = NtmNextCompatBridge.class.getClassLoader();
            Class<?> cBulkAction = Class.forName("com.hbm.world.bulk.BulkAction", false, cl);
            Class<?> cBulkSnapshot = Class.forName("com.hbm.world.bulk.BulkSnapshot", false, cl);
            Class<?> cBulkTransform = Class.forName("com.hbm.world.bulk.BulkTransform", false, cl);
            cCore = Class.forName("com.hbm.blocks.multiblock.MultiblockCoreBlock", false, cl);
            cCell = Class.forName("com.hbm.blocks.multiblock.MultiblockCellBlock", false, cl);
            cFluidDuct = Class.forName("com.hbm.blocks.network.FluidDuctBlock", false, cl);
            cFluidPipe = Class.forName("com.hbm.blocks.network.FluidPipeBlock", false, cl);
            cFluidPipeItem = Class.forName("com.hbm.blocks.network.FluidPipeBlockItem", false, cl);
            Class<?> cFluidProps = Class.forName("com.hbm.inventory.fluid.NTMFluidProperties", false, cl);

            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            mBegin = lookup.findStatic(cBulkAction, "begin",
                    MethodType.methodType(cBulkAction, boolean.class));
            mOwns = lookup.findStatic(cBulkAction, "owns",
                    MethodType.methodType(boolean.class, BlockState.class));
            mRelevant = lookup.findStatic(cBulkAction, "relevant",
                    MethodType.methodType(boolean.class, BlockState.class));
            mRecord = lookup.findStatic(cBulkAction, "record",
                    MethodType.methodType(void.class, Level.class, BlockPos.class, BlockState.class, BlockState.class));
            mImported = lookup.findStatic(cBulkAction, "imported",
                    MethodType.methodType(void.class, ServerLevel.class, BlockPos.class, CompoundTag.class));

            mCapture = lookup.findStatic(cBulkSnapshot, "capture",
                    MethodType.methodType(CompoundTag.class, Level.class, BlockPos.class));
            mTransform = lookup.findStatic(cBulkSnapshot, "transform",
                    MethodType.methodType(CompoundTag.class, CompoundTag.class, cBulkTransform));
            mWithoutInventory = lookup.findStatic(cBulkSnapshot, "withoutInventory",
                    MethodType.methodType(CompoundTag.class, CompoundTag.class, BlockState.class, HolderLookup.Provider.class));

            mTransformOf = lookup.findStatic(cBulkTransform, "of",
                    MethodType.methodType(cBulkTransform, Mirror.class, Mirror.class, Rotation.class));

            mCoreIsCellState = lookup.findVirtual(cCore, "isCellState",
                    MethodType.methodType(boolean.class, BlockState.class));
            try {
                mCoreReindexLoadedCells = lookup.findVirtual(cCore, "reindexLoadedCells",
                        MethodType.methodType(void.class, ServerLevel.class, BlockPos.class));
            } catch (Throwable ignored) {
                mCoreReindexLoadedCells = null;
            }
            try {
                Class<?> cLayout = Class.forName("com.hbm.blocks.multiblock.MultiblockFootprint$Layout", false, cl);
                Class<?> cSurface = Class.forName("com.hbm.blocks.multiblock.MultiblockSurface", false, cl);
                mCoreFootprint = lookup.findVirtual(cCore, "footprint",
                        MethodType.methodType(cLayout, Direction.class));
                mCoreGetDirModified = lookup.findVirtual(cCore, "getDirModified",
                        MethodType.methodType(Direction.class, Direction.class));
                mLayoutOffsets = lookup.findGetter(cLayout, "offsets", long[].class);
                mLayoutStates = lookup.findGetter(cLayout, "states", BlockState[].class);
                mSurfaceCoreOfAny = lookup.findStatic(cSurface, "coreOfAny",
                        MethodType.methodType(BlockPos.class, Level.class, BlockPos.class, BlockState.class));
            } catch (Throwable ignored) {
                mCoreFootprint = null;
                mCoreGetDirModified = null;
                mLayoutOffsets = null;
                mLayoutStates = null;
                mSurfaceCoreOfAny = null;
            }
            try {
                cMachineBe = Class.forName("com.hbm.blockentity.MachineBlockEntity", false, cl);
                mMachineSyncToTracking = lookup.findVirtual(cMachineBe, "syncToTracking",
                        MethodType.methodType(void.class));
            } catch (Throwable ignored) {
                cMachineBe = null;
                mMachineSyncToTracking = null;
            }
            mDuctRetypable = lookup.findVirtual(cFluidDuct, "retypable",
                    MethodType.methodType(boolean.class));
            mPipeFluidAt = lookup.findStatic(cFluidPipe, "pipeFluidAt",
                    MethodType.methodType(Fluid.class, LevelReader.class, BlockPos.class));
            mPipeRetypeNode = lookup.findStatic(cFluidPipe, "retypeNode",
                    MethodType.methodType(boolean.class, ServerLevel.class, long.class, Fluid.class));
            mPipeItemOf = lookup.findVirtual(cFluidPipeItem, "of",
                    MethodType.methodType(ItemStack.class, Fluid.class));
            mFluidDisplayName = lookup.findStatic(cFluidProps, "getDisplayName",
                    MethodType.methodType(Component.class, Fluid.class));

            ok = AutoCloseable.class.isAssignableFrom(cBulkAction);
            if (ok) {
                LOGGER.info("NTM NEXT bulk compatibility bridge activated");
            }
        } catch (ClassNotFoundException ignored) {
            // NTM NEXT is not installed in this environment.
        } catch (Throwable t) {
            LOGGER.warn("Failed to bind NTM NEXT bulk compat handles; bridge disabled: {}", t.toString());
        }

        this.available = ok;
        this.bulkActionBegin = mBegin;
        this.bulkActionOwns = mOwns;
        this.bulkActionRelevant = mRelevant;
        this.bulkActionRecord = mRecord;
        this.bulkActionImported = mImported;
        this.bulkSnapshotCapture = mCapture;
        this.bulkSnapshotTransform = mTransform;
        this.bulkSnapshotWithoutInventory = mWithoutInventory;
        this.bulkTransformOf = mTransformOf;
        this.multiblockCoreClass = cCore;
        this.multiblockCellClass = cCell;
        this.multiblockCoreIsCellState = mCoreIsCellState;
        this.multiblockCoreReindexLoadedCells = mCoreReindexLoadedCells;
        this.multiblockCoreFootprint = mCoreFootprint;
        this.multiblockCoreGetDirModified = mCoreGetDirModified;
        this.footprintLayoutOffsets = mLayoutOffsets;
        this.footprintLayoutStates = mLayoutStates;
        this.multiblockSurfaceCoreOfAny = mSurfaceCoreOfAny;
        this.machineBlockEntityClass = cMachineBe;
        this.machineSyncToTracking = mMachineSyncToTracking;
        this.fluidDuctClass = cFluidDuct;
        this.fluidPipeClass = cFluidPipe;
        this.fluidPipeItemClass = cFluidPipeItem;
        this.fluidDuctRetypable = mDuctRetypable;
        this.fluidPipeFluidAt = mPipeFluidAt;
        this.fluidPipeRetypeNode = mPipeRetypeNode;
        this.fluidPipeItemOf = mPipeItemOf;
        this.ntmFluidDisplayName = mFluidDisplayName;
    }

    private static CompoundTag createFoldedCellGuardTag() {
        CompoundTag tag = new CompoundTag();
        CompoundTag data = new CompoundTag();
        data.putLongArray("cells", new long[0]);
        tag.put(BULK_KEY, data);
        return tag;
    }

    @Override
    public String id() {
        return "hbm";
    }

    @Override
    public boolean isAvailable() {
        return available;
    }

    @Override
    public boolean owns(BlockState state) {
        if (!available || state == null || state.isAir()) {
            return false;
        }
        try {
            return (boolean) bulkActionOwns.invoke(state);
        } catch (Throwable t) {
            LOGGER.warn("BulkAction.owns failed for {}: {}", state, t.toString());
            return false;
        }
    }

    @Override
    public boolean isRelevant(BlockState state) {
        if (!available || state == null || state.isAir()) {
            return false;
        }
        try {
            return (boolean) bulkActionRelevant.invoke(state);
        } catch (Throwable t) {
            LOGGER.warn("BulkAction.relevant failed for {}: {}", state, t.toString());
            return false;
        }
    }

    @Override
    public boolean hasCompatData(CompoundTag tag) {
        return tag != null && tag.contains(BULK_KEY);
    }

    @Override
    public CompoundTag captureBlockData(
            ServerLevel level,
            BlockPos pos,
            BlockState state,
            LevelChunk chunk,
            HolderLookup.Provider registries,
            CopyStrategy strategy) {
        if (!available || state == null || state.isAir()) {
            return null;
        }
        try {
            CompoundTag captured = (CompoundTag) bulkSnapshotCapture.invoke(level, pos);
            if (captured == null) {
                return null;
            }
            CompoundTag sanitized = captured;
            if (strategy == CopyStrategy.SMART_COPY) {
                sanitized = sanitizeBlockData(captured, state, registries, strategy);
            }
            return NbtSanitizer.sanitize(sanitized, strategy);
        } catch (Throwable t) {
            LOGGER.warn("BulkSnapshot.capture failed at {}: {}", pos, t.toString());
            return null;
        }
    }

    @Override
    public CompoundTag sanitizeBlockData(
            CompoundTag tag,
            BlockState state,
            HolderLookup.Provider registries,
            CopyStrategy strategy) {
        if (!available
                || tag == null
                || strategy != CopyStrategy.SMART_COPY
                || !hasCompatData(tag)
                || state == null
                || registries == null) {
            return tag;
        }
        try {
            CompoundTag stripped = (CompoundTag) bulkSnapshotWithoutInventory.invoke(tag, state, registries);
            return stripped != null ? stripped : tag;
        } catch (Throwable t) {
            LOGGER.warn("BulkSnapshot.withoutInventory failed for {}: {}", state, t.toString());
            return tag;
        }
    }

    @Override
    public CompoundTag transformBlockData(
            CompoundTag tag,
            BlockState state,
            HorizontalTransform tx) {
        if (!available || tag == null || !hasCompatData(tag) || tx == null || tx.isIdentity()) {
            return tag;
        }
        try {
            Mirror mcMirror = BlockStateTransformHelper.toMcMirror(tx.mirror());
            Rotation mcRotation = BlockStateTransformHelper.toMcRotation(tx.rotation());
            Object bulkTx = bulkTransformOf.invoke(Mirror.NONE, mcMirror, mcRotation);
            CompoundTag transformed = (CompoundTag) bulkSnapshotTransform.invoke(tag, bulkTx);
            return transformed != null ? transformed : tag;
        } catch (IllegalArgumentException iae) {
            throw iae;
        } catch (Throwable t) {
            if (t instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException("BulkSnapshot.transform failed: " + t.getMessage(), t);
        }
    }

    @Override
    public Optional<String> validateFillTarget(BlockState targetState, BlockBox box) {
        if (!available || targetState == null || targetState.isAir()) {
            return Optional.empty();
        }
        Object block = targetState.getBlock();
        if (multiblockCoreClass.isInstance(block) || multiblockCellClass.isInstance(block)) {
            return Optional.of("NTM 多方块机器核心/占位块不支持选区填充/铺线，请使用放置工具 (4) 或选区复制/移动");
        }
        return Optional.empty();
    }

    @Override
    public BlockState resolvePalettePick(Level level, BlockPos pos, BlockState state) {
        if (!available || level == null || pos == null || state == null || state.isAir()) {
            return state;
        }
        if (multiblockCellClass.isInstance(state.getBlock()) || isFoldedCoreCell(state)) {
            if (multiblockSurfaceCoreOfAny != null) {
                try {
                    BlockPos corePos = (BlockPos) multiblockSurfaceCoreOfAny.invoke(level, pos, state);
                    if (corePos != null) {
                        BlockState coreState = level.getBlockState(corePos);
                        if (multiblockCoreClass.isInstance(coreState.getBlock()) && !isFoldedCoreCell(coreState)) {
                            return normalizeCorePlacementState(coreState);
                        }
                    }
                } catch (Throwable t) {
                    LOGGER.warn("MultiblockSurface.coreOfAny failed at {}: {}", pos, t.toString());
                }
            }
            return state;
        }
        if (multiblockCoreClass.isInstance(state.getBlock())) {
            return normalizeCorePlacementState(state);
        }
        return state;
    }

    @Override
    public List<BlockPos> resolveMultiblockFootprint(Level level, BlockPos pos, BlockState state) {
        if (!available
                || level == null
                || pos == null
                || state == null
                || state.isAir()
                || multiblockCoreFootprint == null
                || footprintLayoutOffsets == null
                || footprintLayoutStates == null) {
            return List.of();
        }
        BlockPos corePos = null;
        if (multiblockCellClass.isInstance(state.getBlock()) || isFoldedCoreCell(state)) {
            if (multiblockSurfaceCoreOfAny != null) {
                try {
                    corePos = (BlockPos) multiblockSurfaceCoreOfAny.invoke(level, pos, state);
                } catch (Throwable t) {
                    LOGGER.warn("MultiblockSurface.coreOfAny failed at {}: {}", pos, t.toString());
                }
            }
        } else if (multiblockCoreClass.isInstance(state.getBlock())) {
            corePos = pos;
        } else {
            return List.of();
        }
        if (corePos == null) {
            return List.of(pos.immutable());
        }
        BlockState coreState = level.getBlockState(corePos);
        if (!multiblockCoreClass.isInstance(coreState.getBlock()) || isFoldedCoreCell(coreState)) {
            return List.of(pos.immutable());
        }
        Direction facing = coreState.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? coreState.getValue(BlockStateProperties.HORIZONTAL_FACING)
                : Direction.NORTH;
        try {
            Object layout = multiblockCoreFootprint.invoke(coreState.getBlock(), facing);
            if (layout == null) {
                return List.of(corePos.immutable(), pos.immutable());
            }
            long[] offsets = (long[]) footprintLayoutOffsets.invoke(layout);
            BlockState[] states = (BlockState[]) footprintLayoutStates.invoke(layout);
            if (offsets == null || states == null || offsets.length != states.length) {
                return List.of(corePos.immutable(), pos.immutable());
            }
            Set<BlockPos> result = new LinkedHashSet<>();
            result.add(corePos.immutable());
            result.add(pos.immutable());
            for (int i = 0; i < offsets.length; i++) {
                BlockState cellState = states[i];
                if (cellState == null || cellState.isAir()) {
                    continue;
                }
                long offset = offsets[i];
                BlockPos cellPos = corePos.offset(
                        BlockPos.getX(offset),
                        BlockPos.getY(offset),
                        BlockPos.getZ(offset));
                if (!level.getBlockState(cellPos).isAir()) {
                    result.add(cellPos);
                }
            }
            return List.copyOf(result);
        } catch (Throwable t) {
            LOGGER.warn("Failed to resolve multiblock footprint at {}: {}", pos, t.toString());
            return List.of(corePos.immutable(), pos.immutable());
        }
    }

    @Override
    public PalettedVolume<BlockState, CompoundTag> synthesizePlacementVolume(BlockState state) {
        if (!available
                || state == null
                || state.isAir()
                || !multiblockCoreClass.isInstance(state.getBlock())
                || multiblockCoreFootprint == null
                || footprintLayoutOffsets == null
                || footprintLayoutStates == null) {
            return null;
        }
        BlockState coreState = normalizeCorePlacementState(state);
        Direction facing = coreState.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? coreState.getValue(BlockStateProperties.HORIZONTAL_FACING)
                : Direction.NORTH;
        try {
            Object layout = multiblockCoreFootprint.invoke(coreState.getBlock(), facing);
            if (layout == null) {
                return null;
            }
            long[] offsets = (long[]) footprintLayoutOffsets.invoke(layout);
            BlockState[] states = (BlockState[]) footprintLayoutStates.invoke(layout);
            if (offsets == null || states == null || offsets.length != states.length) {
                return null;
            }
            int minX = 0, minY = 0, minZ = 0;
            int maxX = 0, maxY = 0, maxZ = 0;
            for (long offset : offsets) {
                int dx = BlockPos.getX(offset);
                int dy = BlockPos.getY(offset);
                int dz = BlockPos.getZ(offset);
                minX = Math.min(minX, dx);
                minY = Math.min(minY, dy);
                minZ = Math.min(minZ, dz);
                maxX = Math.max(maxX, dx);
                maxY = Math.max(maxY, dy);
                maxZ = Math.max(maxZ, dz);
            }
            int sizeX = maxX - minX + 1;
            int sizeY = maxY - minY + 1;
            int sizeZ = maxZ - minZ + 1;
            PalettedVolume<BlockState, CompoundTag> volume =
                    PalettedVolume.empty(sizeX, sizeY, sizeZ, Blocks.AIR.defaultBlockState());
            volume.set(-minX, -minY, -minZ, coreState);
            for (int i = 0; i < offsets.length; i++) {
                BlockState cellState = states[i];
                if (cellState == null || cellState.isAir()) {
                    continue;
                }
                long offset = offsets[i];
                int lx = -minX + BlockPos.getX(offset);
                int ly = -minY + BlockPos.getY(offset);
                int lz = -minZ + BlockPos.getZ(offset);
                volume.set(lx, ly, lz, cellState);
            }
            return volume;
        } catch (Throwable t) {
            LOGGER.warn("Failed to synthesize multiblock placement volume for {}: {}", state, t.toString());
            return null;
        }
    }

    private BlockState normalizeCorePlacementState(BlockState state) {
        Block block = state.getBlock();
        BlockState clean = block.defaultBlockState();
        if (clean.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction facing = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    ? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
                    : clean.getValue(BlockStateProperties.HORIZONTAL_FACING);
            if (multiblockCoreGetDirModified != null) {
                try {
                    Direction modified = (Direction) multiblockCoreGetDirModified.invoke(block, facing);
                    if (modified != null && modified.getAxis().isHorizontal()) {
                        facing = modified;
                    }
                } catch (Throwable ignored) {
                }
            }
            clean = clean.setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        }
        return clean;
    }

    @Override
    public CompoundTag captureClientFillData(Level level, BlockPos pos, BlockState state) {
        if (!isRetypableFluidDuct(state) || level == null || pos == null) {
            return null;
        }
        try {
            Fluid fluid = (Fluid) fluidPipeFluidAt.invoke(level, pos);
            return buildFluidBulkTag(state.getBlock(), fluid != null ? fluid : Fluids.EMPTY);
        } catch (Throwable t) {
            LOGGER.warn("FluidPipeBlock.pipeFluidAt failed at {}: {}", pos, t.toString());
            return null;
        }
    }

    @Override
    public CompoundTag sanitizeFillCompatTag(BlockState targetState, CompoundTag rawCompatTag) {
        if (!isRetypableFluidDuct(targetState)) {
            return null;
        }
        Fluid fluid = extractFluidFromCompatTag(rawCompatTag);
        return buildFluidBulkTag(targetState.getBlock(), fluid);
    }

    @Override
    public Component formatPaletteLabel(BlockState state, CompoundTag compatTag) {
        if (!isRetypableFluidDuct(state)) {
            return null;
        }
        Fluid fluid = extractFluidFromCompatTag(compatTag);
        if (fluid == Fluids.EMPTY) {
            return state.getBlock().getName().copy().append(" [空]");
        }
        try {
            Component fluidName = (Component) ntmFluidDisplayName.invoke(fluid);
            return state.getBlock().getName().copy().append(" [").append(fluidName).append("]");
        } catch (Throwable t) {
            Identifier key = BuiltInRegistries.FLUID.getKey(fluid);
            return state.getBlock().getName().copy().append(" [" + key + "]");
        }
    }

    @Override
    public ItemStack formatPaletteIcon(BlockState state, CompoundTag compatTag) {
        if (!isRetypableFluidDuct(state)) {
            return ItemStack.EMPTY;
        }
        Fluid fluid = extractFluidFromCompatTag(compatTag);
        if (fluid == Fluids.EMPTY) {
            return ItemStack.EMPTY;
        }
        var item = state.getBlock().asItem();
        if (fluidPipeItemClass.isInstance(item)) {
            try {
                ItemStack stack = (ItemStack) fluidPipeItemOf.invoke(item, fluid);
                return stack != null ? stack : ItemStack.EMPTY;
            } catch (Throwable t) {
                LOGGER.warn("FluidPipeBlockItem.of failed for {}: {}", fluid, t.toString());
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void publishChanges(ServerLevel level, Collection<CellChange> changes) {
        if (!available || level == null || changes == null || changes.isEmpty()) {
            return;
        }
        boolean anyNtm = false;
        for (CellChange change : changes) {
            if (isRelevant(change.oldState())
                    || isRelevant(change.newState())
                    || owns(change.oldState())
                    || owns(change.newState())
                    || hasCompatData(change.placedTag())) {
                anyNtm = true;
                break;
            }
        }
        if (!anyNtm) {
            return;
        }

        // Open and close BulkAction synchronously inside one server-thread step; BulkAction uses a ThreadLocal.
        try (AutoCloseable scope = (AutoCloseable) bulkActionBegin.invoke(true)) {
            // Pass 1: register every touched cell so BulkSession.wasWritten sees all source and dest positions.
            for (CellChange change : changes) {
                if (isRelevant(change.oldState())
                        || isRelevant(change.newState())
                        || owns(change.oldState())
                        || owns(change.newState())) {
                    bulkActionRecord.invoke(level, change.pos(), change.oldState(), change.newState());
                }
            }
            // Pass 2: import bulk snapshots for newly placed NTM blocks carrying "hbm_bulk", and
            // shield folded non-BE MultiblockCore cells (e.g. RBMK PART=MIDDLE/TOP) from
            // NTM's MultiblockCoreBlock.publishBulkCells calling reindexLoadedCells with null BE.
            for (CellChange change : changes) {
                BlockState next = change.newState();
                if (next != null && !next.isAir() && owns(next)) {
                    if (hasCompatData(change.placedTag())) {
                        bulkActionImported.invoke(level, change.pos(), change.placedTag());
                    } else if (isFoldedCoreCell(next)) {
                        bulkActionImported.invoke(level, change.pos(), FOLDED_CELL_GUARD_TAG);
                    }
                }
            }
        } catch (IllegalArgumentException iae) {
            throw iae;
        } catch (Throwable t) {
            if (t instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException("Failed to publish NTM bulk action: " + t.getMessage(), t);
        }

        // Post-pass 1: outside BulkAction (so BulkAction.hasExplicitOwnership() is false), repair
        // any unindexed multiblock footprint cells (e.g. partial selections or overlapping undo)
        // and push fresh sync packets to tracking clients for restored MachineBlockEntity cores.
        for (CellChange change : changes) {
            BlockState next = change.newState();
            if (next == null || next.isAir()) {
                continue;
            }
            BlockPos pos = change.pos();
            if (multiblockCoreReindexLoadedCells != null
                    && multiblockCoreClass.isInstance(next.getBlock())
                    && !isFoldedCoreCell(next)) {
                BlockState live = level.getBlockState(pos);
                if (live.is(next.getBlock()) && !isFoldedCoreCell(live)) {
                    BlockEntity be = level.getBlockEntity(pos);
                    if (be != null && !be.isRemoved()) {
                        try {
                            multiblockCoreReindexLoadedCells.invoke(live.getBlock(), level, pos);
                        } catch (Throwable t) {
                            LOGGER.warn("MultiblockCoreBlock.reindexLoadedCells failed at {}: {}", pos, t.toString());
                        }
                    }
                }
            }
            if (machineBlockEntityClass != null && machineSyncToTracking != null && next.hasBlockEntity()) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be != null && !be.isRemoved() && machineBlockEntityClass.isInstance(be)) {
                    try {
                        machineSyncToTracking.invoke(be);
                    } catch (Throwable t) {
                        LOGGER.warn("MachineBlockEntity.syncToTracking failed at {}: {}", pos, t.toString());
                    }
                }
            }
        }

        // Post-pass 2: retype non-FluidPipeBlock FluidDuctBlock subclasses (box/gauge/valve/anchor)
        // whose BulkBindings may not include FluidPipeBlock.publishBulkFluid.
        for (CellChange change : changes) {
            BlockState next = change.newState();
            if (next != null
                    && !next.isAir()
                    && hasCompatData(change.placedTag())
                    && isRetypableFluidDuct(next)
                    && !fluidPipeClass.isInstance(next.getBlock())) {
                Fluid fluid = extractFluidFromCompatTag(change.placedTag());
                try {
                    fluidPipeRetypeNode.invoke(level, change.pos().asLong(), fluid);
                } catch (Throwable t) {
                    LOGGER.warn("FluidPipeBlock.retypeNode failed at {}: {}", change.pos(), t.toString());
                }
            }
        }
    }

    private boolean isFoldedCoreCell(BlockState state) {
        if (!available || state == null || state.isAir() || !multiblockCoreClass.isInstance(state.getBlock())) {
            return false;
        }
        try {
            return (boolean) multiblockCoreIsCellState.invoke(state.getBlock(), state);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean isRetypableFluidDuct(BlockState state) {
        if (!available || state == null || state.isAir() || !fluidDuctClass.isInstance(state.getBlock())) {
            return false;
        }
        try {
            return (boolean) fluidDuctRetypable.invoke(state.getBlock());
        } catch (Throwable t) {
            return false;
        }
    }

    private static Fluid extractFluidFromCompatTag(CompoundTag compatTag) {
        if (compatTag == null || !compatTag.contains(BULK_KEY)) {
            return Fluids.EMPTY;
        }
        String fluidId = compatTag.getCompoundOrEmpty(BULK_KEY).getStringOr("fluid", "");
        if (fluidId.isEmpty()) {
            return Fluids.EMPTY;
        }
        Identifier id = Identifier.tryParse(fluidId);
        if (id == null) {
            return Fluids.EMPTY;
        }
        return BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
    }

    private static CompoundTag buildFluidBulkTag(Block block, Fluid fluid) {
        Fluid effective = fluid != null ? fluid : Fluids.EMPTY;
        CompoundTag data = new CompoundTag();
        data.putString("block", BuiltInRegistries.BLOCK.getKey(block).toString());
        data.putString("fluid", BuiltInRegistries.FLUID.getKey(effective).toString());
        data.putBoolean("entity", false);

        CompoundTag tag = new CompoundTag();
        tag.putString("id", "hbm:bulk");
        tag.put(BULK_KEY, data);
        return tag;
    }

    @Override
    public BlockPos resolveCorePos(Level level, BlockPos pos, BlockState state) {
        if (!available || level == null || pos == null || state == null || multiblockSurfaceCoreOfAny == null) {
            return pos;
        }
        try {
            BlockPos core = (BlockPos) multiblockSurfaceCoreOfAny.invoke(level, pos, state);
            return core != null ? core : pos;
        } catch (Throwable t) {
            return pos;
        }
    }

    @Override
    public Optional<MachineTelemetry> inspectMachine(ServerLevel level, BlockPos pos, BlockState state) {
        if (!available || level == null || pos == null || state == null || !owns(state)) {
            return Optional.empty();
        }
        BlockPos corePos = resolveCorePos(level, pos, state);
        BlockState coreState = corePos.equals(pos) ? state : level.getBlockState(corePos);
        BlockEntity be = level.getBlockEntity(corePos);
        if (be == null) {
            return Optional.empty();
        }

        String blockId = BuiltInRegistries.BLOCK.getKey(coreState.getBlock()).toString();
        String displayName = coreState.getBlock().getName().getString();
        boolean hasGui = be instanceof MenuProvider
                || coreState.getMenuProvider(level, corePos) != null
                || (machineBlockEntityClass != null && machineBlockEntityClass.isInstance(be));

        MachineTelemetry.EnergyInfo energy = readNtmEnergy(be);
        java.util.List<MachineTelemetry.FluidTankInfo> fluids = readNtmFluids(be);
        java.util.List<MachineTelemetry.ItemSlotInfo> items = new java.util.ArrayList<>();
        if (be instanceof Container container) {
            int size = container.getContainerSize();
            for (int i = 0; i < size && items.size() < 27; i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty()) {
                    items.add(new MachineTelemetry.ItemSlotInfo(
                            BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                            stack.getHoverName().getString(),
                            stack.getCount()));
                }
            }
        }

        boolean active = readBooleanField(be, "isProgressing", false);
        int progress = readIntField(be, "progress", 0);
        int maxProgress = readIntField(be, "maxProgress", 0);
        String recipeLabel = readRecipeLabel(be);

        return Optional.of(new MachineTelemetry(
                corePos.getX(), corePos.getY(), corePos.getZ(),
                blockId, displayName, hasGui, active, progress, maxProgress, recipeLabel,
                energy, fluids, items));
    }

    private static MachineTelemetry.EnergyInfo readNtmEnergy(BlockEntity be) {
        try {
            Class<?> energyClass = Class.forName("com.hbm.api.energymk2.EnergyHandler", false, be.getClass().getClassLoader());
            if (!energyClass.isInstance(be)) {
                return null;
            }
            long stored = (long) energyClass.getMethod("getPower").invoke(be);
            long cap = (long) energyClass.getMethod("getMaxPower").invoke(be);
            return new MachineTelemetry.EnergyInfo(stored, Math.max(0L, cap), "HE");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static java.util.List<MachineTelemetry.FluidTankInfo> readNtmFluids(BlockEntity be) {
        java.util.List<MachineTelemetry.FluidTankInfo> out = new java.util.ArrayList<>();
        try {
            ClassLoader cl = be.getClass().getClassLoader();
            Class<?> fluidHandlerClass = Class.forName("com.hbm.api.fluidmk2.FluidHandler", false, cl);
            if (!fluidHandlerClass.isInstance(be)) {
                return out;
            }
            Class<?> tankClass = Class.forName("com.hbm.inventory.fluid.tank.FluidTankNTM", false, cl);
            var getFill = tankClass.getMethod("getFill");
            var getMaxFill = tankClass.getMethod("getMaxFill");
            var getTankType = tankClass.getMethod("getTankType");
            java.util.function.Consumer<Object> visitor = tank -> {
                if (tank == null || out.size() >= 6) {
                    return;
                }
                try {
                    int fill = (int) getFill.invoke(tank);
                    int max = (int) getMaxFill.invoke(tank);
                    Fluid fluid = (Fluid) getTankType.invoke(tank);
                    String name = fluid != null && fluid != Fluids.EMPTY
                            ? fluid.defaultFluidState().createLegacyBlock().getBlock().getName().getString()
                            : "空";
                    int color = (fluid != null && fluid != Fluids.EMPTY) ? 0xFF3A9BDC : 0xFF4A5058;
                    out.add(new MachineTelemetry.FluidTankInfo(name, fill, max, color));
                } catch (Throwable ignored) {
                }
            };
            fluidHandlerClass.getMethod("forEachTank", java.util.function.Consumer.class).invoke(be, visitor);
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static boolean readBooleanField(Object target, String name, boolean fallback) {
        try {
            var f = target.getClass().getField(name);
            return f.getBoolean(target);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int readIntField(Object target, String name, int fallback) {
        try {
            var f = target.getClass().getField(name);
            return f.getInt(target);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static String readRecipeLabel(Object target) {
        try {
            var f = target.getClass().getField("recipeModule");
            Object mod = f.get(target);
            if (mod != null) {
                String name = (String) mod.getClass().getMethod("getRecipeName").invoke(mod);
                return name != null ? name : "";
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
