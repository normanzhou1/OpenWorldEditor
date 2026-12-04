package com.norman.openworldeditor.engine.world.compat;

import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.world.BlockStateTransformHelper;
import com.norman.openworldeditor.engine.world.NbtSanitizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collection;
import java.util.Optional;

/**
 * Zero-hard-dependency runtime bridge to NTM NEXT's official {@code com.hbm.world.bulk.*} API
 * ({@code BulkAction}, {@code BulkSnapshot}, {@code BulkTransform}). Uses {@link MethodHandle}
 * bindings resolved lazily at runtime and degrades cleanly to inactive when NTM NEXT is absent.
 */
public final class NtmNextCompatBridge implements ModCompatBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");
    public static final String BULK_KEY = "hbm_bulk";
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

        try {
            ClassLoader cl = NtmNextCompatBridge.class.getClassLoader();
            Class<?> cBulkAction = Class.forName("com.hbm.world.bulk.BulkAction", false, cl);
            Class<?> cBulkSnapshot = Class.forName("com.hbm.world.bulk.BulkSnapshot", false, cl);
            Class<?> cBulkTransform = Class.forName("com.hbm.world.bulk.BulkTransform", false, cl);
            cCore = Class.forName("com.hbm.blocks.multiblock.MultiblockCoreBlock", false, cl);
            cCell = Class.forName("com.hbm.blocks.multiblock.MultiblockCellBlock", false, cl);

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
            return Optional.of("NTM 多方块机器核心/占位块不支持选区填充，请手动放置后使用选区复制/移动");
        }
        return Optional.empty();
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
            // Pass 2: import bulk snapshots for newly placed NTM blocks carrying "hbm_bulk".
            for (CellChange change : changes) {
                BlockState next = change.newState();
                if (next != null
                        && !next.isAir()
                        && hasCompatData(change.placedTag())
                        && owns(next)) {
                    bulkActionImported.invoke(level, change.pos(), change.placedTag());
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
    }
}
