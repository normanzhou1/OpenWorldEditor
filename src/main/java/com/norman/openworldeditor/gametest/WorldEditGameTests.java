package com.norman.openworldeditor.gametest;

import com.norman.OpenWorldEditor;
import com.norman.openworldeditor.engine.core.blueprint.Blueprint;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintCodec;
import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.blueprint.LitematicaCodec;
import com.norman.openworldeditor.engine.core.blueprint.VanillaStructureCodec;
import com.norman.openworldeditor.engine.core.placement.ChainErasePlanner;
import com.norman.openworldeditor.engine.core.placement.PipePathPlanner;
import com.norman.openworldeditor.engine.core.placement.PlacementStrokePlanner;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.MirrorAxis;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.core.volume.Rotation90;
import com.norman.openworldeditor.engine.core.world.ExecutionContext;
import com.norman.openworldeditor.engine.core.world.FoundationFillMode;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import com.norman.openworldeditor.engine.world.BlockEditRecord;
import com.norman.openworldeditor.engine.world.BlockStateTransformHelper;
import com.norman.openworldeditor.engine.world.BlockWriteClassifier;
import com.norman.openworldeditor.engine.world.EditTaskScheduler;
import com.norman.openworldeditor.engine.world.NbtSanitizer;
import com.norman.openworldeditor.engine.world.ServerHistoryStore;
import com.norman.openworldeditor.engine.world.WorldEditJob;
import com.norman.openworldeditor.engine.world.compat.ModCompatBridge;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import com.norman.openworldeditor.engine.world.compat.NtmNextCompatBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Automated {@code runGameTestServer} suite exercising large time-sliced 2PC edits, sand/water/BE
 * item-drop suppression, datum-plane terrain planarizing + structure protection, and mid-Phase-A
 * fault rollback.
 */
public final class WorldEditGameTests {

    private static final Identifier EMPTY_STRUCTURE = Identifier.withDefaultNamespace("empty");

    private static final DeferredRegister<Consumer<GameTestHelper>> TEST_FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, OpenWorldEditor.MODID);

    private static final ResourceKey<Consumer<GameTestHelper>> LARGE_FILL_AND_UNDO_FN =
            fnKey("large_sliced_fill_and_undo");
    private static final ResourceKey<Consumer<GameTestHelper>> FOUNDATION_SOLID_FN =
            fnKey("foundation_solid_and_protection");
    private static final ResourceKey<Consumer<GameTestHelper>> FOUNDATION_PILLARS_FN =
            fnKey("foundation_deck_and_pillars");
    private static final ResourceKey<Consumer<GameTestHelper>> TWO_PHASE_ROLLBACK_FN =
            fnKey("two_phase_rollback_zero_drops");
    private static final ResourceKey<Consumer<GameTestHelper>> CLIPBOARD_ROTATE_MIRROR_SMART_COPY_FN =
            fnKey("clipboard_rotate_mirror_smart_copy");
    private static final ResourceKey<Consumer<GameTestHelper>> ATOMIC_MOVE_OVERLAP_AND_UNDO_FN =
            fnKey("atomic_move_overlap_and_undo");
    private static final ResourceKey<Consumer<GameTestHelper>> BLUEPRINT_INTEROP_FN =
            fnKey("blueprint_interop_litematic_and_vanilla_nbt");
    private static final ResourceKey<Consumer<GameTestHelper>> MOD_COMPAT_NON_BE_BRIDGE_FN =
            fnKey("mod_compat_non_be_bridge_lifecycle");
    private static final ResourceKey<Consumer<GameTestHelper>> NTM_BULK_SANITIZER_AND_REGISTRY_FN =
            fnKey("ntm_bulk_sanitizer_and_registry");
    private static final ResourceKey<Consumer<GameTestHelper>> NTM_NEXT_LIVE_COMPAT_FN =
            fnKey("ntm_next_live_zirnox_and_pipe_compat");
    private static final ResourceKey<Consumer<GameTestHelper>> NTM_NEXT_LIVE_RBMK_COMPAT_FN =
            fnKey("ntm_next_live_rbmk_compat");
    private static final ResourceKey<Consumer<GameTestHelper>> NTM_NEXT_LIVE_COMPRESSOR_FN =
            fnKey("ntm_next_live_compressor_inventory_and_undo");
    private static final ResourceKey<Consumer<GameTestHelper>> SPARSE_BLOCKS_AND_PIPE_ROUTE_FN =
            fnKey("sparse_blocks_and_ntm_pipe_route_undo");
    private static final ResourceKey<Consumer<GameTestHelper>> BLUEPRINT_MULTI_STAMP_CONFLICT_FN =
            fnKey("blueprint_multi_stamp_conflict_and_force_place");
    private static final ResourceKey<Consumer<GameTestHelper>> NTM_NEXT_SYNTHESIZED_MULTIBLOCK_FN =
            fnKey("ntm_next_synthesized_multiblock_placement_and_undo");
    private static final ResourceKey<Consumer<GameTestHelper>> NBT_SANITIZER_RECURSIVE_FN =
            fnKey("nbt_sanitizer_recursive_smart_copy");
    private static final ResourceKey<Consumer<GameTestHelper>> SOFT_REPLACEABLE_FOLIAGE_FN =
            fnKey("soft_replaceable_foliage_placement_and_undo");
    private static final ResourceKey<Consumer<GameTestHelper>> PLACEMENT_ERASE_MULTIBLOCK_FN =
            fnKey("placement_erase_multiblock_whole_and_undo");
    private static final ResourceKey<Consumer<GameTestHelper>> PLACEMENT_CHAIN_ERASE_FN =
            fnKey("placement_chain_erase_and_undo");
    private static final ResourceKey<Consumer<GameTestHelper>> PIPE_ROUTE_CONVEYOR_FN =
            fnKey("pipe_route_conveyor_orientation_and_bend");
    private static final ResourceKey<Consumer<GameTestHelper>> FOUNDATION_DATUM_SAVED_DATA_FN =
            fnKey("foundation_datum_saved_data_persists");
    private static final ResourceKey<Consumer<GameTestHelper>> ORDINARY_BLOCK_CLASSIFIER_FN =
            fnKey("ordinary_block_classifier_distinguishes_high_risk");
    private static final ResourceKey<Consumer<GameTestHelper>> FAST_PATH_ORDINARY_FILL_FN =
            fnKey("fast_path_ordinary_fill_and_undo_redo");
    private static final ResourceKey<Consumer<GameTestHelper>> FAST_PATH_ASYNC_RELIGHT_FN =
            fnKey("fast_path_async_relight_updates_skylight");
    private static final ResourceKey<Consumer<GameTestHelper>> MACHINE_TELEMETRY_COLLECTOR_FN =
            fnKey("machine_telemetry_collects_container_and_ntm_data");

    static {
        TEST_FUNCTIONS.register(LARGE_FILL_AND_UNDO_FN.identifier().getPath(),
                () -> WorldEditGameTests::largeSlicedFillAndUndo);
        TEST_FUNCTIONS.register(FOUNDATION_SOLID_FN.identifier().getPath(),
                () -> WorldEditGameTests::foundationSolidAndProtection);
        TEST_FUNCTIONS.register(FOUNDATION_PILLARS_FN.identifier().getPath(),
                () -> WorldEditGameTests::foundationDeckAndPillars);
        TEST_FUNCTIONS.register(TWO_PHASE_ROLLBACK_FN.identifier().getPath(),
                () -> WorldEditGameTests::twoPhaseRollbackZeroDrops);
        TEST_FUNCTIONS.register(CLIPBOARD_ROTATE_MIRROR_SMART_COPY_FN.identifier().getPath(),
                () -> WorldEditGameTests::clipboardRotateMirrorSmartCopy);
        TEST_FUNCTIONS.register(ATOMIC_MOVE_OVERLAP_AND_UNDO_FN.identifier().getPath(),
                () -> WorldEditGameTests::atomicMoveOverlapAndUndo);
        TEST_FUNCTIONS.register(BLUEPRINT_INTEROP_FN.identifier().getPath(),
                () -> WorldEditGameTests::blueprintInteropLitematicAndVanillaNbt);
        TEST_FUNCTIONS.register(MOD_COMPAT_NON_BE_BRIDGE_FN.identifier().getPath(),
                () -> WorldEditGameTests::modCompatNonBeBridgeLifecycle);
        TEST_FUNCTIONS.register(NTM_BULK_SANITIZER_AND_REGISTRY_FN.identifier().getPath(),
                () -> WorldEditGameTests::ntmBulkSanitizerAndRegistry);
        TEST_FUNCTIONS.register(NTM_NEXT_LIVE_COMPAT_FN.identifier().getPath(),
                () -> WorldEditGameTests::ntmNextLiveZirnoxAndPipeCompat);
        TEST_FUNCTIONS.register(NTM_NEXT_LIVE_RBMK_COMPAT_FN.identifier().getPath(),
                () -> WorldEditGameTests::ntmNextLiveRbmkCompat);
        TEST_FUNCTIONS.register(NTM_NEXT_LIVE_COMPRESSOR_FN.identifier().getPath(),
                () -> WorldEditGameTests::ntmNextLiveCompressorInventoryAndUndo);
        TEST_FUNCTIONS.register(SPARSE_BLOCKS_AND_PIPE_ROUTE_FN.identifier().getPath(),
                () -> WorldEditGameTests::sparseBlocksAndNtmPipeRouteUndo);
        TEST_FUNCTIONS.register(BLUEPRINT_MULTI_STAMP_CONFLICT_FN.identifier().getPath(),
                () -> WorldEditGameTests::blueprintMultiStampConflictAndForcePlace);
        TEST_FUNCTIONS.register(NTM_NEXT_SYNTHESIZED_MULTIBLOCK_FN.identifier().getPath(),
                () -> WorldEditGameTests::ntmNextSynthesizedMultiblockPlacementAndUndo);
        TEST_FUNCTIONS.register(NBT_SANITIZER_RECURSIVE_FN.identifier().getPath(),
                () -> WorldEditGameTests::nbtSanitizerRecursiveSmartCopy);
        TEST_FUNCTIONS.register(SOFT_REPLACEABLE_FOLIAGE_FN.identifier().getPath(),
                () -> WorldEditGameTests::softReplaceableFoliagePlacementAndUndo);
        TEST_FUNCTIONS.register(PLACEMENT_ERASE_MULTIBLOCK_FN.identifier().getPath(),
                () -> WorldEditGameTests::placementEraseMultiblockWholeAndUndo);
        TEST_FUNCTIONS.register(PLACEMENT_CHAIN_ERASE_FN.identifier().getPath(),
                () -> WorldEditGameTests::placementChainEraseAndUndo);
        TEST_FUNCTIONS.register(PIPE_ROUTE_CONVEYOR_FN.identifier().getPath(),
                () -> WorldEditGameTests::pipeRouteConveyorOrientationAndBend);
        TEST_FUNCTIONS.register(FOUNDATION_DATUM_SAVED_DATA_FN.identifier().getPath(),
                () -> WorldEditGameTests::foundationDatumSavedDataPersists);
        TEST_FUNCTIONS.register(ORDINARY_BLOCK_CLASSIFIER_FN.identifier().getPath(),
                () -> WorldEditGameTests::ordinaryBlockClassifierDistinguishesHighRisk);
        TEST_FUNCTIONS.register(FAST_PATH_ORDINARY_FILL_FN.identifier().getPath(),
                () -> WorldEditGameTests::fastPathOrdinaryFillAndUndoRedo);
        TEST_FUNCTIONS.register(FAST_PATH_ASYNC_RELIGHT_FN.identifier().getPath(),
                () -> WorldEditGameTests::fastPathAsyncRelightUpdatesSkylight);
        TEST_FUNCTIONS.register(MACHINE_TELEMETRY_COLLECTOR_FN.identifier().getPath(),
                () -> WorldEditGameTests::machineTelemetryCollectsContainerAndNtmData);
    }

    private WorldEditGameTests() {
    }

    /** Attaches GameTest function registration and test-instance discovery to {@code modEventBus}. */
    public static void register(IEventBus modEventBus) {
        TEST_FUNCTIONS.register(modEventBus);
        modEventBus.addListener(WorldEditGameTests::onRegisterGameTests);
    }

    private static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(
                Identifier.fromNamespaceAndPath(OpenWorldEditor.MODID, "default"));
        TestData<Holder<TestEnvironmentDefinition<?>>> data = new TestData<>(
                env, EMPTY_STRUCTURE, 200, 0, true, Rotation.NONE, false, 1, 1, false, 40);

        registerFunctionTest(event, LARGE_FILL_AND_UNDO_FN, data);
        registerFunctionTest(event, FOUNDATION_SOLID_FN, data);
        registerFunctionTest(event, FOUNDATION_PILLARS_FN, data);
        registerFunctionTest(event, TWO_PHASE_ROLLBACK_FN, data);
        registerFunctionTest(event, CLIPBOARD_ROTATE_MIRROR_SMART_COPY_FN, data);
        registerFunctionTest(event, ATOMIC_MOVE_OVERLAP_AND_UNDO_FN, data);
        registerFunctionTest(event, BLUEPRINT_INTEROP_FN, data);
        registerFunctionTest(event, MOD_COMPAT_NON_BE_BRIDGE_FN, data);
        registerFunctionTest(event, NTM_BULK_SANITIZER_AND_REGISTRY_FN, data);
        registerFunctionTest(event, NTM_NEXT_LIVE_COMPAT_FN, data);
        registerFunctionTest(event, NTM_NEXT_LIVE_RBMK_COMPAT_FN, data);
        registerFunctionTest(event, NTM_NEXT_LIVE_COMPRESSOR_FN, data);
        registerFunctionTest(event, SPARSE_BLOCKS_AND_PIPE_ROUTE_FN, data);
        registerFunctionTest(event, BLUEPRINT_MULTI_STAMP_CONFLICT_FN, data);
        registerFunctionTest(event, NTM_NEXT_SYNTHESIZED_MULTIBLOCK_FN, data);
        registerFunctionTest(event, NBT_SANITIZER_RECURSIVE_FN, data);
        registerFunctionTest(event, SOFT_REPLACEABLE_FOLIAGE_FN, data);
        registerFunctionTest(event, PLACEMENT_ERASE_MULTIBLOCK_FN, data);
        registerFunctionTest(event, PLACEMENT_CHAIN_ERASE_FN, data);
        registerFunctionTest(event, PIPE_ROUTE_CONVEYOR_FN, data);
        registerFunctionTest(event, FOUNDATION_DATUM_SAVED_DATA_FN, data);
        registerFunctionTest(event, ORDINARY_BLOCK_CLASSIFIER_FN, data);
        registerFunctionTest(event, FAST_PATH_ORDINARY_FILL_FN, data);
        registerFunctionTest(event, FAST_PATH_ASYNC_RELIGHT_FN, data);
        registerFunctionTest(event, MACHINE_TELEMETRY_COLLECTOR_FN, data);
    }

    private static void registerFunctionTest(
            RegisterGameTestsEvent event,
            ResourceKey<Consumer<GameTestHelper>> fnKey,
            TestData<Holder<TestEnvironmentDefinition<?>>> data) {
        event.registerTest(fnKey.identifier(), new FunctionGameTestInstance(fnKey, data));
    }

    private static ResourceKey<Consumer<GameTestHelper>> fnKey(String name) {
        return ResourceKey.create(
                Registries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath(OpenWorldEditor.MODID, name));
    }

    private record JobOutcome(boolean success, long txId, int affected, String message) {
    }

    private static void largeSlicedFillAndUndo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos minAbs = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos maxAbs = helper.absolutePos(new BlockPos(31, 5, 31));
        BlockBox region = BlockBox.between(
                minAbs.getX(), minAbs.getY(), minAbs.getZ(),
                maxAbs.getX(), maxAbs.getY(), maxAbs.getZ());

        // Populate interior with sand, water, and a chest containing 64 diamonds.
        BlockPos sandPos = helper.absolutePos(new BlockPos(16, 4, 16));
        BlockPos waterPos = helper.absolutePos(new BlockPos(18, 3, 18));
        BlockPos chestPos = helper.absolutePos(new BlockPos(5, 2, 7));

        level.setBlock(sandPos, Blocks.SAND.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(waterPos, Blocks.WATER.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        setSingleChestItem(level, chestPos, Items.DIAMOND, 64);

        AtomicReference<JobOutcome> fillResult = new AtomicReference<>();
        AtomicReference<JobOutcome> undoResult = new AtomicReference<>();

        EditTaskScheduler.enqueueFill(
                ExecutionContext.creative(playerId),
                level,
                region,
                Blocks.STONE_BRICKS.defaultBlockState(),
                "gametest fill 32x4x32",
                (success, txId, affected, bytes, msg) ->
                        fillResult.set(new JobOutcome(success, txId, affected, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> {
                    JobOutcome res = fillResult.get();
                    helper.assertTrue(res != null, "Fill transaction did not complete in time");
                    helper.assertTrue(res.success(), "Fill failed: " + res.message());
                    helper.assertTrue(level.getBlockState(sandPos).is(Blocks.STONE_BRICKS),
                            "Sand block was not filled");
                    helper.assertTrue(level.getBlockState(waterPos).is(Blocks.STONE_BRICKS),
                            "Water block was not filled");
                    helper.assertTrue(level.getBlockState(chestPos).is(Blocks.STONE_BRICKS),
                            "Chest block was not filled");
                    assertNoItemDrops(helper, level, region, "after fill");

                    BlockEditRecord record = ServerHistoryStore.find(playerId, res.txId()).orElse(null);
                    helper.assertTrue(record != null, "History record missing for tx " + res.txId());
                    EditTaskScheduler.enqueueReplayBatch(
                            ExecutionContext.creative(playerId),
                            level,
                            List.of(record),
                            true,
                            (ok, tx, aff, b, msg) -> undoResult.set(new JobOutcome(ok, tx, aff, msg)));
                })
                .thenWaitUntil(() -> {
                    JobOutcome undo = undoResult.get();
                    helper.assertTrue(undo != null, "Undo replay did not complete in time");
                    helper.assertTrue(undo.success(), "Undo failed: " + undo.message());
                    helper.assertTrue(level.getBlockState(sandPos).is(Blocks.SAND),
                            "Sand not restored on undo");
                    helper.assertTrue(level.getBlockState(waterPos).is(Blocks.WATER),
                            "Water not restored on undo");
                    helper.assertTrue(level.getBlockState(chestPos).is(Blocks.CHEST),
                            "Chest not restored on undo");
                    assertChestItemCount(helper, level, chestPos, Items.DIAMOND, 64);
                    assertNoItemDrops(helper, level, region, "after undo");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void foundationSolidAndProtection(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos minAbs = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos maxAbs = helper.absolutePos(new BlockPos(5, 8, 5));
        BlockBox region = BlockBox.between(
                minAbs.getX(), minAbs.getY(), minAbs.getZ(),
                maxAbs.getX(), maxAbs.getY(), maxAbs.getZ());
        int datumY = helper.absolutePos(new BlockPos(0, 4, 0)).getY();

        // Clear region to air + solid bedrock-like floor below y=1, then sculpt test terrain.
        for (int dy = 1; dy <= 8; dy++) {
            for (int dz = 0; dz <= 5; dz++) {
                for (int dx = 0; dx <= 5; dx++) {
                    BlockPos p = helper.absolutePos(new BlockPos(dx, dy, dz));
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                }
            }
        }
        // Natural hill at (1, 5..7, 1) above datumY (rel Y=4)
        BlockPos hillTop = helper.absolutePos(new BlockPos(1, 7, 1));
        BlockPos hillMid = helper.absolutePos(new BlockPos(1, 5, 1));
        level.setBlock(hillMid, Blocks.DIRT.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(helper.absolutePos(new BlockPos(1, 6, 1)), Blocks.STONE.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(hillTop, Blocks.SAND.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);

        // Water pit below datumY at (2, 1..3, 2)
        BlockPos pitBottom = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos pitMid = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlock(pitBottom, Blocks.WATER.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(pitMid, Blocks.WATER.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);

        // Protected chest above datumY at (3, 6, 3) and protected furnace at datumY (4, 4, 4)
        BlockPos chestPos = helper.absolutePos(new BlockPos(3, 6, 3));
        BlockPos furnacePos = helper.absolutePos(new BlockPos(4, 4, 4));
        level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        setSingleChestItem(level, chestPos, Items.IRON_INGOT, 16);
        level.setBlock(furnacePos, Blocks.FURNACE.defaultBlockState(), Block.UPDATE_CLIENTS);

        AtomicReference<JobOutcome> planarizeResult = new AtomicReference<>();
        AtomicReference<JobOutcome> undoResult = new AtomicReference<>();

        PlanarizeOptions opts = new PlanarizeOptions(
                datumY, FoundationFillMode.SOLID, 8, true, true, true, true);
        EditTaskScheduler.enqueuePlanarize(
                ExecutionContext.creative(playerId),
                level,
                region,
                Blocks.STONE_BRICKS.defaultBlockState(),
                opts,
                "gametest foundation solid",
                (ok, tx, aff, bytes, msg) -> planarizeResult.set(new JobOutcome(ok, tx, aff, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> {
                    JobOutcome res = planarizeResult.get();
                    helper.assertTrue(res != null, "Solid planarize did not finish in time");
                    helper.assertTrue(res.success(), "Solid planarize failed: " + res.message());

                    helper.assertTrue(level.getBlockState(hillTop).isAir(), "Hill top not cleared");
                    helper.assertTrue(level.getBlockState(hillMid).isAir(), "Hill mid not cleared");
                    helper.assertTrue(level.getBlockState(helper.absolutePos(new BlockPos(1, 4, 1)))
                            .is(Blocks.STONE_BRICKS), "Datum deck missing under hill");
                    helper.assertTrue(level.getBlockState(pitBottom).is(Blocks.STONE_BRICKS),
                            "Water pit bottom not filled");
                    helper.assertTrue(level.getBlockState(pitMid).is(Blocks.STONE_BRICKS),
                            "Water pit mid not filled");
                    helper.assertTrue(level.getBlockState(chestPos).is(Blocks.CHEST),
                            "Protected chest was overwritten");
                    assertChestItemCount(helper, level, chestPos, Items.IRON_INGOT, 16);
                    helper.assertTrue(level.getBlockState(furnacePos).is(Blocks.FURNACE),
                            "Protected furnace was overwritten");
                    assertNoItemDrops(helper, level, region, "after solid planarize");

                    BlockEditRecord record = ServerHistoryStore.find(playerId, res.txId()).orElse(null);
                    helper.assertTrue(record != null, "Missing planarize history record");
                    EditTaskScheduler.enqueueReplayBatch(
                            ExecutionContext.creative(playerId),
                            level,
                            List.of(record),
                            true,
                            (ok, tx, aff, b, msg) -> undoResult.set(new JobOutcome(ok, tx, aff, msg)));
                })
                .thenWaitUntil(() -> {
                    JobOutcome undo = undoResult.get();
                    helper.assertTrue(undo != null, "Planarize undo did not finish");
                    helper.assertTrue(undo.success(), "Planarize undo failed: " + undo.message());
                    helper.assertTrue(level.getBlockState(hillTop).is(Blocks.SAND),
                            "Hill sand not restored");
                    helper.assertTrue(level.getBlockState(pitBottom).is(Blocks.WATER),
                            "Pit water not restored");
                    assertChestItemCount(helper, level, chestPos, Items.IRON_INGOT, 16);
                    assertNoItemDrops(helper, level, region, "after planarize undo");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void foundationDeckAndPillars(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos minAbs = helper.absolutePos(new BlockPos(0, 1, 0));
        BlockPos maxAbs = helper.absolutePos(new BlockPos(7, 5, 7));
        BlockBox region = BlockBox.between(
                minAbs.getX(), minAbs.getY(), minAbs.getZ(),
                maxAbs.getX(), maxAbs.getY(), maxAbs.getZ());
        int datumY = helper.absolutePos(new BlockPos(0, 5, 0)).getY();

        for (int dy = 1; dy <= 5; dy++) {
            for (int dz = 0; dz <= 7; dz++) {
                for (int dx = 0; dx <= 7; dx++) {
                    level.setBlock(helper.absolutePos(new BlockPos(dx, dy, dz)),
                            Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                }
            }
        }

        AtomicReference<JobOutcome> result = new AtomicReference<>();
        PlanarizeOptions opts = new PlanarizeOptions(
                datumY, FoundationFillMode.DECK_AND_PILLARS, 4, true, true, true, true);
        EditTaskScheduler.enqueuePlanarize(
                ExecutionContext.creative(playerId),
                level,
                region,
                Blocks.DEEPSLATE_BRICKS.defaultBlockState(),
                opts,
                "gametest foundation pillars",
                (ok, tx, aff, bytes, msg) -> result.set(new JobOutcome(ok, tx, aff, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> {
                    JobOutcome res = result.get();
                    helper.assertTrue(res != null, "Pillar planarize did not finish");
                    helper.assertTrue(res.success(), "Pillar planarize failed: " + res.message());

                    for (int z = region.minZ(); z <= region.maxZ(); z++) {
                        for (int x = region.minX(); x <= region.maxX(); x++) {
                            BlockPos deckPos = new BlockPos(x, datumY, z);
                            helper.assertTrue(level.getBlockState(deckPos).is(Blocks.DEEPSLATE_BRICKS),
                                    "Deck missing at " + deckPos);
                            boolean expectPillar = (Math.floorMod(x, 4) == 0) && (Math.floorMod(z, 4) == 0);
                            for (int y = region.minY(); y < datumY; y++) {
                                BlockPos colPos = new BlockPos(x, y, z);
                                if (expectPillar) {
                                    helper.assertTrue(level.getBlockState(colPos).is(Blocks.DEEPSLATE_BRICKS),
                                            "Expected pillar missing at " + colPos);
                                } else {
                                    helper.assertTrue(level.getBlockState(colPos).isAir(),
                                            "Unexpected support block at non-pillar " + colPos);
                                }
                            }
                        }
                    }
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void twoPhaseRollbackZeroDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos minAbs = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos maxAbs = helper.absolutePos(new BlockPos(3, 3, 3));
        BlockBox region = BlockBox.between(
                minAbs.getX(), minAbs.getY(), minAbs.getZ(),
                maxAbs.getX(), maxAbs.getY(), maxAbs.getZ());

        // Fill with stone + chest at index 0..3 so cursor 8 triggers after chest was overwritten.
        for (int dy = 2; dy <= 3; dy++) {
            for (int dz = 0; dz <= 3; dz++) {
                for (int dx = 0; dx <= 3; dx++) {
                    level.setBlock(helper.absolutePos(new BlockPos(dx, dy, dz)),
                            Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                }
            }
        }
        BlockPos chestPos = new BlockPos(region.minX(), region.minY(), region.minZ());
        level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        setSingleChestItem(level, chestPos, Items.GOLD_INGOT, 32);

        AtomicReference<JobOutcome> failResult = new AtomicReference<>();
        WorldEditJob job = WorldEditJob.forFill(
                ExecutionContext.creative(playerId),
                level,
                region,
                Blocks.GLASS.defaultBlockState(),
                "gametest injected failure",
                (ok, tx, aff, bytes, msg) -> failResult.set(new JobOutcome(ok, tx, aff, msg)))
                .withTestFailAtPhaseACursor(8);
        EditTaskScheduler.enqueueCustomJob(job);

        helper.startSequence()
                .thenWaitUntil(() -> {
                    JobOutcome res = failResult.get();
                    helper.assertTrue(res != null, "Injected-failure 2PC job did not finish");
                    helper.assertTrue(!res.success(), "Expected injected-failure 2PC job to roll back");

                    helper.assertTrue(level.getBlockState(chestPos).is(Blocks.CHEST),
                            "Chest not rolled back on 2PC failure");
                    assertChestItemCount(helper, level, chestPos, Items.GOLD_INGOT, 32);
                    for (int z = region.minZ(); z <= region.maxZ(); z++) {
                        for (int x = region.minX(); x <= region.maxX(); x++) {
                            for (int y = region.minY(); y <= region.maxY(); y++) {
                                BlockPos p = new BlockPos(x, y, z);
                                if (!p.equals(chestPos)) {
                                    helper.assertTrue(level.getBlockState(p).is(Blocks.OAK_PLANKS),
                                            "Block not rolled back at " + p);
                                }
                            }
                        }
                    }
                    assertNoItemDrops(helper, level, region, "after 2PC rollback");
                    helper.assertTrue(ServerHistoryStore.find(playerId, res.txId()).isEmpty(),
                            "Failed 2PC transaction must not record history");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void clipboardRotateMirrorSmartCopy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos srcMin = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos srcMax = helper.absolutePos(new BlockPos(2, 2, 1));
        BlockBox srcBox = BlockBox.between(
                srcMin.getX(), srcMin.getY(), srcMin.getZ(),
                srcMax.getX(), srcMax.getY(), srcMax.getZ());

        BlockPos srcStairPos = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos srcChestPos = helper.absolutePos(new BlockPos(2, 2, 1));
        level.setBlock(srcStairPos,
                Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH),
                Block.UPDATE_CLIENTS);
        level.setBlock(srcChestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        setSingleChestItem(level, srcChestPos, Items.DIAMOND, 64);

        PalettedVolume<BlockState, CompoundTag> captured =
                WorldEditJob.captureSelection(level, srcBox, CopyStrategy.SMART_COPY);
        HorizontalTransform tx = HorizontalTransform.IDENTITY.rotateCw90().mirrorWorldZ();
        PalettedVolume<BlockState, CompoundTag> transformed =
                BlockStateTransformHelper.transformVolume(captured, tx, CopyStrategy.SMART_COPY);

        // Ensure destination 2x1x3 region is clean air before pasting.
        BlockPos destOrigin = helper.absolutePos(new BlockPos(4, 2, 0));
        BlockBox destBox = BlockBox.between(
                destOrigin.getX(), destOrigin.getY(), destOrigin.getZ(),
                destOrigin.getX() + transformed.sizeX() - 1,
                destOrigin.getY() + transformed.sizeY() - 1,
                destOrigin.getZ() + transformed.sizeZ() - 1);
        for (int z = destBox.minZ(); z <= destBox.maxZ(); z++) {
            for (int x = destBox.minX(); x <= destBox.maxX(); x++) {
                level.setBlock(new BlockPos(x, destOrigin.getY(), z),
                        Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
            }
        }

        AtomicReference<JobOutcome> pasteResult = new AtomicReference<>();
        EditTaskScheduler.enqueuePasteOrMove(
                ExecutionContext.creative(playerId),
                level,
                destOrigin,
                transformed,
                null,
                false,
                false,
                "gametest smart copy paste",
                (ok, txId, aff, bytes, msg) -> pasteResult.set(new JobOutcome(ok, txId, aff, msg)));

        AtomicReference<JobOutcome> undoResult = new AtomicReference<>();
        // (0,0,0) in 3x1x2 -> CW90 -> (1,0,0) -> MirrorZ in 2x1x3 -> (1,0,2)
        BlockPos destStairPos = destOrigin.offset(1, 0, 2);
        // (2,0,1) in 3x1x2 -> CW90 -> (0,0,2) -> MirrorZ in 2x1x3 -> (0,0,0)
        BlockPos destChestPos = destOrigin.offset(0, 0, 0);

        helper.startSequence()
                .thenWaitUntil(() -> {
                    JobOutcome paste = pasteResult.get();
                    helper.assertTrue(paste != null, "Paste job did not finish");
                    helper.assertTrue(paste.success(), "Paste failed: " + paste.message());

                    BlockState stairState = level.getBlockState(destStairPos);
                    helper.assertTrue(stairState.is(Blocks.OAK_STAIRS),
                            "Expected oak stairs at " + destStairPos + ", got " + stairState);
                    helper.assertTrue(stairState.getValue(StairBlock.FACING) == Direction.EAST,
                            "Expected stair facing EAST after CW90+MirrorZ, got "
                                    + stairState.getValue(StairBlock.FACING));

                    helper.assertTrue(level.getBlockState(destChestPos).is(Blocks.CHEST),
                            "Expected pasted chest at " + destChestPos);
                    if (!(level.getBlockEntity(destChestPos) instanceof Container chest)) {
                        helper.fail("Missing pasted chest BE at " + destChestPos);
                        return;
                    }
                    helper.assertTrue(chest.isEmpty(),
                            "Expected SMART_COPY to strip chest contents, found non-empty chest");
                    assertNoItemDrops(helper, level, destBox, "after SMART_COPY paste");

                    BlockEditRecord record = ServerHistoryStore.find(playerId, paste.txId()).orElse(null);
                    helper.assertTrue(record != null, "Missing paste history record");
                    EditTaskScheduler.enqueueReplayBatch(
                            ExecutionContext.creative(playerId),
                            level,
                            List.of(record),
                            true,
                            (ok, txId, aff, bytes, msg) -> undoResult.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> {
                    JobOutcome undo = undoResult.get();
                    helper.assertTrue(undo != null, "Paste undo did not finish");
                    helper.assertTrue(undo.success(), "Paste undo failed: " + undo.message());
                    helper.assertTrue(level.getBlockState(destStairPos).isAir(),
                            "Dest stair should revert to air on undo");
                    helper.assertTrue(level.getBlockState(destChestPos).isAir(),
                            "Dest chest should revert to air on undo");
                    assertNoItemDrops(helper, level, destBox, "after paste undo");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void atomicMoveOverlapAndUndo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos srcMin = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos srcMax = helper.absolutePos(new BlockPos(2, 3, 2));
        BlockBox srcBox = BlockBox.between(
                srcMin.getX(), srcMin.getY(), srcMin.getZ(),
                srcMax.getX(), srcMax.getY(), srcMax.getZ());

        // Clear a generous 6x3x6 footprint, then build a 3x2x3 planks+chest platform.
        for (int dy = 2; dy <= 3; dy++) {
            for (int dz = 0; dz <= 5; dz++) {
                for (int dx = 0; dx <= 5; dx++) {
                    level.setBlock(helper.absolutePos(new BlockPos(dx, dy, dz)),
                            Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                }
            }
        }
        for (int dz = 0; dz <= 2; dz++) {
            for (int dx = 0; dx <= 2; dx++) {
                level.setBlock(helper.absolutePos(new BlockPos(dx, 2, dz)),
                        Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
            }
        }
        BlockPos srcChestPos = helper.absolutePos(new BlockPos(1, 3, 1));
        level.setBlock(srcChestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        setSingleChestItem(level, srcChestPos, Items.EMERALD, 32);

        PalettedVolume<BlockState, CompoundTag> captured =
                WorldEditJob.captureSelection(level, srcBox, CopyStrategy.FULL_DATA);

        // Shift +2 on X and +1 on Z (overlaps source at x=2, z=1..2).
        BlockPos destOrigin = srcMin.offset(2, 0, 1);
        BlockBox unionBox = BlockBox.between(
                srcMin.getX(), srcMin.getY(), srcMin.getZ(),
                srcMin.getX() + 4, srcMin.getY() + 1, srcMin.getZ() + 3);
        BlockPos vacatedCorner = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos movedChestPos = srcChestPos.offset(2, 0, 1);

        AtomicReference<JobOutcome> moveResult = new AtomicReference<>();
        EditTaskScheduler.enqueuePasteOrMove(
                ExecutionContext.creative(playerId),
                level,
                destOrigin,
                captured,
                srcBox,
                false,
                false,
                "gametest atomic move",
                (ok, txId, aff, bytes, msg) -> moveResult.set(new JobOutcome(ok, txId, aff, msg)));

        AtomicReference<JobOutcome> undoResult = new AtomicReference<>();
        helper.startSequence()
                .thenWaitUntil(() -> {
                    JobOutcome move = moveResult.get();
                    helper.assertTrue(move != null, "Atomic move job did not finish");
                    helper.assertTrue(move.success(), "Atomic move failed: " + move.message());

                    helper.assertTrue(level.getBlockState(vacatedCorner).isAir(),
                            "Vacated source corner must become air after move");
                    helper.assertTrue(level.getBlockState(srcChestPos).isAir(),
                            "Original chest slot must be cleared after move");
                    helper.assertTrue(level.getBlockState(movedChestPos).is(Blocks.CHEST),
                            "Moved chest missing at " + movedChestPos);
                    assertChestItemCount(helper, level, movedChestPos, Items.EMERALD, 32);
                    assertNoItemDrops(helper, level, unionBox, "after atomic move");

                    BlockEditRecord record = ServerHistoryStore.find(playerId, move.txId()).orElse(null);
                    helper.assertTrue(record != null, "Missing atomic move history record");
                    EditTaskScheduler.enqueueReplayBatch(
                            ExecutionContext.creative(playerId),
                            level,
                            List.of(record),
                            true,
                            (ok, txId, aff, bytes, msg) -> undoResult.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> {
                    JobOutcome undo = undoResult.get();
                    helper.assertTrue(undo != null, "Atomic move undo did not finish");
                    helper.assertTrue(undo.success(), "Atomic move undo failed: " + undo.message());

                    helper.assertTrue(level.getBlockState(vacatedCorner).is(Blocks.OAK_PLANKS),
                            "Original planks corner must be restored on single-step undo");
                    helper.assertTrue(level.getBlockState(movedChestPos).isAir(),
                            "Moved chest destination must revert to air on undo");
                    helper.assertTrue(level.getBlockState(srcChestPos).is(Blocks.CHEST),
                            "Original chest must be restored on single-step undo");
                    assertChestItemCount(helper, level, srcChestPos, Items.EMERALD, 32);
                    assertNoItemDrops(helper, level, unionBox, "after atomic move undo");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void blueprintInteropLitematicAndVanillaNbt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos srcMin = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos srcMax = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockBox srcBox = BlockBox.between(
                srcMin.getX(), srcMin.getY(), srcMin.getZ(),
                srcMax.getX(), srcMax.getY(), srcMax.getZ());

        BlockPos srcStairPos = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos srcChestPos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(srcStairPos,
                Blocks.OAK_STAIRS.defaultBlockState()
                        .setValue(StairBlock.FACING, Direction.EAST)
                        .setValue(StairBlock.HALF, Half.TOP),
                Block.UPDATE_CLIENTS);
        level.setBlock(srcChestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        setSingleChestItem(level, srcChestPos, Items.GOLD_INGOT, 16);

        PalettedVolume<BlockState, CompoundTag> captured =
                WorldEditJob.captureSelection(level, srcBox, CopyStrategy.FULL_DATA);
        Blueprint canonical = BlockStateTransformHelper.toBlueprint(
                captured, "InteropTest", "GameTest", CopyStrategy.FULL_DATA);

        byte[] vanillaBytes;
        byte[] litematicBytes;
        Blueprint fromVanilla;
        Blueprint fromLitematic;
        try {
            vanillaBytes = VanillaStructureCodec.write(canonical);
            litematicBytes = LitematicaCodec.write(canonical);

            // Feed exported .nbt bytes straight into Minecraft 26.2's own StructureTemplate loader.
            CompoundTag nativeNbt = NbtIo.readCompressed(
                    new ByteArrayInputStream(vanillaBytes), NbtAccounter.create(4_194_304L));
            StructureTemplate template = new StructureTemplate();
            template.load(level.holderLookup(Registries.BLOCK), nativeNbt);
            Vec3i tplSize = template.getSize();
            helper.assertTrue(tplSize.getX() == 2 && tplSize.getY() == 1 && tplSize.getZ() == 2,
                    "Expected MC StructureTemplate size 2x1x2, got " + tplSize);

            fromVanilla = VanillaStructureCodec.read(vanillaBytes, "interop.nbt");
            fromLitematic = LitematicaCodec.read(litematicBytes, "interop.litematic");
        } catch (IOException e) {
            helper.fail("Blueprint interop codec threw IOException: " + e.getMessage());
            return;
        }

        PalettedVolume<BlockState, CompoundTag> vanillaVol = BlockStateTransformHelper.fromBlueprint(fromVanilla);
        PalettedVolume<BlockState, CompoundTag> liteVol = BlockStateTransformHelper.fromBlueprint(fromLitematic);

        BlockPos nbtDest = helper.absolutePos(new BlockPos(3, 2, 0));
        BlockPos liteDest = helper.absolutePos(new BlockPos(6, 2, 0));
        BlockBox fullBounds = BlockBox.between(
                nbtDest.getX(), nbtDest.getY(), nbtDest.getZ(),
                liteDest.getX() + 1, liteDest.getY(), liteDest.getZ() + 1);

        AtomicReference<JobOutcome> nbtPaste = new AtomicReference<>();
        AtomicReference<JobOutcome> litePaste = new AtomicReference<>();
        EditTaskScheduler.enqueuePasteOrMove(
                ExecutionContext.creative(playerId),
                level,
                nbtDest,
                vanillaVol,
                null,
                false,
                false,
                "gametest paste vanilla nbt",
                (ok, txId, aff, b, msg) -> nbtPaste.set(new JobOutcome(ok, txId, aff, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> {
                    JobOutcome res = nbtPaste.get();
                    helper.assertTrue(res != null, "Vanilla .nbt paste did not finish");
                    helper.assertTrue(res.success(), "Vanilla .nbt paste failed: " + res.message());

                    BlockState stair = level.getBlockState(nbtDest);
                    helper.assertTrue(stair.is(Blocks.OAK_STAIRS)
                                    && stair.getValue(StairBlock.FACING) == Direction.EAST
                                    && stair.getValue(StairBlock.HALF) == Half.TOP,
                            "Vanilla .nbt stair properties mismatch: " + stair);
                    assertChestItemCount(helper, level, nbtDest.offset(1, 0, 1), Items.GOLD_INGOT, 16);

                    EditTaskScheduler.enqueuePasteOrMove(
                            ExecutionContext.creative(playerId),
                            level,
                            liteDest,
                            liteVol,
                            null,
                            false,
                            false,
                            "gametest paste litematic",
                            (ok, txId, aff, b, msg) -> litePaste.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> {
                    JobOutcome res = litePaste.get();
                    helper.assertTrue(res != null, "Litematic paste did not finish");
                    helper.assertTrue(res.success(), "Litematic paste failed: " + res.message());

                    BlockState stair = level.getBlockState(liteDest);
                    helper.assertTrue(stair.is(Blocks.OAK_STAIRS)
                                    && stair.getValue(StairBlock.FACING) == Direction.EAST
                                    && stair.getValue(StairBlock.HALF) == Half.TOP,
                            "Litematic stair properties mismatch: " + stair);
                    assertChestItemCount(helper, level, liteDest.offset(1, 0, 1), Items.GOLD_INGOT, 16);
                    assertNoItemDrops(helper, level, fullBounds, "after interop pastes");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void modCompatNonBeBridgeLifecycle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos srcMin = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos srcMax = helper.absolutePos(new BlockPos(1, 2, 0));
        BlockBox srcBox = BlockBox.between(
                srcMin.getX(), srcMin.getY(), srcMin.getZ(),
                srcMax.getX(), srcMax.getY(), srcMax.getZ());
        BlockPos overlapDest = srcMin.offset(1, 0, 0);
        BlockPos finalEnd = srcMin.offset(2, 0, 0);

        // Simulated non-BE external graph state (like NTM FluidPipeGraph) keyed by live world BlockPos.
        Map<BlockPos, String> simulatedPipeGraph = new LinkedHashMap<>();
        simulatedPipeGraph.put(srcMin, "fluid_steam");
        simulatedPipeGraph.put(srcMax, "fluid_steam");

        level.setBlock(srcMin, Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(srcMax, Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(finalEnd, Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);

        ModCompatBridge mockBridge = new ModCompatBridge() {
            private static final String KEY = "test_compat_fluid";

            @Override
            public String id() {
                return "gametest_non_be_compat";
            }

            @Override
            public boolean isAvailable() {
                return true;
            }

            @Override
            public boolean owns(BlockState state) {
                return state != null && state.is(Blocks.IRON_BLOCK);
            }

            @Override
            public boolean isRelevant(BlockState state) {
                return owns(state);
            }

            @Override
            public boolean hasCompatData(CompoundTag tag) {
                return tag != null && tag.contains(KEY);
            }

            @Override
            public CompoundTag captureBlockData(
                    ServerLevel srv,
                    BlockPos pos,
                    BlockState state,
                    LevelChunk chunk,
                    HolderLookup.Provider registries,
                    CopyStrategy strategy) {
                if (!owns(state)) {
                    return null;
                }
                String fluid = simulatedPipeGraph.get(pos.immutable());
                if (fluid == null) {
                    return null;
                }
                CompoundTag tag = new CompoundTag();
                tag.putString(KEY, fluid);
                return tag;
            }

            @Override
            public Optional<String> validateFillTarget(BlockState targetState, BlockBox box) {
                if (owns(targetState)) {
                    return Optional.of("Simulated non-fillable core");
                }
                return Optional.empty();
            }

            @Override
            public void publishChanges(ServerLevel srv, Collection<CellChange> changes) {
                if (!srv.equals(level)) {
                    return;
                }
                for (CellChange change : changes) {
                    if (owns(change.oldState()) || owns(change.newState())) {
                        simulatedPipeGraph.remove(change.pos());
                    }
                }
                for (CellChange change : changes) {
                    if (owns(change.newState()) && hasCompatData(change.placedTag())) {
                        simulatedPipeGraph.put(change.pos().immutable(), change.placedTag().getStringOr(KEY, ""));
                    }
                }
            }
        };

        ModCompatRegistry.register(mockBridge);
        try {
            helper.assertTrue(
                    ModCompatRegistry.validateFillTarget(Blocks.IRON_BLOCK.defaultBlockState(), srcBox).isPresent(),
                    "Expected fill target refusal from compat bridge");

            PalettedVolume<BlockState, CompoundTag> captured =
                    WorldEditJob.captureSelection(level, srcBox, CopyStrategy.SMART_COPY);
            helper.assertTrue(captured.blockEntity(0, 0, 0) != null,
                    "Non-BE compat tag missing after captureSelection");

            PalettedVolume<BlockState, CompoundTag> transformed = BlockStateTransformHelper.transformVolume(
                    captured, HorizontalTransform.IDENTITY, CopyStrategy.SMART_COPY, level.registryAccess());
            Blueprint bp = BlockStateTransformHelper.toBlueprint(
                    transformed, "CompatPipe", "GameTest", CopyStrategy.SMART_COPY);
            PalettedVolume<BlockState, CompoundTag> roundTripped = BlockStateTransformHelper.fromBlueprint(bp);
            helper.assertTrue(roundTripped.blockEntity(0, 0, 0) != null
                            && "fluid_steam".equals(roundTripped.blockEntity(0, 0, 0).getStringOr("test_compat_fluid", "")),
                    "Non-BE compat tag lost during transform/blueprint roundtrip");

            AtomicReference<JobOutcome> moveResult = new AtomicReference<>();
            EditTaskScheduler.enqueuePasteOrMove(
                    ExecutionContext.creative(playerId),
                    level,
                    overlapDest,
                    roundTripped,
                    srcBox,
                    false,
                    false,
                    "gametest compat move",
                    (ok, txId, aff, bytes, msg) -> moveResult.set(new JobOutcome(ok, txId, aff, msg)));

            AtomicReference<JobOutcome> undoResult = new AtomicReference<>();
            helper.startSequence()
                    .thenWaitUntil(() -> {
                        JobOutcome move = moveResult.get();
                        helper.assertTrue(move != null, "Compat move job did not finish");
                        helper.assertTrue(move.success(), "Compat move failed: " + move.message());
                        helper.assertTrue(simulatedPipeGraph.get(srcMin) == null,
                                "Cleared source node not retired from external graph");
                        helper.assertTrue("fluid_steam".equals(simulatedPipeGraph.get(overlapDest)),
                                "Overlapping destination node missing fluid data after move");
                        helper.assertTrue("fluid_steam".equals(simulatedPipeGraph.get(finalEnd)),
                                "Moved destination end node missing fluid data after move");

                        BlockEditRecord record = ServerHistoryStore.find(playerId, move.txId()).orElse(null);
                        helper.assertTrue(record != null, "Missing compat move history record");
                        EditTaskScheduler.enqueueReplayBatch(
                                ExecutionContext.creative(playerId),
                                level,
                                List.of(record),
                                true,
                                (ok, txId, aff, bytes, msg) -> undoResult.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome undo = undoResult.get();
                        helper.assertTrue(undo != null, "Compat move undo did not finish");
                        try {
                            helper.assertTrue(undo.success(), "Compat move undo failed: " + undo.message());
                            helper.assertTrue("fluid_steam".equals(simulatedPipeGraph.get(srcMin)),
                                    "Original source node missing fluid data after undo");
                            helper.assertTrue("fluid_steam".equals(simulatedPipeGraph.get(srcMax)),
                                    "Original overlap node missing fluid data after undo");
                            helper.assertTrue(simulatedPipeGraph.get(finalEnd) == null,
                                    "Moved end node not retired from external graph after undo");
                            ServerHistoryStore.clearPlayer(playerId);
                        } finally {
                            ModCompatRegistry.unregister(mockBridge);
                        }
                    })
                    .thenSucceed();
        } catch (RuntimeException e) {
            ModCompatRegistry.unregister(mockBridge);
            throw e;
        }
    }

    private static void ntmBulkSanitizerAndRegistry(GameTestHelper helper) {
        CompoundTag raw = new CompoundTag();
        raw.putString("id", "hbm:fluid_pipe");
        raw.putInt("x", 10);
        raw.putInt("y", 64);
        raw.putInt("z", -5);
        raw.putInt("Energy", 50000);
        raw.putString("Inventory", "secret");

        CompoundTag nested = new CompoundTag();
        nested.putString("Items", "should_strip");
        nested.putString("Mode", "keep_me");
        raw.put("Custom", nested);

        CompoundTag hbmBulk = new CompoundTag();
        hbmBulk.putString("block", "hbm:fluid_pipe");
        hbmBulk.putString("fluid", "hbm:water");
        hbmBulk.putBoolean("entity", false);
        hbmBulk.putInt("Energy", 999);
        hbmBulk.putLongArray("cells", new long[]{1L, 2L, 3L});
        CompoundTag links = new CompoundTag();
        links.putIntArray("hbm:power_net", new int[]{1, 0, 0});
        hbmBulk.put("links", links);
        raw.put(NtmNextCompatBridge.BULK_KEY, hbmBulk);

        CompoundTag sanitized = NbtSanitizer.sanitize(raw, CopyStrategy.SMART_COPY);
        helper.assertTrue(sanitized != null, "Sanitized tag must not be null");
        helper.assertTrue(!sanitized.contains("x") && !sanitized.contains("Energy") && !sanitized.contains("Inventory"),
                "SMART_COPY must strip root coords and sensitive keys");
        helper.assertTrue(!sanitized.getCompoundOrEmpty("Custom").contains("Items")
                        && "keep_me".equals(sanitized.getCompoundOrEmpty("Custom").getStringOr("Mode", "")),
                "SMART_COPY must strip nested Items while preserving Custom.Mode");

        helper.assertTrue(sanitized.contains(NtmNextCompatBridge.BULK_KEY),
                "SMART_COPY must preserve hbm_bulk subtree");
        CompoundTag keptBulk = sanitized.getCompoundOrEmpty(NtmNextCompatBridge.BULK_KEY);
        helper.assertTrue("hbm:water".equals(keptBulk.getStringOr("fluid", ""))
                        && keptBulk.getIntOr("Energy", -1) == 999
                        && keptBulk.contains("cells")
                        && keptBulk.getCompoundOrEmpty("links").contains("hbm:power_net"),
                "hbm_bulk fields damaged by SMART_COPY sanitizer");

        byte[] encoded = NbtSanitizer.encodeTag(sanitized);
        CompoundTag decoded = NbtSanitizer.decodeTag(encoded);
        helper.assertTrue(decoded != null && ModCompatRegistry.hasCompatData(decoded),
                "ModCompatRegistry.hasCompatData must stay true even when NTM NEXT is absent");
        boolean hbmLoaded = ModList.get().isLoaded("hbm");
        helper.assertTrue("hbm".equals(NtmNextCompatBridge.INSTANCE.id())
                        && NtmNextCompatBridge.INSTANCE.isAvailable() == hbmLoaded
                        && !NtmNextCompatBridge.INSTANCE.owns(Blocks.STONE.defaultBlockState()),
                "NtmNextCompatBridge availability mismatch for hbmLoaded=" + hbmLoaded);
        helper.succeed();
    }

    private static void ntmNextLiveZirnoxAndPipeCompat(GameTestHelper helper) {
        if (!ModList.get().isLoaded("hbm")) {
            helper.succeed();
            return;
        }
        helper.assertTrue(NtmNextCompatBridge.INSTANCE.isAvailable(),
                "Expected NtmNextCompatBridge to be active when hbm is loaded");

        Block zirnoxBlock = BuiltInRegistries.BLOCK.getOptional(
                Identifier.fromNamespaceAndPath("hbm", "reactor_zirnox")).orElse(null);
        Block pipeBlock = BuiltInRegistries.BLOCK.getOptional(
                Identifier.fromNamespaceAndPath("hbm", "fluid_pipe")).orElse(null);
        helper.assertTrue(zirnoxBlock != null && pipeBlock != null,
                "Expected hbm:reactor_zirnox and hbm:fluid_pipe to be registered");

        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        // Clean a 15x8x12 test arena above floor y=1.
        for (int dy = 2; dy <= 7; dy++) {
            for (int dz = 0; dz <= 10; dz++) {
                for (int dx = 0; dx <= 14; dx++) {
                    level.setBlock(helper.absolutePos(new BlockPos(dx, dy, dz)),
                            Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                }
            }
        }

        BlockPos srcCorePos = helper.absolutePos(new BlockPos(3, 2, 3));
        try {
            Class<?> cCore = Class.forName("com.hbm.blocks.multiblock.MultiblockCoreBlock");
            Class<?> cPipe = Class.forName("com.hbm.blocks.network.FluidPipeBlock");
            var mPlaceAssembled = cCore.getMethod(
                    "placeAssembled", LevelAccessor.class, BlockPos.class, Direction.class);
            var mOwnerOf = cCore.getMethod("ownerOf", net.minecraft.world.level.Level.class, BlockPos.class);
            var mRetypeNode = cPipe.getMethod("retypeNode", ServerLevel.class, long.class, Fluid.class);
            var mPipeFluidAt = cPipe.getMethod("pipeFluidAt", LevelReader.class, BlockPos.class);

            mPlaceAssembled.invoke(zirnoxBlock, level, srcCorePos, Direction.NORTH);
            BlockPos srcDummyProbe = srcCorePos.offset(1, 0, 0);
            helper.assertTrue(!level.getBlockState(srcDummyProbe).isAir()
                            && mOwnerOf.invoke(null, level, srcDummyProbe) != null,
                    "Placed ZIRNOX dummy cell missing ownerOf index before move at " + srcDummyProbe);

            BlockPos[] srcPipes = {
                    helper.absolutePos(new BlockPos(1, 2, 6)),
                    helper.absolutePos(new BlockPos(2, 2, 6)),
                    helper.absolutePos(new BlockPos(3, 2, 6))
            };
            for (BlockPos p : srcPipes) {
                level.setBlock(p, pipeBlock.defaultBlockState(), Block.UPDATE_ALL);
                mRetypeNode.invoke(null, level, p.asLong(), Fluids.WATER);
                helper.assertTrue(mPipeFluidAt.invoke(null, level, p) == Fluids.WATER,
                        "Pipe fluid setup failed at " + p);
            }

            BlockPos srcMin = helper.absolutePos(new BlockPos(1, 2, 1));
            BlockPos srcMax = helper.absolutePos(new BlockPos(5, 6, 6));
            BlockBox srcBox = BlockBox.between(
                    srcMin.getX(), srcMin.getY(), srcMin.getZ(),
                    srcMax.getX(), srcMax.getY(), srcMax.getZ());

            // 1. Validate fill target rules.
            helper.assertTrue(ModCompatRegistry.validateFillTarget(zirnoxBlock.defaultBlockState(), srcBox).isPresent(),
                    "Expected fill target refusal for MultiblockCoreBlock");
            helper.assertTrue(ModCompatRegistry.validateFillTarget(pipeBlock.defaultBlockState(), srcBox).isEmpty(),
                    "Fluid pipe should be allowed as fill target");

            // 2. Capture with SMART_COPY (default Ctrl+C) -> BlueprintCodec (.indbp) roundtrip, AND
            // capture with FULL_DATA -> CW90 transform -> atomic Move ZIRNOX + typed pipes.
            PalettedVolume<BlockState, CompoundTag> smartCaptured =
                    WorldEditJob.captureSelection(level, srcBox, CopyStrategy.SMART_COPY);
            Blueprint smartBp = BlockStateTransformHelper.toBlueprint(
                    smartCaptured, "LiveZirnoxSmart", "GameTest", CopyStrategy.SMART_COPY);
            byte[] indbpBytes;
            try {
                indbpBytes = BlueprintCodec.write(smartBp);
            } catch (IOException ioEx) {
                helper.fail("BlueprintCodec.write failed for NTM ZIRNOX+pipe: " + ioEx.getMessage());
                return;
            }
            Blueprint smartRead;
            try {
                smartRead = BlueprintCodec.read(indbpBytes);
            } catch (IOException ioEx) {
                helper.fail("BlueprintCodec.read failed for NTM ZIRNOX+pipe: " + ioEx.getMessage());
                return;
            }
            PalettedVolume<BlockState, CompoundTag> smartDecoded = BlockStateTransformHelper.fromBlueprint(smartRead);
            BlockPos relPipe = srcPipes[0].subtract(srcMin);
            CompoundTag roundTrippedPipeTag = smartDecoded.blockEntity(relPipe.getX(), relPipe.getY(), relPipe.getZ());
            helper.assertTrue(roundTrippedPipeTag != null && ModCompatRegistry.hasCompatData(roundTrippedPipeTag),
                    "SMART_COPY .indbp roundtrip dropped non-BE fluid pipe hbm_bulk data");

            PalettedVolume<BlockState, CompoundTag> captured =
                    WorldEditJob.captureSelection(level, srcBox, CopyStrategy.FULL_DATA);
            HorizontalTransform tx = HorizontalTransform.IDENTITY.rotateCw90();
            PalettedVolume<BlockState, CompoundTag> transformed = BlockStateTransformHelper.transformVolume(
                    captured, tx, CopyStrategy.FULL_DATA, level.registryAccess());
            BlockPos destOrigin = helper.absolutePos(new BlockPos(7, 2, 1));
            BlockBox destBox = BlockBox.between(
                    destOrigin.getX(), destOrigin.getY(), destOrigin.getZ(),
                    destOrigin.getX() + transformed.sizeX() - 1,
                    destOrigin.getY() + transformed.sizeY() - 1,
                    destOrigin.getZ() + transformed.sizeZ() - 1);

            AtomicReference<JobOutcome> moveResult = new AtomicReference<>();
            AtomicReference<JobOutcome> undoResult = new AtomicReference<>();
            AtomicReference<JobOutcome> clearFillResult = new AtomicReference<>();
            AtomicReference<JobOutcome> pipeFillWaterResult = new AtomicReference<>();
            AtomicReference<JobOutcome> pipeFillLavaResult = new AtomicReference<>();
            AtomicReference<JobOutcome> pipeFillUndoResult = new AtomicReference<>();

            BlockPos adjacentWaterPipe = helper.absolutePos(new BlockPos(6, 2, 8));
            BlockPos fillPipesMin = helper.absolutePos(new BlockPos(7, 2, 8));
            BlockPos fillPipesMax = helper.absolutePos(new BlockPos(9, 2, 8));
            BlockBox fillPipesBox = BlockBox.between(
                    fillPipesMin.getX(), fillPipesMin.getY(), fillPipesMin.getZ(),
                    fillPipesMax.getX(), fillPipesMax.getY(), fillPipesMax.getZ());

            // Pre-place an adjacent WATER pipe to verify eyedropper compat capture + typed fill connection.
            level.setBlock(adjacentWaterPipe, pipeBlock.defaultBlockState(), Block.UPDATE_ALL);
            mRetypeNode.invoke(null, level, adjacentWaterPipe.asLong(), Fluids.WATER);
            CompoundTag sampledWaterTag = ModCompatRegistry.captureClientFillData(
                    level, adjacentWaterPipe, level.getBlockState(adjacentWaterPipe));
            helper.assertTrue(sampledWaterTag != null && ModCompatRegistry.hasCompatData(sampledWaterTag),
                    "Expected captureClientFillData to capture hbm_bulk fluid from typed pipe");
            CompoundTag sanitizedWaterFill = ModCompatRegistry.sanitizeFillCompatTag(
                    pipeBlock.defaultBlockState(), sampledWaterTag);
            CompoundTag lavaRaw = new CompoundTag();
            CompoundTag lavaBulk = new CompoundTag();
            lavaBulk.putString("fluid", "minecraft:lava");
            lavaRaw.put(NtmNextCompatBridge.BULK_KEY, lavaBulk);
            CompoundTag sanitizedLavaFill = ModCompatRegistry.sanitizeFillCompatTag(
                    pipeBlock.defaultBlockState(), lavaRaw);

            EditTaskScheduler.enqueuePasteOrMove(
                    ExecutionContext.creative(playerId),
                    level,
                    destOrigin,
                    transformed,
                    srcBox,
                    false,
                    false,
                    "gametest ntm live move",
                    (ok, txId, aff, bytes, msg) -> moveResult.set(new JobOutcome(ok, txId, aff, msg)));

            helper.startSequence()
                    .thenWaitUntil(() -> {
                        JobOutcome move = moveResult.get();
                        helper.assertTrue(move != null, "NTM live move did not finish");
                        helper.assertTrue(move.success(), "NTM live move failed: " + move.message());
                        helper.assertTrue(level.getBlockState(srcCorePos).isAir(),
                                "Source ZIRNOX core should be cleared after move");

                        try {
                            helper.assertTrue(mOwnerOf.invoke(null, level, srcDummyProbe) == null,
                                    "Cleared source dummy cell still indexed in MultiblockCoreIndex");
                            BlockPos destCore = findBlockInBox(level, destBox, zirnoxBlock);
                            helper.assertTrue(destCore != null, "Moved ZIRNOX core missing in destination box");
                            BlockPos destDummy = destCore.offset(1, 0, 0);
                            helper.assertTrue(!level.getBlockState(destDummy).isAir(),
                                    "Moved ZIRNOX dummy cell missing at " + destDummy);
                            helper.assertTrue(mOwnerOf.invoke(null, level, destDummy) != null,
                                    "Moved ZIRNOX dummy cell missing MultiblockCoreIndex ownership");

                            int movedWaterPipes = 0;
                            for (int z = destBox.minZ(); z <= destBox.maxZ(); z++) {
                                for (int y = destBox.minY(); y <= destBox.maxY(); y++) {
                                    for (int x = destBox.minX(); x <= destBox.maxX(); x++) {
                                        BlockPos p = new BlockPos(x, y, z);
                                        if (level.getBlockState(p).is(pipeBlock)
                                                && mPipeFluidAt.invoke(null, level, p) == Fluids.WATER) {
                                            movedWaterPipes++;
                                        }
                                    }
                                }
                            }
                            helper.assertTrue(movedWaterPipes == 3,
                                    "Expected 3 moved WATER pipes in destBox, found " + movedWaterPipes);
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        BlockEditRecord moveRec = ServerHistoryStore.find(playerId, move.txId()).orElse(null);
                        helper.assertTrue(moveRec != null, "Missing NTM live move history record");
                        EditTaskScheduler.enqueueReplayBatch(
                                ExecutionContext.creative(playerId),
                                level,
                                List.of(moveRec),
                                true,
                                (ok, txId, aff, bytes, msg) -> undoResult.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome undo = undoResult.get();
                        helper.assertTrue(undo != null, "NTM live undo did not finish");
                        helper.assertTrue(undo.success(), "NTM live undo failed: " + undo.message());
                        helper.assertTrue(level.getBlockState(srcCorePos).is(zirnoxBlock),
                                "Restored ZIRNOX core missing at source");
                        try {
                            helper.assertTrue(mOwnerOf.invoke(null, level, srcDummyProbe) != null,
                                    "Restored ZIRNOX dummy cell lost ownership index on undo");
                            for (BlockPos p : srcPipes) {
                                helper.assertTrue(level.getBlockState(p).is(pipeBlock)
                                                && mPipeFluidAt.invoke(null, level, p) == Fluids.WATER,
                                        "Restored pipe missing fluid on undo at " + p);
                            }
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        // 3. Test Fill replacing live ZIRNOX + pipes cleanly with stone.
                        EditTaskScheduler.enqueueFill(
                                ExecutionContext.creative(playerId),
                                level,
                                srcBox,
                                Blocks.STONE.defaultBlockState(),
                                "gametest ntm clear fill",
                                (ok, txId, aff, bytes, msg) -> clearFillResult.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome fill = clearFillResult.get();
                        helper.assertTrue(fill != null, "NTM clear fill did not finish");
                        helper.assertTrue(fill.success(), "NTM clear fill failed: " + fill.message());
                        helper.assertTrue(level.getBlockState(srcCorePos).is(Blocks.STONE),
                                "ZIRNOX core was not replaced by fill");
                        try {
                            helper.assertTrue(mOwnerOf.invoke(null, level, srcDummyProbe) == null,
                                    "Stale ZIRNOX index remained after fill overwrite");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        // 4. Test typed FluidPipe fill (WATER): fluid preserved, arms connected to neighbor.
                        EditTaskScheduler.enqueueFill(
                                ExecutionContext.creative(playerId),
                                level,
                                fillPipesBox,
                                pipeBlock.defaultBlockState(),
                                sanitizedWaterFill,
                                "gametest ntm typed water pipe fill",
                                (ok, txId, aff, bytes, msg) -> pipeFillWaterResult.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome pipeFill = pipeFillWaterResult.get();
                        helper.assertTrue(pipeFill != null, "NTM water pipe fill did not finish");
                        helper.assertTrue(pipeFill.success(), "NTM water pipe fill failed: " + pipeFill.message());
                        BlockPos midPipe = fillPipesMin.offset(1, 0, 0);
                        BlockState midState = level.getBlockState(midPipe);
                        helper.assertTrue(midState.is(pipeBlock)
                                        && midState.getValue(BlockStateProperties.EAST)
                                        && midState.getValue(BlockStateProperties.WEST),
                                "Expected middle filled water pipe to connect EAST and WEST, got " + midState);
                        BlockState adjState = level.getBlockState(adjacentWaterPipe);
                        helper.assertTrue(adjState.is(pipeBlock) && adjState.getValue(BlockStateProperties.EAST),
                                "Expected adjacent pre-existing water pipe to connect EAST to filled row");
                        try {
                            for (int x = fillPipesBox.minX(); x <= fillPipesBox.maxX(); x++) {
                                BlockPos p = new BlockPos(x, fillPipesBox.minY(), fillPipesBox.minZ());
                                helper.assertTrue(mPipeFluidAt.invoke(null, level, p) == Fluids.WATER,
                                        "Filled pipe missing WATER fluid at " + p);
                            }
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        // 5. Re-type in place with LAVA pipe fill, then test Undo back to WATER.
                        EditTaskScheduler.enqueueFill(
                                ExecutionContext.creative(playerId),
                                level,
                                fillPipesBox,
                                pipeBlock.defaultBlockState(),
                                sanitizedLavaFill,
                                "gametest ntm typed lava pipe refill",
                                (ok, txId, aff, bytes, msg) -> pipeFillLavaResult.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome lavaFill = pipeFillLavaResult.get();
                        helper.assertTrue(lavaFill != null, "NTM lava pipe refill did not finish");
                        helper.assertTrue(lavaFill.success(), "NTM lava pipe refill failed: " + lavaFill.message());
                        try {
                            for (int x = fillPipesBox.minX(); x <= fillPipesBox.maxX(); x++) {
                                BlockPos p = new BlockPos(x, fillPipesBox.minY(), fillPipesBox.minZ());
                                helper.assertTrue(mPipeFluidAt.invoke(null, level, p) == Fluids.LAVA,
                                        "Refilled pipe missing LAVA fluid at " + p);
                            }
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }
                        BlockEditRecord lavaRec = ServerHistoryStore.find(playerId, lavaFill.txId()).orElse(null);
                        helper.assertTrue(lavaRec != null, "Missing lava pipe refill history record");
                        EditTaskScheduler.enqueueReplayBatch(
                                ExecutionContext.creative(playerId),
                                level,
                                List.of(lavaRec),
                                true,
                                (ok, txId, aff, bytes, msg) -> pipeFillUndoResult.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome undo = pipeFillUndoResult.get();
                        helper.assertTrue(undo != null, "NTM lava pipe refill undo did not finish");
                        helper.assertTrue(undo.success(), "NTM lava pipe refill undo failed: " + undo.message());
                        try {
                            for (int x = fillPipesBox.minX(); x <= fillPipesBox.maxX(); x++) {
                                BlockPos p = new BlockPos(x, fillPipesBox.minY(), fillPipesBox.minZ());
                                helper.assertTrue(mPipeFluidAt.invoke(null, level, p) == Fluids.WATER,
                                        "Pipe fluid did not revert to WATER on undo at " + p);
                            }
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }
                        ServerHistoryStore.clearPlayer(playerId);
                    })
                    .thenSucceed();
        } catch (ReflectiveOperationException e) {
            helper.fail("Reflection setup for NTM live GameTest failed: " + e);
        }
    }

    private static void ntmNextLiveRbmkCompat(GameTestHelper helper) {
        if (!ModList.get().isLoaded("hbm")) {
            helper.succeed();
            return;
        }
        helper.assertTrue(NtmNextCompatBridge.INSTANCE.isAvailable(),
                "Expected NtmNextCompatBridge active for RBMK test");

        Block fuelRodBlock = BuiltInRegistries.BLOCK.getOptional(
                Identifier.fromNamespaceAndPath("hbm", "rbmk_fuel_rod")).orElse(null);
        Block boilerBlock = BuiltInRegistries.BLOCK.getOptional(
                Identifier.fromNamespaceAndPath("hbm", "rbmk_boiler")).orElse(null);
        helper.assertTrue(fuelRodBlock != null && boilerBlock != null,
                "Expected hbm:rbmk_fuel_rod and hbm:rbmk_boiler to be registered");

        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        try {
            Class<?> cCore = Class.forName("com.hbm.blocks.multiblock.MultiblockCoreBlock");
            Class<?> cRbmkParams = Class.forName("com.hbm.blockentity.machine.rbmk.RbmkParams");
            int aboveCore = (int) cRbmkParams.getMethod("heightAboveCore").invoke(null);
            var mPlaceAssembled = cCore.getMethod(
                    "placeAssembled", LevelAccessor.class, BlockPos.class, Direction.class);
            var mOwnerOf = cCore.getMethod("ownerOf", net.minecraft.world.level.Level.class, BlockPos.class);

            int maxDy = aboveCore + 3;
            for (int dy = 2; dy <= maxDy; dy++) {
                for (int dz = 0; dz <= 8; dz++) {
                    for (int dx = 0; dx <= 10; dx++) {
                        level.setBlock(helper.absolutePos(new BlockPos(dx, dy, dz)),
                                Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                    }
                }
            }

            BlockPos rodCore = helper.absolutePos(new BlockPos(1, 2, 1));
            BlockPos boilerCore = helper.absolutePos(new BlockPos(2, 2, 1));
            mPlaceAssembled.invoke(fuelRodBlock, level, rodCore, Direction.NORTH);
            mPlaceAssembled.invoke(boilerBlock, level, boilerCore, Direction.NORTH);

            helper.assertTrue(mOwnerOf.invoke(null, level, rodCore.above(1)) != null
                            && mOwnerOf.invoke(null, level, rodCore.above(aboveCore)) != null,
                    "Placed RBMK fuel rod cells missing ownerOf index");

            BlockBox srcBox = BlockBox.between(
                    rodCore.getX(), rodCore.getY(), rodCore.getZ(),
                    boilerCore.getX(), rodCore.getY() + aboveCore, boilerCore.getZ());

            // 1. Refuse fill targeting RBMK column blocks.
            helper.assertTrue(ModCompatRegistry.validateFillTarget(fuelRodBlock.defaultBlockState(), srcBox).isPresent(),
                    "Expected fill target refusal for RBMK column");

            // 2. Capture SMART_COPY & FULL_DATA and verify Copy+Paste preserves BE + MenuProvider + ownerOf.
            PalettedVolume<BlockState, CompoundTag> copied =
                    WorldEditJob.captureSelection(level, srcBox, CopyStrategy.SMART_COPY);
            BlockPos copyDest = helper.absolutePos(new BlockPos(5, 2, 1));
            BlockPos copyRodCore = copyDest;
            BlockPos copyBoilerCore = copyDest.offset(1, 0, 0);

            AtomicReference<JobOutcome> copyPasteRes = new AtomicReference<>();
            AtomicReference<JobOutcome> moveRes = new AtomicReference<>();
            AtomicReference<JobOutcome> undoRes = new AtomicReference<>();

            EditTaskScheduler.enqueuePasteOrMove(
                    ExecutionContext.creative(playerId),
                    level,
                    copyDest,
                    copied,
                    null,
                    false,
                    false,
                    "gametest rbmk copy paste",
                    (ok, txId, aff, bytes, msg) -> copyPasteRes.set(new JobOutcome(ok, txId, aff, msg)));

            BlockPos moveDest = helper.absolutePos(new BlockPos(5, 2, 5));
            BlockBox movedSrcBox = BlockBox.between(
                    copyDest.getX(), copyDest.getY(), copyDest.getZ(),
                    copyBoilerCore.getX(), copyDest.getY() + aboveCore, copyBoilerCore.getZ());

            helper.startSequence()
                    .thenWaitUntil(() -> {
                        JobOutcome res = copyPasteRes.get();
                        helper.assertTrue(res != null, "RBMK copy+paste did not finish");
                        helper.assertTrue(res.success(), "RBMK copy+paste failed: " + res.message());
                        helper.assertTrue(level.getBlockState(copyRodCore).is(fuelRodBlock)
                                        && level.getBlockEntity(copyRodCore) instanceof net.minecraft.world.MenuProvider,
                                "Pasted RBMK fuel rod missing live MenuProvider BE at " + copyRodCore);
                        helper.assertTrue(level.getBlockState(copyBoilerCore).is(boilerBlock)
                                        && level.getBlockEntity(copyBoilerCore) instanceof net.minecraft.world.MenuProvider,
                                "Pasted RBMK boiler missing live MenuProvider BE at " + copyBoilerCore);
                        helper.assertTrue(level.getBlockEntity(copyRodCore.above(1)) == null
                                        && level.getBlockState(copyRodCore.above(aboveCore)).is(fuelRodBlock),
                                "Pasted RBMK upper column cells invalid");
                        try {
                            helper.assertTrue(mOwnerOf.invoke(null, level, copyRodCore.above(1)) != null
                                            && mOwnerOf.invoke(null, level, copyRodCore.above(aboveCore)) != null
                                            && mOwnerOf.invoke(null, level, copyBoilerCore.above(aboveCore)) != null,
                                    "Pasted RBMK upper cells lost MultiblockCoreIndex ownership (GUI blocked)");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        // 3. Capture FULL_DATA from pasted copy and Move CW90.
                        PalettedVolume<BlockState, CompoundTag> moveVol = BlockStateTransformHelper.transformVolume(
                                WorldEditJob.captureSelection(level, movedSrcBox, CopyStrategy.FULL_DATA),
                                HorizontalTransform.IDENTITY.rotateCw90(),
                                CopyStrategy.FULL_DATA,
                                level.registryAccess());
                        EditTaskScheduler.enqueuePasteOrMove(
                                ExecutionContext.creative(playerId),
                                level,
                                moveDest,
                                moveVol,
                                movedSrcBox,
                                false,
                                false,
                                "gametest rbmk move cw90",
                                (ok, txId, aff, bytes, msg) -> moveRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome mv = moveRes.get();
                        helper.assertTrue(mv != null, "RBMK move did not finish");
                        helper.assertTrue(mv.success(), "RBMK move failed: " + mv.message());
                        helper.assertTrue(level.getBlockState(copyRodCore).isAir()
                                        && level.getBlockState(copyRodCore.above(aboveCore)).isAir(),
                                "Cleared RBMK source column not air after move");

                        BlockBox moveDestBox = BlockBox.between(
                                moveDest.getX(), moveDest.getY(), moveDest.getZ(),
                                moveDest.getX() + 1, moveDest.getY() + aboveCore, moveDest.getZ() + 1);
                        BlockPos movedRodCore = findBlockInBox(level, moveDestBox, fuelRodBlock);
                        BlockPos movedBoilerCore = findBlockInBox(level, moveDestBox, boilerBlock);
                        helper.assertTrue(movedRodCore != null
                                        && movedRodCore.getY() == moveDest.getY()
                                        && level.getBlockEntity(movedRodCore) instanceof net.minecraft.world.MenuProvider,
                                "Moved RBMK fuel rod missing MenuProvider BE");
                        helper.assertTrue(movedBoilerCore != null
                                        && movedBoilerCore.getY() == moveDest.getY()
                                        && level.getBlockEntity(movedBoilerCore) instanceof net.minecraft.world.MenuProvider,
                                "Moved RBMK boiler missing MenuProvider BE");
                        try {
                            helper.assertTrue(mOwnerOf.invoke(null, level, copyRodCore.above(1)) == null,
                                    "Cleared RBMK source index still present");
                            helper.assertTrue(mOwnerOf.invoke(null, level, movedRodCore.above(1)) != null
                                            && mOwnerOf.invoke(null, level, movedRodCore.above(aboveCore)) != null,
                                    "Moved RBMK cells missing ownerOf index");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        BlockEditRecord mvRec = ServerHistoryStore.find(playerId, mv.txId()).orElse(null);
                        helper.assertTrue(mvRec != null, "Missing RBMK move history record");
                        EditTaskScheduler.enqueueReplayBatch(
                                ExecutionContext.creative(playerId),
                                level,
                                List.of(mvRec),
                                true,
                                (ok, txId, aff, bytes, msg) -> undoRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome undo = undoRes.get();
                        helper.assertTrue(undo != null, "RBMK move undo did not finish");
                        helper.assertTrue(undo.success(), "RBMK move undo failed: " + undo.message());
                        helper.assertTrue(level.getBlockState(copyRodCore).is(fuelRodBlock)
                                        && level.getBlockEntity(copyRodCore) instanceof net.minecraft.world.MenuProvider,
                                "Undone RBMK fuel rod missing MenuProvider BE");
                        try {
                            helper.assertTrue(mOwnerOf.invoke(null, level, copyRodCore.above(aboveCore)) != null,
                                    "Undone RBMK fuel rod top cell missing ownerOf index");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }
                        ServerHistoryStore.clearPlayer(playerId);
                    })
                    .thenSucceed();
        } catch (ReflectiveOperationException e) {
            helper.fail("Reflection setup for RBMK GameTest failed: " + e);
        }
    }

    private static void ntmNextLiveCompressorInventoryAndUndo(GameTestHelper helper) {
        if (!ModList.get().isLoaded("hbm")) {
            helper.succeed();
            return;
        }
        Block compressorBlock = BuiltInRegistries.BLOCK.getOptional(
                Identifier.fromNamespaceAndPath("hbm", "machine_compressor")).orElse(null);
        Item upgradeItem = BuiltInRegistries.ITEM.getOptional(
                Identifier.fromNamespaceAndPath("hbm", "upgrade_speed_1")).orElse(Items.REDSTONE);
        Item batteryItem = BuiltInRegistries.ITEM.getOptional(
                Identifier.fromNamespaceAndPath("hbm", "battery_creative")).orElse(Items.COPPER_INGOT);
        Item fluidIdItem = BuiltInRegistries.ITEM.getOptional(
                Identifier.fromNamespaceAndPath("hbm", "fluid_identifier_multi")).orElse(Items.IRON_INGOT);
        helper.assertTrue(compressorBlock != null, "Expected hbm:machine_compressor to be registered");

        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        for (int dy = 2; dy <= 10; dy++) {
            for (int dz = 0; dz <= 14; dz++) {
                for (int dx = 0; dx <= 20; dx++) {
                    level.setBlock(helper.absolutePos(new BlockPos(dx, dy, dz)),
                            Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                }
            }
        }

        BlockPos srcCorePos = helper.absolutePos(new BlockPos(3, 2, 3));
        BlockPos copyDest = helper.absolutePos(new BlockPos(10, 2, 1));
        BlockPos smartDest = helper.absolutePos(new BlockPos(10, 2, 8));
        BlockPos moveDest = helper.absolutePos(new BlockPos(1, 2, 8));

        try {
            Class<?> cCore = Class.forName("com.hbm.blocks.multiblock.MultiblockCoreBlock");
            Class<?> cSurface = Class.forName("com.hbm.blocks.multiblock.MultiblockSurface");
            Class<?> cCompressorBe = Class.forName("com.hbm.blockentity.machine.PneumaticCompressorBlockEntity");
            Class<?> cTank = Class.forName("com.hbm.inventory.fluid.tank.FluidTankNTM");

            var mPlaceAssembled = cCore.getMethod(
                    "placeAssembled", LevelAccessor.class, BlockPos.class, Direction.class);
            var mOwnerOf = cCore.getMethod("ownerOf", net.minecraft.world.level.Level.class, BlockPos.class);
            var mRigidBlocks = cSurface.getMethod(
                    "rigidStructureBlocks", net.minecraft.world.level.Level.class, BlockPos.class);
            var fPower = cCompressorBe.getField("power");
            var fTanks = cCompressorBe.getField("tanks");
            var mWithPressure = cTank.getMethod("withPressure", int.class);
            var mSetTankType = cTank.getMethod("setTankType", Fluid.class);
            var mSetFill = cTank.getMethod("setFill", long.class);
            var mGetFill = cTank.getMethod("getFill");
            var mGetPressure = cTank.getMethod("getPressure");

            mPlaceAssembled.invoke(compressorBlock, level, srcCorePos, Direction.NORTH);
            @SuppressWarnings("unchecked")
            List<BlockPos> initialFootprint = (List<BlockPos>) mRigidBlocks.invoke(null, level, srcCorePos);
            helper.assertTrue(initialFootprint.size() > 1,
                    "Expected assembled compressor footprint to have dummy cells, got " + initialFootprint.size());

            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos p : initialFootprint) {
                minX = Math.min(minX, p.getX());
                minY = Math.min(minY, p.getY());
                minZ = Math.min(minZ, p.getZ());
                maxX = Math.max(maxX, p.getX());
                maxY = Math.max(maxY, p.getY());
                maxZ = Math.max(maxZ, p.getZ());
            }
            BlockBox srcBox = BlockBox.between(minX, minY, minZ, maxX, maxY, maxZ);
            BlockPos overlapDest = new BlockPos(minX + 1, minY, minZ);
            BlockPos srcCoreRel = srcCorePos.subtract(new BlockPos(minX, minY, minZ));
            List<BlockPos> dummyOffsets = new ArrayList<>();
            for (BlockPos p : initialFootprint) {
                if (!p.equals(srcCorePos)) {
                    dummyOffsets.add(p.subtract(srcCorePos));
                }
            }

            BlockEntity srcBe = level.getBlockEntity(srcCorePos);
            helper.assertTrue(cCompressorBe.isInstance(srcBe), "Expected PneumaticCompressorBlockEntity at " + srcCorePos);
            ItemStack fluidIdStack = new ItemStack(fluidIdItem, 1);
            Class<?> cRegHandle = Class.forName("com.hbm.registration.RegistryHandle");
            Class<?> cDataComps = Class.forName("com.hbm.items.ModDataComponents");
            Class<?> cFluidIdData = Class.forName("com.hbm.items.machine.FluidIdentifierData");
            Object compHolder = cDataComps.getField("FLUID_IDENTIFIER").get(null);
            @SuppressWarnings("unchecked")
            var compType = (net.minecraft.core.component.DataComponentType<Object>)
                    cRegHandle.getMethod("get").invoke(compHolder);
            Object waterIdData = cFluidIdData.getConstructor(Fluid.class, Fluid.class)
                    .newInstance(Fluids.WATER, Fluids.EMPTY);
            fluidIdStack.set(compType, waterIdData);
            Container srcContainer = (Container) srcBe;
            srcContainer.setItem(0, fluidIdStack);
            srcContainer.setItem(1, new ItemStack(batteryItem, 1));
            srcContainer.setItem(2, new ItemStack(upgradeItem, 1));
            fPower.setLong(srcBe, 75_000L);
            Object[] srcTanks = (Object[]) fTanks.get(srcBe);
            mWithPressure.invoke(srcTanks[0], 1);
            mSetTankType.invoke(srcTanks[0], Fluids.WATER);
            mSetFill.invoke(srcTanks[0], 500L);
            mWithPressure.invoke(srcTanks[1], 2);
            mSetTankType.invoke(srcTanks[1], Fluids.WATER);
            mSetFill.invoke(srcTanks[1], 8_000L);
            srcBe.setChanged();

            Runnable assertCompressorFullState = () -> {
                // Reused per-target via explicit call below.
            };
            assertCompressorFullState.run();

            PalettedVolume<BlockState, CompoundTag> fullVol =
                    WorldEditJob.captureSelection(level, srcBox, CopyStrategy.FULL_DATA);
            PalettedVolume<BlockState, CompoundTag> smartVol =
                    WorldEditJob.captureSelection(level, srcBox, CopyStrategy.SMART_COPY);

            AtomicReference<JobOutcome> fullPasteRes = new AtomicReference<>();
            AtomicReference<JobOutcome> smartPasteRes = new AtomicReference<>();
            AtomicReference<JobOutcome> moveRes = new AtomicReference<>();
            AtomicReference<JobOutcome> undoMoveRes = new AtomicReference<>();
            AtomicReference<JobOutcome> overlapMoveRes = new AtomicReference<>();
            AtomicReference<JobOutcome> undoOverlapRes = new AtomicReference<>();
            AtomicReference<JobOutcome> partialMoveRes = new AtomicReference<>();
            AtomicReference<JobOutcome> undoPartialRes = new AtomicReference<>();

            EditTaskScheduler.enqueuePasteOrMove(
                    ExecutionContext.creative(playerId),
                    level,
                    copyDest,
                    fullVol,
                    null,
                    false,
                    false,
                    "gametest compressor full copy",
                    (ok, txId, aff, bytes, msg) -> fullPasteRes.set(new JobOutcome(ok, txId, aff, msg)));

            helper.startSequence()
                    .thenWaitUntil(() -> {
                        JobOutcome res = fullPasteRes.get();
                        helper.assertTrue(res != null, "FULL_DATA compressor paste did not finish");
                        helper.assertTrue(res.success(), "FULL_DATA compressor paste failed: " + res.message());

                        BlockPos pastedCore = copyDest.offset(srcCoreRel);
                        try {
                            assertCompressorIntact(helper, level, pastedCore, compressorBlock,
                                    fluidIdItem, batteryItem, upgradeItem, dummyOffsets,
                                    mOwnerOf, fPower, fTanks, mGetFill, mGetPressure, "FULL_DATA copy");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        EditTaskScheduler.enqueuePasteOrMove(
                                ExecutionContext.creative(playerId),
                                level,
                                smartDest,
                                smartVol,
                                null,
                                false,
                                false,
                                "gametest compressor smart copy",
                                (ok, txId, aff, bytes, msg) -> smartPasteRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome res = smartPasteRes.get();
                        helper.assertTrue(res != null, "SMART_COPY compressor paste did not finish");
                        helper.assertTrue(res.success(), "SMART_COPY compressor paste failed: " + res.message());

                        BlockPos smartCore = smartDest.offset(srcCoreRel);
                        BlockEntity be = level.getBlockEntity(smartCore);
                        helper.assertTrue(be instanceof Container c
                                        && c.getItem(0).isEmpty()
                                        && c.getItem(1).isEmpty()
                                        && c.getItem(2).isEmpty(),
                                "Expected SMART_COPY to strip machine inventory items");
                        try {
                            helper.assertTrue(mOwnerOf.invoke(null, level, smartCore.offset(dummyOffsets.getFirst())) != null,
                                    "SMART_COPY compressor dummy cell missing ownerOf");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        // 3. Disjoint Move + Undo
                        EditTaskScheduler.enqueuePasteOrMove(
                                ExecutionContext.creative(playerId),
                                level,
                                moveDest,
                                fullVol,
                                srcBox,
                                false,
                                false,
                                "gametest compressor disjoint move",
                                (ok, txId, aff, bytes, msg) -> moveRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome res = moveRes.get();
                        helper.assertTrue(res != null, "Disjoint compressor move did not finish");
                        helper.assertTrue(res.success(), "Disjoint compressor move failed: " + res.message());

                        BlockPos movedCore = moveDest.offset(srcCoreRel);
                        try {
                            assertCompressorIntact(helper, level, movedCore, compressorBlock,
                                    fluidIdItem, batteryItem, upgradeItem, dummyOffsets,
                                    mOwnerOf, fPower, fTanks, mGetFill, mGetPressure, "disjoint move dest");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        BlockEditRecord rec = ServerHistoryStore.find(playerId, res.txId()).orElse(null);
                        helper.assertTrue(rec != null, "Missing disjoint compressor move record");
                        EditTaskScheduler.enqueueReplayBatch(
                                ExecutionContext.creative(playerId),
                                level,
                                List.of(rec),
                                true,
                                (ok, txId, aff, bytes, msg) -> undoMoveRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome res = undoMoveRes.get();
                        helper.assertTrue(res != null, "Disjoint compressor move undo did not finish");
                        helper.assertTrue(res.success(), "Disjoint compressor move undo failed: " + res.message());
                        try {
                            assertCompressorIntact(helper, level, srcCorePos, compressorBlock,
                                    fluidIdItem, batteryItem, upgradeItem, dummyOffsets,
                                    mOwnerOf, fPower, fTanks, mGetFill, mGetPressure, "disjoint move undo");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        // 4. Overlapping Move (+1 X, so srcBox overlaps destBox) + Undo
                        PalettedVolume<BlockState, CompoundTag> overlapVol =
                                WorldEditJob.captureSelection(level, srcBox, CopyStrategy.FULL_DATA);
                        EditTaskScheduler.enqueuePasteOrMove(
                                ExecutionContext.creative(playerId),
                                level,
                                overlapDest,
                                overlapVol,
                                srcBox,
                                false,
                                false,
                                "gametest compressor overlap move",
                                (ok, txId, aff, bytes, msg) -> overlapMoveRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome res = overlapMoveRes.get();
                        helper.assertTrue(res != null, "Overlap compressor move did not finish");
                        helper.assertTrue(res.success(), "Overlap compressor move failed: " + res.message());
                        BlockPos movedCore = overlapDest.offset(srcCoreRel);
                        try {
                            assertCompressorIntact(helper, level, movedCore, compressorBlock,
                                    fluidIdItem, batteryItem, upgradeItem, dummyOffsets,
                                    mOwnerOf, fPower, fTanks, mGetFill, mGetPressure, "overlap move dest");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        BlockEditRecord rec = ServerHistoryStore.find(playerId, res.txId()).orElse(null);
                        helper.assertTrue(rec != null, "Missing overlap compressor move record");
                        EditTaskScheduler.enqueueReplayBatch(
                                ExecutionContext.creative(playerId),
                                level,
                                List.of(rec),
                                true,
                                (ok, txId, aff, bytes, msg) -> undoOverlapRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome res = undoOverlapRes.get();
                        helper.assertTrue(res != null, "Overlap compressor move undo did not finish");
                        helper.assertTrue(res.success(), "Overlap compressor move undo failed: " + res.message());
                        try {
                            assertCompressorIntact(helper, level, srcCorePos, compressorBlock,
                                    fluidIdItem, batteryItem, upgradeItem, dummyOffsets,
                                    mOwnerOf, fPower, fTanks, mGetFill, mGetPressure, "overlap move undo");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }

                        // 5. Partial selection around core (1x1x1 core-only move, leaving dummy cells outside clearSourceBox) + Undo
                        BlockBox coreOnlyBox = BlockBox.between(
                                srcCorePos.getX(), srcCorePos.getY(), srcCorePos.getZ(),
                                srcCorePos.getX(), srcCorePos.getY(), srcCorePos.getZ());
                        PalettedVolume<BlockState, CompoundTag> partialVol =
                                WorldEditJob.captureSelection(level, coreOnlyBox, CopyStrategy.FULL_DATA);
                        EditTaskScheduler.enqueuePasteOrMove(
                                ExecutionContext.creative(playerId),
                                level,
                                moveDest,
                                partialVol,
                                coreOnlyBox,
                                false,
                                false,
                                "gametest compressor partial move",
                                (ok, txId, aff, bytes, msg) -> partialMoveRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome res = partialMoveRes.get();
                        helper.assertTrue(res != null, "Partial compressor move did not finish");
                        helper.assertTrue(res.success(), "Partial compressor move failed: " + res.message());

                        BlockEditRecord rec = ServerHistoryStore.find(playerId, res.txId()).orElse(null);
                        helper.assertTrue(rec != null, "Missing partial compressor move record");
                        EditTaskScheduler.enqueueReplayBatch(
                                ExecutionContext.creative(playerId),
                                level,
                                List.of(rec),
                                true,
                                (ok, txId, aff, bytes, msg) -> undoPartialRes.set(new JobOutcome(ok, txId, aff, msg)));
                    })
                    .thenWaitUntil(() -> {
                        JobOutcome res = undoPartialRes.get();
                        helper.assertTrue(res != null, "Partial compressor move undo did not finish");
                        helper.assertTrue(res.success(), "Partial compressor move undo failed: " + res.message());
                        try {
                            assertCompressorIntact(helper, level, srcCorePos, compressorBlock,
                                    fluidIdItem, batteryItem, upgradeItem, dummyOffsets,
                                    mOwnerOf, fPower, fTanks, mGetFill, mGetPressure, "partial move undo");
                        } catch (ReflectiveOperationException e) {
                            throw new RuntimeException(e);
                        }
                        assertNoItemDrops(helper, level, BlockBox.between(
                                helper.absolutePos(new BlockPos(0, 2, 0)).getX(),
                                helper.absolutePos(new BlockPos(0, 2, 0)).getY(),
                                helper.absolutePos(new BlockPos(0, 2, 0)).getZ(),
                                helper.absolutePos(new BlockPos(20, 10, 14)).getX(),
                                helper.absolutePos(new BlockPos(20, 10, 14)).getY(),
                                helper.absolutePos(new BlockPos(20, 10, 14)).getZ()),
                                "across compressor copy/move/undo tests");
                        ServerHistoryStore.clearPlayer(playerId);
                    })
                    .thenSucceed();
        } catch (ReflectiveOperationException e) {
            helper.fail("Reflection setup for Compressor GameTest failed: " + e);
        }
    }

    private static void assertCompressorIntact(
            GameTestHelper helper,
            ServerLevel level,
            BlockPos corePos,
            Block compressorBlock,
            Item fluidIdItem,
            Item batteryItem,
            Item upgradeItem,
            List<BlockPos> dummyOffsets,
            java.lang.reflect.Method mOwnerOf,
            java.lang.reflect.Field fPower,
            java.lang.reflect.Field fTanks,
            java.lang.reflect.Method mGetFill,
            java.lang.reflect.Method mGetPressure,
            String phase) throws ReflectiveOperationException {
        helper.assertTrue(level.getBlockState(corePos).is(compressorBlock),
                phase + ": missing compressor core block at " + corePos);
        BlockEntity be = level.getBlockEntity(corePos);
        helper.assertTrue(be != null && !be.isRemoved(),
                phase + ": missing or removed BE at " + corePos);
        helper.assertTrue(be instanceof net.minecraft.world.MenuProvider menu
                        && be instanceof Container,
                phase + ": BE is not MenuProvider+Container at " + corePos);

        Container c = (Container) be;
        helper.assertTrue(c.getItem(0).is(fluidIdItem),
                phase + ": slot 0 fluid_identifier lost (got " + c.getItem(0) + ")");
        helper.assertTrue(c.getItem(1).is(batteryItem),
                phase + ": slot 1 battery lost (got " + c.getItem(1) + ")");
        helper.assertTrue(c.getItem(2).is(upgradeItem),
                phase + ": slot 2 upgrade module lost (got " + c.getItem(2) + ")");

        long power = fPower.getLong(be);
        helper.assertTrue(power >= 75_000L && power <= 100_000L,
                phase + ": expected power in [75000, 100000], got " + power);
        Object[] tanks = (Object[]) fTanks.get(be);
        int pressure = ((Number) mGetPressure.invoke(tanks[0])).intValue();
        long fill = ((Number) mGetFill.invoke(tanks[1])).longValue();
        helper.assertTrue(pressure == 1 && fill == 8_000L,
                phase + ": expected tank0 pressure=1 & tank1 fill=8000, got pressure=" + pressure + " fill=" + fill);

        for (BlockPos offset : dummyOffsets) {
            BlockPos dummyPos = corePos.offset(offset);
            helper.assertTrue(!level.getBlockState(dummyPos).isAir(),
                    phase + ": dummy cell air at " + dummyPos);
            Object owner = mOwnerOf.invoke(null, level, dummyPos);
            helper.assertTrue(owner != null,
                    phase + ": MultiblockCoreBlock.ownerOf returned null at dummy cell " + dummyPos
                            + " (right-click GUI would fail until relog!)");
        }
    }

    private static BlockPos findBlockInBox(ServerLevel level, BlockBox box, Block target) {
        for (int y = box.minY(); y <= box.maxY(); y++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int x = box.minX(); x <= box.maxX(); x++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (level.getBlockState(p).is(target)) {
                        return p;
                    }
                }
            }
        }
        return null;
    }

    private static void setSingleChestItem(ServerLevel level, BlockPos pos, Item item, int count) {
        if (level.getBlockEntity(pos) instanceof Container container) {
            container.setItem(0, new ItemStack(item, count));
            container.setChanged();
        }
    }

    private static void assertChestItemCount(
            GameTestHelper helper, ServerLevel level, BlockPos pos, Item expectedItem, int expectedCount) {
        if (!(level.getBlockEntity(pos) instanceof Container container)) {
            helper.fail("Missing container at " + pos);
            return;
        }
        ItemStack stack = container.getItem(0);
        helper.assertTrue(stack.is(expectedItem) && stack.getCount() == expectedCount,
                "Expected " + expectedCount + "x " + expectedItem + " at " + pos
                        + ", got " + stack.getCount() + "x " + stack.getItem());
    }

    private static void assertNoItemDrops(
            GameTestHelper helper, ServerLevel level, BlockBox region, String context) {
        AABB bounds = new AABB(
                region.minX() - 4.0, region.minY() - 4.0, region.minZ() - 4.0,
                region.maxX() + 5.0, region.maxY() + 5.0, region.maxZ() + 5.0);
        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, bounds);
        helper.assertTrue(drops.isEmpty(),
                "Expected 0 item drops " + context + ", found " + drops.size());
    }

    private static void sparseBlocksAndNtmPipeRouteUndo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ExecutionContext ctx = ExecutionContext.creative(playerId);
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));

        BlockPos obstacle = origin.offset(2, 0, 0);
        level.setBlock(obstacle, Blocks.GRANITE.defaultBlockState(), Block.UPDATE_ALL);

        List<BlockPos> route = List.of(
                origin,
                origin.offset(1, 0, 0),
                obstacle,
                origin.offset(2, 0, 1),
                origin.offset(2, 0, 2));

        AtomicReference<JobOutcome> nonForceRef = new AtomicReference<>();
        EditTaskScheduler.enqueueSparseBlocks(ctx, level, route, Blocks.STONE.defaultBlockState(),
                null, false, "sparse-nonforce",
                (ok, txId, aff, bytes, msg) -> nonForceRef.set(new JobOutcome(ok, txId, aff, msg)));

        AtomicReference<JobOutcome> undo1Ref = new AtomicReference<>();
        AtomicReference<JobOutcome> forceRef = new AtomicReference<>();
        AtomicReference<JobOutcome> undo2Ref = new AtomicReference<>();
        AtomicReference<JobOutcome> ntmRef = new AtomicReference<>();
        AtomicReference<JobOutcome> ntmUndoRef = new AtomicReference<>();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(nonForceRef.get() != null, "non-force sparse job finish"))
                .thenExecute(() -> {
                    helper.assertTrue(nonForceRef.get().success(), "non-force sparse failed");
                    helper.assertTrue(level.getBlockState(origin).is(Blocks.STONE), "origin should be stone");
                    helper.assertTrue(level.getBlockState(obstacle).is(Blocks.GRANITE),
                            "non-force should preserve existing granite obstacle");
                    helper.assertTrue(level.getBlockState(origin.offset(2, 0, 2)).is(Blocks.STONE),
                            "route end should be stone");

                    BlockEditRecord rec = ServerHistoryStore.find(playerId, nonForceRef.get().txId()).orElseThrow();
                    helper.assertTrue(rec.touchedPositions() != null && rec.touchedPositions().length == 5,
                            "sparse record should retain touchedPositions");
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, bytes, msg) -> undo1Ref.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(undo1Ref.get() != null, "sparse undo1 finish"))
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(origin).isAir(), "undo should clear origin");
                    helper.assertTrue(level.getBlockState(obstacle).is(Blocks.GRANITE), "obstacle intact after undo");
                    EditTaskScheduler.enqueueSparseBlocks(ctx, level, route, Blocks.STONE.defaultBlockState(),
                            null, true, "sparse-force",
                            (ok, txId, aff, bytes, msg) -> forceRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(forceRef.get() != null, "force sparse job finish"))
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(obstacle).is(Blocks.STONE),
                            "forcePlace=true should overwrite granite");
                    BlockEditRecord rec = ServerHistoryStore.find(playerId, forceRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, bytes, msg) -> undo2Ref.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(undo2Ref.get() != null, "force sparse undo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(obstacle).is(Blocks.GRANITE),
                            "undo of forcePlace should restore granite");
                    if (!ModList.get().isLoaded("hbm")) {
                        ServerHistoryStore.clearPlayer(playerId);
                        helper.succeed();
                        return;
                    }
                    try {
                        Block fluidPipe = BuiltInRegistries.BLOCK.getValue(
                                Identifier.fromNamespaceAndPath("hbm", "fluid_pipe"));
                        BlockPos seedPos = origin.offset(0, 2, 0);
                        level.setBlock(seedPos, fluidPipe.defaultBlockState(), Block.UPDATE_ALL);
                        Class<?> cPipe = Class.forName("com.hbm.blocks.network.FluidPipeBlock");
                        var mRetypeNode = cPipe.getMethod("retypeNode", ServerLevel.class, long.class, Fluid.class);
                        mRetypeNode.invoke(null, level, seedPos.asLong(), Fluids.WATER);

                        CompoundTag clientTag = ModCompatRegistry.captureClientFillData(
                                level, seedPos, level.getBlockState(seedPos));
                        CompoundTag serverTag = ModCompatRegistry.sanitizeFillCompatTag(
                                fluidPipe.defaultBlockState(), clientTag);
                        level.setBlock(seedPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);

                        List<BlockPos> pipeRoute = List.of(
                                origin.offset(0, 2, 0),
                                origin.offset(1, 2, 0),
                                origin.offset(2, 2, 0),
                                origin.offset(2, 2, 1));
                        EditTaskScheduler.enqueueSparseBlocks(ctx, level, pipeRoute,
                                fluidPipe.defaultBlockState(), serverTag, false, "ntm-pipe-route",
                                (ok, txId, aff, bytes, msg) -> ntmRef.set(new JobOutcome(ok, txId, aff, msg)));
                    } catch (Throwable t) {
                        helper.fail("Failed NTM pipe route setup: " + t);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(!ModList.get().isLoaded("hbm") || ntmRef.get() != null,
                        "NTM pipe route finish"))
                .thenExecute(() -> {
                    if (!ModList.get().isLoaded("hbm")) {
                        return;
                    }
                    try {
                        Class<?> cPipe = Class.forName("com.hbm.blocks.network.FluidPipeBlock");
                        var mPipeFluidAt = cPipe.getMethod("pipeFluidAt", LevelReader.class, BlockPos.class);
                        BlockPos corner = origin.offset(2, 2, 0);
                        Fluid cornerFluid = (Fluid) mPipeFluidAt.invoke(null, level, corner);
                        helper.assertTrue(cornerFluid == Fluids.WATER,
                                "Expected WATER at routed pipe corner, got " + cornerFluid);
                        BlockEditRecord rec = ServerHistoryStore.find(playerId, ntmRef.get().txId()).orElseThrow();
                        EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                                (ok, txId, aff, bytes, msg) -> ntmUndoRef.set(new JobOutcome(ok, txId, aff, msg)));
                    } catch (Throwable t) {
                        helper.fail("Failed NTM pipe route verification: " + t);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(!ModList.get().isLoaded("hbm") || ntmUndoRef.get() != null,
                        "NTM pipe undo finish"))
                .thenExecute(() -> {
                    if (ModList.get().isLoaded("hbm")) {
                        helper.assertTrue(level.getBlockState(origin.offset(2, 2, 0)).isAir(),
                                "NTM pipe route undo should clear corner");
                    }
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void blueprintMultiStampConflictAndForcePlace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ExecutionContext ctx = ExecutionContext.creative(playerId);
        BlockPos baseOrigin = helper.absolutePos(new BlockPos(2, 2, 2));

        // Build a 2x2x2 stamp: stone base at (0,0,0), chest with 5 diamonds at (1,0,0), air at (0,1,0)
        PalettedVolume<BlockState, CompoundTag> stamp = PalettedVolume.empty(
                2, 2, 2, Blocks.AIR.defaultBlockState());
        stamp.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        stamp.set(1, 0, 0, Blocks.CHEST.defaultBlockState());
        CompoundTag chestTag = new CompoundTag();
        chestTag.putString("id", "minecraft:chest");
        net.minecraft.nbt.ListTag items = new net.minecraft.nbt.ListTag();
        CompoundTag slot0 = new CompoundTag();
        slot0.putByte("Slot", (byte) 0);
        slot0.putString("id", "minecraft:diamond");
        slot0.putInt("count", 5);
        items.add(slot0);
        chestTag.put("Items", items);
        stamp.putBlockEntity(1, 0, 0, chestTag);

        BlockPos stamp1 = baseOrigin;
        BlockPos stamp2 = baseOrigin.offset(3, 0, 0);
        // Obstacle inside stamp2's stone cell (3, 0, 0)
        level.setBlock(stamp2, Blocks.GRANITE.defaultBlockState(), Block.UPDATE_ALL);

        AtomicReference<JobOutcome> nonForceRef = new AtomicReference<>();
        EditTaskScheduler.enqueueBlueprintStamps(ctx, level, List.of(stamp1, stamp2),
                stamp, false, false, "stamps-nonforce",
                (ok, txId, aff, bytes, msg) -> nonForceRef.set(new JobOutcome(ok, txId, aff, msg)));

        AtomicReference<JobOutcome> undo1Ref = new AtomicReference<>();
        AtomicReference<JobOutcome> protectAirRef = new AtomicReference<>();
        AtomicReference<JobOutcome> forceRef = new AtomicReference<>();
        AtomicReference<JobOutcome> undo2Ref = new AtomicReference<>();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(nonForceRef.get() != null, "stamp non-force finish"))
                .thenExecute(() -> {
                    helper.assertTrue(nonForceRef.get().success(), "stamp non-force failed");
                    helper.assertTrue(level.getBlockState(stamp1).is(Blocks.STONE),
                            "clear stamp1 should be placed");
                    assertChestItemCount(helper, level, stamp1.offset(1, 0, 0), Items.DIAMOND, 5);
                    helper.assertTrue(level.getBlockState(stamp2).is(Blocks.GRANITE),
                            "conflicting stamp2 obstacle should remain");
                    helper.assertTrue(level.getBlockState(stamp2.offset(1, 0, 0)).isAir(),
                            "conflicting stamp2 must be skipped as a whole (no half-placed chest)");

                    BlockEditRecord rec = ServerHistoryStore.find(playerId, nonForceRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, bytes, msg) -> undo1Ref.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(undo1Ref.get() != null, "stamp undo1 finish"))
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(stamp1).isAir(), "undo should clear stamp1");
                    // Place obstacle inside stamp1's blueprint air cell (0,1,0)
                    level.setBlock(stamp1.offset(0, 1, 0), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
                    EditTaskScheduler.enqueueBlueprintStamps(ctx, level, List.of(stamp1),
                            stamp, true, false, "stamps-protect-air",
                            (ok, txId, aff, bytes, msg) -> protectAirRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(protectAirRef.get() != null, "protect-air finish"))
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(stamp1).isAir(),
                            "protectBlueprintAir=true + forcePlace=false should skip stamp1 due to planks in air cell");
                    helper.assertTrue(level.getBlockState(stamp1.offset(0, 1, 0)).is(Blocks.OAK_PLANKS),
                            "planks should remain untouched");
                    EditTaskScheduler.enqueueBlueprintStamps(ctx, level, List.of(stamp1, stamp2),
                            stamp, true, true, "stamps-force",
                            (ok, txId, aff, bytes, msg) -> forceRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(forceRef.get() != null, "stamp force finish"))
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(stamp1).is(Blocks.STONE), "force stamp1 placed");
                    helper.assertTrue(level.getBlockState(stamp1.offset(0, 1, 0)).isAir(),
                            "protectBlueprintAir=true + forcePlace=true should clear planks to air");
                    helper.assertTrue(level.getBlockState(stamp2).is(Blocks.STONE), "force stamp2 placed");
                    assertChestItemCount(helper, level, stamp2.offset(1, 0, 0), Items.DIAMOND, 5);

                    BlockEditRecord rec = ServerHistoryStore.find(playerId, forceRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, bytes, msg) -> undo2Ref.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(undo2Ref.get() != null, "stamp undo2 finish"))
                .thenExecute(() -> {
                    helper.assertTrue(level.getBlockState(stamp1.offset(0, 1, 0)).is(Blocks.OAK_PLANKS),
                            "undo of force stamps should restore planks");
                    helper.assertTrue(level.getBlockState(stamp2).is(Blocks.GRANITE),
                            "undo of force stamps should restore granite");
                    helper.assertTrue(level.getBlockState(stamp2.offset(1, 0, 0)).isAir(),
                            "undo of force stamps should clear stamp2 chest");
                    assertNoItemDrops(helper, level,
                            new BlockBox(baseOrigin.getX(), baseOrigin.getY(), baseOrigin.getZ(),
                                    baseOrigin.getX() + 5, baseOrigin.getY() + 2, baseOrigin.getZ() + 2),
                            "during blueprint multi-stamp undo");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void ntmNextSynthesizedMultiblockPlacementAndUndo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        if (!NtmNextCompatBridge.INSTANCE.isAvailable()) {
            helper.assertTrue(
                    ModCompatRegistry.synthesizePlacementVolume(Blocks.STONE.defaultBlockState()) == null,
                    "Vanilla block should not synthesize a multiblock placement volume");
            BlockPos probe = helper.absolutePos(new BlockPos(2, 2, 2));
            BlockState stone = Blocks.STONE.defaultBlockState();
            helper.assertTrue(
                    ModCompatRegistry.resolvePalettePick(level, probe, stone).equals(stone),
                    "Vanilla block pick should remain unchanged");
            helper.succeed();
            return;
        }

        Block compressorBlock = BuiltInRegistries.BLOCK
                .getOptional(Identifier.parse("hbm:machine_compressor"))
                .orElseThrow(() -> new AssertionError("Missing hbm:machine_compressor"));
        Block rbmkBlock = BuiltInRegistries.BLOCK
                .getOptional(Identifier.parse("hbm:rbmk_fuel_rod"))
                .orElseThrow(() -> new AssertionError("Missing hbm:rbmk_fuel_rod"));

        PalettedVolume<BlockState, CompoundTag> compBase =
                ModCompatRegistry.synthesizePlacementVolume(compressorBlock.defaultBlockState());
        PalettedVolume<BlockState, CompoundTag> rbmkBase =
                ModCompatRegistry.synthesizePlacementVolume(rbmkBlock.defaultBlockState());
        helper.assertTrue(compBase != null && compBase.volume() > 1,
                "Compressor should synthesize a >1x1x1 blueprint volume");
        helper.assertTrue(rbmkBase != null && rbmkBase.sizeY() > 1,
                "RBMK column should synthesize a multi-block-tall blueprint volume");

        // Match exact client->server upload path: toBlueprint -> BlueprintCodec -> fromBlueprint -> transformVolume(CW_90)
        Blueprint compBp = BlockStateTransformHelper.toBlueprint(
                compBase, "compressor-auto", "test", CopyStrategy.FULL_DATA);
        Blueprint rbmkBp = BlockStateTransformHelper.toBlueprint(
                rbmkBase, "rbmk-auto", "test", CopyStrategy.FULL_DATA);
        PalettedVolume<BlockState, CompoundTag> compUploaded;
        PalettedVolume<BlockState, CompoundTag> rbmkUploaded;
        try {
            compUploaded = BlockStateTransformHelper.fromBlueprint(BlueprintCodec.read(BlueprintCodec.write(compBp)));
            rbmkUploaded = BlockStateTransformHelper.fromBlueprint(BlueprintCodec.read(BlueprintCodec.write(rbmkBp)));
        } catch (IOException e) {
            throw new AssertionError("Failed codec round-trip for synthesized multiblock", e);
        }
        PalettedVolume<BlockState, CompoundTag> compRotated = BlockStateTransformHelper.transformVolume(
                compUploaded,
                HorizontalTransform.of(MirrorAxis.NONE, Rotation90.CLOCKWISE_90),
                CopyStrategy.FULL_DATA,
                level.registryAccess());

        UUID playerId = UUID.randomUUID();
        ExecutionContext ctx = ExecutionContext.creative(playerId);
        BlockPos baseOrigin = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos comp1Origin = baseOrigin;
        BlockPos comp2Origin = baseOrigin.offset(compRotated.sizeX() + 2, 0, 0);
        BlockPos rbmk1Origin = baseOrigin.offset(0, 0, compRotated.sizeZ() + 3);
        BlockPos rbmk2Origin = rbmk1Origin.offset(2, 0, 0);

        // Place an obstacle inside comp2's footprint (not necessarily at core) to verify whole-stamp conflict avoidance
        BlockPos comp2Obstacle = null;
        for (int ly = 0; ly < compRotated.sizeY() && comp2Obstacle == null; ly++) {
            for (int lz = 0; lz < compRotated.sizeZ() && comp2Obstacle == null; lz++) {
                for (int lx = 0; lx < compRotated.sizeX(); lx++) {
                    BlockState s = compRotated.get(lx, ly, lz);
                    if (s != null && !s.isAir() && !s.is(compressorBlock)) {
                        comp2Obstacle = comp2Origin.offset(lx, ly, lz);
                        level.setBlock(comp2Obstacle, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                        break;
                    }
                }
            }
        }
        helper.assertTrue(comp2Obstacle != null, "Expected at least one dummy cell in rotated Compressor");
        final BlockPos obstaclePos = comp2Obstacle;

        AtomicReference<JobOutcome> compPlaceRef = new AtomicReference<>();
        AtomicReference<JobOutcome> rbmkPlaceRef = new AtomicReference<>();
        AtomicReference<JobOutcome> undoRef = new AtomicReference<>();
        AtomicReference<JobOutcome> redoRef = new AtomicReference<>();

        EditTaskScheduler.enqueueBlueprintStamps(
                ctx, level, List.of(comp1Origin, comp2Origin), compRotated, false, false,
                "ntm-synth-comp",
                (ok, txId, aff, bytes, msg) -> compPlaceRef.set(new JobOutcome(ok, txId, aff, msg)));
        EditTaskScheduler.enqueueBlueprintStamps(
                ctx, level, List.of(rbmk1Origin, rbmk2Origin), rbmkUploaded, false, false,
                "ntm-synth-rbmk",
                (ok, txId, aff, bytes, msg) -> rbmkPlaceRef.set(new JobOutcome(ok, txId, aff, msg)));

        AtomicReference<BlockPos> comp1CoreRef = new AtomicReference<>();
        AtomicReference<BlockPos> comp1DummyRef = new AtomicReference<>();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        compPlaceRef.get() != null && rbmkPlaceRef.get() != null,
                        "NTM synthesized multiblock placements should finish"))
                .thenExecute(() -> {
                    helper.assertTrue(compPlaceRef.get().success(),
                            "Compressor stamp placement failed: " + compPlaceRef.get().message());
                    helper.assertTrue(rbmkPlaceRef.get().success(),
                            "RBMK stamp placement failed: " + rbmkPlaceRef.get().message());

                    try {
                        Class<?> cSurface = Class.forName("com.hbm.blocks.multiblock.MultiblockSurface");
                        var mIndexedCore = cSurface.getMethod("indexedCore", ServerLevel.class, BlockPos.class);

                        BlockPos comp1Core = null;
                        BlockPos comp1Dummy = null;
                        for (int ly = 0; ly < compRotated.sizeY(); ly++) {
                            for (int lz = 0; lz < compRotated.sizeZ(); lz++) {
                                for (int lx = 0; lx < compRotated.sizeX(); lx++) {
                                    BlockState expected = compRotated.get(lx, ly, lz);
                                    if (expected == null || expected.isAir()) {
                                        continue;
                                    }
                                    BlockPos wp = comp1Origin.offset(lx, ly, lz);
                                    BlockState live = level.getBlockState(wp);
                                    if (expected.is(compressorBlock)) {
                                        comp1Core = wp;
                                        helper.assertTrue(live.is(compressorBlock) && level.getBlockEntity(wp) != null,
                                                "Placed Compressor core should have live BE at " + wp);
                                    } else {
                                        comp1Dummy = wp;
                                        helper.assertTrue(!live.isAir(),
                                                "Placed Compressor dummy cell missing at " + wp);
                                    }
                                }
                            }
                        }
                        helper.assertTrue(comp1Core != null && comp1Dummy != null,
                                "Expected placed Compressor core and dummy cell");
                        comp1CoreRef.set(comp1Core);
                        comp1DummyRef.set(comp1Dummy);

                        BlockPos indexed = (BlockPos) mIndexedCore.invoke(null, level, comp1Dummy);
                        helper.assertTrue(comp1Core.equals(indexed),
                                "Compressor dummy cell should index to core " + comp1Core + ", got " + indexed);

                        // Verify eyedropper pick resolution on dummy cell
                        BlockState pickedComp = ModCompatRegistry.resolvePalettePick(
                                level, comp1Dummy, level.getBlockState(comp1Dummy));
                        helper.assertTrue(pickedComp.is(compressorBlock),
                                "Picking Compressor dummy cell should resolve to core block, got " + pickedComp);

                        // Verify comp2 was skipped as a whole due to obstacle
                        helper.assertTrue(level.getBlockState(obstaclePos).is(Blocks.STONE),
                                "Conflicting comp2 obstacle should remain untouched");
                        for (int ly = 0; ly < compRotated.sizeY(); ly++) {
                            for (int lz = 0; lz < compRotated.sizeZ(); lz++) {
                                for (int lx = 0; lx < compRotated.sizeX(); lx++) {
                                    BlockPos wp = comp2Origin.offset(lx, ly, lz);
                                    if (!wp.equals(obstaclePos)) {
                                        helper.assertTrue(level.getBlockState(wp).isAir(),
                                                "Skipped comp2 must not leave stray cell at " + wp);
                                    }
                                }
                            }
                        }

                        // Verify both RBMK columns & top-cell pick resolution
                        for (BlockPos rbmkOrigin : List.of(rbmk1Origin, rbmk2Origin)) {
                            helper.assertTrue(level.getBlockState(rbmkOrigin).is(rbmkBlock)
                                            && level.getBlockEntity(rbmkOrigin) != null,
                                    "RBMK core should have live BE at " + rbmkOrigin);
                            BlockPos topPos = rbmkOrigin.above(rbmkUploaded.sizeY() - 1);
                            BlockState topState = level.getBlockState(topPos);
                            helper.assertTrue(topState.is(rbmkBlock),
                                    "RBMK top cell missing at " + topPos);
                            BlockPos rbmkIndexed = (BlockPos) mIndexedCore.invoke(null, level, topPos);
                            helper.assertTrue(rbmkOrigin.equals(rbmkIndexed),
                                    "RBMK top cell should index to " + rbmkOrigin + ", got " + rbmkIndexed);
                            BlockState pickedRbmk = ModCompatRegistry.resolvePalettePick(level, topPos, topState);
                            helper.assertTrue(pickedRbmk.equals(rbmkBlock.defaultBlockState()),
                                    "Picking RBMK top cell should resolve to clean CORE state, got " + pickedRbmk);
                        }

                        BlockEditRecord recComp = ServerHistoryStore.find(playerId, compPlaceRef.get().txId()).orElseThrow();
                        BlockEditRecord recRbmk = ServerHistoryStore.find(playerId, rbmkPlaceRef.get().txId()).orElseThrow();
                        EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(recRbmk, recComp), true,
                                (ok, txId, aff, bytes, msg) -> undoRef.set(new JobOutcome(ok, txId, aff, msg)));
                    } catch (Throwable t) {
                        helper.fail("Failed NTM synthesized multiblock verification: " + t);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(undoRef.get() != null, "NTM synthesized undo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(undoRef.get().success(), "Undo failed: " + undoRef.get().message());
                    helper.assertTrue(level.getBlockState(comp1CoreRef.get()).isAir(),
                            "Undo should remove Compressor core");
                    helper.assertTrue(level.getBlockState(comp1DummyRef.get()).isAir(),
                            "Undo should remove Compressor dummy cell");
                    helper.assertTrue(level.getBlockState(rbmk1Origin).isAir(),
                            "Undo should remove RBMK 1 core");
                    helper.assertTrue(level.getBlockState(rbmk2Origin.above(rbmkUploaded.sizeY() - 1)).isAir(),
                            "Undo should remove RBMK 2 top cell");
                    assertNoItemDrops(helper, level,
                            new BlockBox(baseOrigin.getX() - 1, baseOrigin.getY() - 1, baseOrigin.getZ() - 1,
                                    baseOrigin.getX() + 20, baseOrigin.getY() + 12, baseOrigin.getZ() + 20),
                            "during NTM synthesized multiblock undo");

                    BlockEditRecord recComp = ServerHistoryStore.find(playerId, compPlaceRef.get().txId()).orElseThrow();
                    BlockEditRecord recRbmk = ServerHistoryStore.find(playerId, rbmkPlaceRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(recComp, recRbmk), false,
                            (ok, txId, aff, bytes, msg) -> redoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(redoRef.get() != null, "NTM synthesized redo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(redoRef.get().success(), "Redo failed: " + redoRef.get().message());
                    try {
                        Class<?> cSurface = Class.forName("com.hbm.blocks.multiblock.MultiblockSurface");
                        var mIndexedCore = cSurface.getMethod("indexedCore", ServerLevel.class, BlockPos.class);
                        helper.assertTrue(comp1CoreRef.get().equals(mIndexedCore.invoke(null, level, comp1DummyRef.get())),
                                "Redo should restore Compressor cell index");
                        helper.assertTrue(rbmk1Origin.equals(
                                        mIndexedCore.invoke(null, level, rbmk1Origin.above(rbmkUploaded.sizeY() - 1))),
                                "Redo should restore RBMK 1 cell index");
                        helper.assertTrue(level.getBlockEntity(comp1CoreRef.get()) != null,
                                "Redo should restore Compressor BE");
                        helper.assertTrue(level.getBlockEntity(rbmk1Origin) != null,
                                "Redo should restore RBMK 1 BE");
                    } catch (Throwable t) {
                        helper.fail("Failed NTM synthesized redo verification: " + t);
                    }
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void nbtSanitizerRecursiveSmartCopy(GameTestHelper helper) {
        CompoundTag root = new CompoundTag();
        root.putString("id", "minecraft:furnace");
        root.putInt("x", 10);
        root.putInt("y", 64);
        root.putInt("z", -5);
        root.putInt("CookTime", 40);
        root.putInt("customSetting", 7);

        CompoundTag customModule = new CompoundTag();
        customModule.putString("id", "minecraft:diamond");
        customModule.putInt("count", 16);
        root.put("CustomUpgradeSlot", customModule);

        CompoundTag customTank = new CompoundTag();
        customTank.putString("FluidName", "minecraft:lava");
        customTank.putInt("Amount", 4000);
        root.put("AuxiliaryReservoir", customTank);

        ListTag bufferList = new ListTag();
        CompoundTag listItem = new CompoundTag();
        listItem.putString("id", "minecraft:iron_ingot");
        listItem.putByte("Count", (byte) 32);
        bufferList.add(listItem);
        CompoundTag listConfig = new CompoundTag();
        listConfig.putString("mode", "push");
        bufferList.add(listConfig);
        root.put("BufferEntries", bufferList);

        CompoundTag hbmBulk = new CompoundTag();
        hbmBulk.putString("fluid", "minecraft:water");
        hbmBulk.putInt("amount", 1000);
        root.put("hbm_bulk", hbmBulk);

        CompoundTag sanitized = NbtSanitizer.sanitize(root, CopyStrategy.SMART_COPY);
        helper.assertTrue(sanitized != null, "Sanitized tag must not be null");
        helper.assertTrue(!sanitized.contains("x") && !sanitized.contains("y") && !sanitized.contains("z"),
                "Stale world coords must be stripped");
        helper.assertTrue("minecraft:furnace".equals(sanitized.getStringOr("id", "")),
                "Root id must be preserved");
        helper.assertTrue(sanitized.getIntOr("customSetting", 0) == 7,
                "Non-sensitive config field must be preserved");
        helper.assertTrue(!sanitized.contains("CookTime"),
                "Case-insensitive CookTime must be stripped");
        helper.assertTrue(!sanitized.contains("CustomUpgradeSlot"),
                "Nested ItemStack-like tag must be stripped");
        helper.assertTrue(!sanitized.contains("AuxiliaryReservoir"),
                "Nested FluidStack-like tag must be stripped");
        ListTag remaining = sanitized.getListOrEmpty("BufferEntries");
        helper.assertTrue(remaining.size() == 1
                        && "push".equals(remaining.getCompoundOrEmpty(0).getStringOr("mode", "")),
                "Only non-stack config entry should remain in list");
        helper.assertTrue(sanitized.contains("hbm_bulk")
                        && sanitized.getCompoundOrEmpty("hbm_bulk").getIntOr("amount", 0) == 1000,
                "hbm_bulk subtree must be preserved");

        CompoundTag full = NbtSanitizer.sanitize(root, CopyStrategy.FULL_DATA);
        helper.assertTrue(full != null && full.contains("CustomUpgradeSlot") && !full.contains("x"),
                "FULL_DATA must preserve nested stacks while stripping world coords");
        helper.succeed();
    }

    private static void softReplaceableFoliagePlacementAndUndo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        for (int dx = 0; dx < 4; dx++) {
            for (int dz = 0; dz < 4; dz++) {
                level.setBlock(origin.offset(dx, -1, dz), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(origin.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        BlockPos grassPos = origin;
        BlockPos flowerPos = origin.offset(1, 0, 0);
        BlockPos stampGrassPos = origin.offset(2, 0, 1);
        BlockPos solidBarrierPos = origin.offset(3, 0, 1);
        level.setBlock(grassPos, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(flowerPos, Blocks.DANDELION.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(stampGrassPos, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(solidBarrierPos, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);

        PalettedVolume<BlockState, CompoundTag> stamp =
                PalettedVolume.empty(1, 1, 1, Blocks.AIR.defaultBlockState());
        stamp.set(0, 0, 0, Blocks.IRON_BLOCK.defaultBlockState());

        ExecutionContext ctx = ExecutionContext.creative(playerId);
        AtomicReference<JobOutcome> sparseRef = new AtomicReference<>();
        AtomicReference<JobOutcome> stampRef = new AtomicReference<>();
        AtomicReference<JobOutcome> undoRef = new AtomicReference<>();

        EditTaskScheduler.enqueueSparseBlocks(
                ctx, level, List.of(grassPos, flowerPos), Blocks.STONE_BRICKS.defaultBlockState(),
                null, false, "gametest soft-replace sparse",
                (ok, txId, aff, b, msg) -> sparseRef.set(new JobOutcome(ok, txId, aff, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(sparseRef.get() != null, "Sparse soft-replace finish"))
                .thenExecute(() -> {
                    helper.assertTrue(sparseRef.get().success(), "Sparse failed: " + sparseRef.get().message());
                    helper.assertTrue(level.getBlockState(grassPos).is(Blocks.STONE_BRICKS),
                            "Short grass should be soft-replaced without forcePlace");
                    helper.assertTrue(level.getBlockState(flowerPos).is(Blocks.STONE_BRICKS),
                            "Flower should be soft-replaced without forcePlace");

                    EditTaskScheduler.enqueueBlueprintStamps(
                            ctx, level, List.of(stampGrassPos, solidBarrierPos), stamp,
                            false, false, "gametest soft-replace stamp",
                            (ok, txId, aff, b, msg) -> stampRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(stampRef.get() != null, "Stamp soft-replace finish"))
                .thenExecute(() -> {
                    helper.assertTrue(stampRef.get().success(), "Stamp failed: " + stampRef.get().message());
                    helper.assertTrue(level.getBlockState(stampGrassPos).is(Blocks.IRON_BLOCK),
                            "Stamp over short grass should succeed without conflict");
                    helper.assertTrue(level.getBlockState(solidBarrierPos).is(Blocks.OAK_LOG),
                            "Stamp over solid oak log should still skip");

                    BlockEditRecord r1 = ServerHistoryStore.find(playerId, sparseRef.get().txId()).orElseThrow();
                    BlockEditRecord r2 = ServerHistoryStore.find(playerId, stampRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(r2, r1), true,
                            (ok, txId, aff, b, msg) -> undoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(undoRef.get() != null, "Soft-replace undo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(undoRef.get().success(), "Undo failed: " + undoRef.get().message());
                    helper.assertTrue(level.getBlockState(grassPos).is(Blocks.SHORT_GRASS),
                            "Undo should restore short grass");
                    helper.assertTrue(level.getBlockState(flowerPos).is(Blocks.DANDELION),
                            "Undo should restore flower");
                    helper.assertTrue(level.getBlockState(stampGrassPos).is(Blocks.SHORT_GRASS),
                            "Undo should restore stamp grass");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void placementEraseMultiblockWholeAndUndo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        for (int dx = -1; dx < 8; dx++) {
            for (int dz = -1; dz < 8; dz++) {
                level.setBlock(origin.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int dy = 0; dy < 5; dy++) {
                    level.setBlock(origin.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        BlockPos doorLower = origin;
        BlockPos doorUpper = origin.above();
        level.setBlock(doorLower, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(doorUpper, Blocks.OAK_DOOR.defaultBlockState()
                .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);

        List<BlockPos> doorResolved = ModCompatRegistry.resolveWholeStructurePositions(
                level, doorLower, level.getBlockState(doorLower));
        helper.assertTrue(doorResolved.size() == 2 && doorResolved.contains(doorLower) && doorResolved.contains(doorUpper),
                "Touching door lower should resolve both halves: " + doorResolved);

        ExecutionContext ctx = ExecutionContext.creative(playerId);
        AtomicReference<JobOutcome> bedEraseRef = new AtomicReference<>();
        AtomicReference<JobOutcome> bedUndoRef = new AtomicReference<>();
        EditTaskScheduler.enqueueSparseBlocks(
                ctx, level, doorResolved, Blocks.AIR.defaultBlockState(), null, true, "gametest erase door",
                (ok, txId, aff, b, msg) -> bedEraseRef.set(new JobOutcome(ok, txId, aff, msg)));

        boolean ntmAvailable = NtmNextCompatBridge.INSTANCE.isAvailable();
        BlockPos compOrigin = origin.offset(4, 0, 4);
        AtomicReference<JobOutcome> compPlaceRef = new AtomicReference<>();
        AtomicReference<JobOutcome> compEraseRef = new AtomicReference<>();
        AtomicReference<JobOutcome> compUndoRef = new AtomicReference<>();
        AtomicReference<BlockPos> compDummyRef = new AtomicReference<>();
        AtomicReference<BlockPos> compCoreRef = new AtomicReference<>();

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(bedEraseRef.get() != null, "Door erase finish"))
                .thenExecute(() -> {
                    helper.assertTrue(bedEraseRef.get().success(), "Door erase failed: " + bedEraseRef.get().message());
                    helper.assertTrue(level.getBlockState(doorLower).isAir() && level.getBlockState(doorUpper).isAir(),
                            "Both door halves should be erased");
                    BlockEditRecord rec = ServerHistoryStore.find(playerId, bedEraseRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, b, msg) -> bedUndoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(bedUndoRef.get() != null, "Door undo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(bedUndoRef.get().success(), "Door undo failed: " + bedUndoRef.get().message());
                    helper.assertTrue(level.getBlockState(doorLower).is(Blocks.OAK_DOOR)
                                    && level.getBlockState(doorUpper).is(Blocks.OAK_DOOR),
                            "Undo should restore both door halves");
                    if (!ntmAvailable) {
                        ServerHistoryStore.clearPlayer(playerId);
                        return;
                    }
                    Block compBlock = BuiltInRegistries.BLOCK.getValue(
                            Identifier.fromNamespaceAndPath("hbm", "machine_compressor"));
                    PalettedVolume<BlockState, CompoundTag> compVol =
                            ModCompatRegistry.synthesizePlacementVolume(compBlock.defaultBlockState());
                    helper.assertTrue(compVol != null, "Compressor synthesized volume missing");
                    EditTaskScheduler.enqueueBlueprintStamps(
                            ctx, level, List.of(compOrigin), compVol, false, true, "gametest place compressor",
                            (ok, txId, aff, b, msg) -> compPlaceRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> {
                    if (ntmAvailable) {
                        helper.assertTrue(compPlaceRef.get() != null, "Compressor place finish");
                    }
                })
                .thenExecute(() -> {
                    if (!ntmAvailable) {
                        return;
                    }
                    helper.assertTrue(compPlaceRef.get().success(), "Compressor place failed");
                    Block compBlock = BuiltInRegistries.BLOCK.getValue(
                            Identifier.fromNamespaceAndPath("hbm", "machine_compressor"));
                    BlockPos corePos = null;
                    BlockPos dummyPos = null;
                    for (int dy = 0; dy < 4; dy++) {
                        for (int dz = 0; dz < 4; dz++) {
                            for (int dx = 0; dx < 4; dx++) {
                                BlockPos p = compOrigin.offset(dx, dy, dz);
                                BlockState st = level.getBlockState(p);
                                if (st.is(compBlock)) {
                                    corePos = p;
                                } else if (!st.isAir()) {
                                    dummyPos = p;
                                }
                            }
                        }
                    }
                    helper.assertTrue(corePos != null && dummyPos != null, "Compressor core & dummy should exist");
                    compCoreRef.set(corePos);
                    compDummyRef.set(dummyPos);

                    List<BlockPos> whole = ModCompatRegistry.resolveWholeStructurePositions(
                            level, dummyPos, level.getBlockState(dummyPos));
                    helper.assertTrue(whole.contains(corePos) && whole.contains(dummyPos) && whole.size() > 2,
                            "Touching dummy cell should resolve entire compressor footprint: " + whole.size());
                    EditTaskScheduler.enqueueSparseBlocks(
                            ctx, level, whole, Blocks.AIR.defaultBlockState(), null, true, "gametest erase compressor",
                            (ok, txId, aff, b, msg) -> compEraseRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> {
                    if (ntmAvailable) {
                        helper.assertTrue(compEraseRef.get() != null, "Compressor erase finish");
                    }
                })
                .thenExecute(() -> {
                    if (!ntmAvailable) {
                        return;
                    }
                    helper.assertTrue(compEraseRef.get().success(), "Compressor erase failed");
                    helper.assertTrue(level.getBlockState(compCoreRef.get()).isAir()
                                    && level.getBlockState(compDummyRef.get()).isAir(),
                            "Whole compressor should be erased");
                    BlockEditRecord rec = ServerHistoryStore.find(playerId, compEraseRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, b, msg) -> compUndoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> {
                    if (ntmAvailable) {
                        helper.assertTrue(compUndoRef.get() != null, "Compressor undo finish");
                    }
                })
                .thenExecute(() -> {
                    if (ntmAvailable) {
                        helper.assertTrue(compUndoRef.get().success(), "Compressor undo failed");
                        helper.assertTrue(level.getBlockEntity(compCoreRef.get()) != null
                                        && !level.getBlockState(compDummyRef.get()).isAir(),
                                "Undo should restore compressor BE and dummy cell");
                    }
                    assertNoItemDrops(helper, level,
                            new BlockBox(origin.getX() - 1, origin.getY() - 1, origin.getZ() - 1,
                                    origin.getX() + 8, origin.getY() + 5, origin.getZ() + 8),
                            "during multiblock erase and undo");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void placementChainEraseAndUndo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos base = helper.absolutePos(new BlockPos(2, 2, 2));
        List<BlockPos> chain = List.of(
                base,
                base.east(),
                base.east(2),
                base.east(2).above(),
                base.east(2).above().south(),
                base.east(2).above().south(2));
        BlockPos neighborOther = base.east().north();
        BlockPos disconnectedSame = base.east(5);
        for (BlockPos p : chain) {
            level.setBlock(p, Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        level.setBlock(neighborOther, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(disconnectedSame, Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);

        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        List<int[]> collected = ChainErasePlanner.collectConnected(
                base.getX(), base.getY(), base.getZ(),
                ChainErasePlanner.DEFAULT_MAX_BLOCKS,
                (x, y, z) -> level.getBlockState(probe.set(x, y, z)).is(Blocks.IRON_BLOCK));
        helper.assertTrue(collected.size() == chain.size(),
                "ChainErasePlanner should collect 6 connected iron blocks, got " + collected.size());

        List<BlockPos> toErase = new ArrayList<>(collected.size());
        for (int[] c : collected) {
            toErase.add(new BlockPos(c[0], c[1], c[2]));
        }
        ExecutionContext ctx = ExecutionContext.creative(playerId);
        AtomicReference<JobOutcome> eraseRef = new AtomicReference<>();
        AtomicReference<JobOutcome> undoRef = new AtomicReference<>();
        EditTaskScheduler.enqueueSparseBlocks(
                ctx, level, toErase, Blocks.AIR.defaultBlockState(), null, true, "gametest chain erase",
                (ok, txId, aff, b, msg) -> eraseRef.set(new JobOutcome(ok, txId, aff, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(eraseRef.get() != null, "Chain erase finish"))
                .thenExecute(() -> {
                    helper.assertTrue(eraseRef.get().success(), "Chain erase failed: " + eraseRef.get().message());
                    for (BlockPos p : chain) {
                        helper.assertTrue(level.getBlockState(p).isAir(), "Chain cell should be erased: " + p);
                    }
                    helper.assertTrue(level.getBlockState(neighborOther).is(Blocks.GOLD_BLOCK),
                            "Different neighbor block must not be erased");
                    helper.assertTrue(level.getBlockState(disconnectedSame).is(Blocks.IRON_BLOCK),
                            "Disconnected same block must not be erased");

                    BlockEditRecord rec = ServerHistoryStore.find(playerId, eraseRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, b, msg) -> undoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(undoRef.get() != null, "Chain erase undo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(undoRef.get().success(), "Chain undo failed: " + undoRef.get().message());
                    for (BlockPos p : chain) {
                        helper.assertTrue(level.getBlockState(p).is(Blocks.IRON_BLOCK),
                                "Undo should restore chain cell: " + p);
                    }
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void pipeRouteConveyorOrientationAndBend(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        for (int dx = 0; dx < 5; dx++) {
            for (int dz = 0; dz < 5; dz++) {
                level.setBlock(origin.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(origin.offset(dx, 0, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        // L-shaped route: East 2 steps then South 2 steps
        PipePathPlanner.PipePlan plan = PipePathPlanner.plan(
                origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + 2, origin.getY(), origin.getZ() + 2,
                PipePathPlanner.BendOrder.X_Z_Y);
        List<PipePathPlanner.OrientedCell> oriented = PipePathPlanner.orientPath(
                plan.cells(), null, PipePathPlanner.HorizontalDir.EAST);

        boolean ntmAvailable = NtmNextCompatBridge.INSTANCE.isAvailable();
        Block targetBlock = ntmAvailable
                ? BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("hbm", "conveyor_double"))
                : Blocks.FURNACE;

        List<BlockPos> positions = new ArrayList<>(oriented.size());
        List<BlockState> states = new ArrayList<>(oriented.size());
        var bendProp = targetBlock.getStateDefinition().getProperty("bend");
        for (var oc : oriented) {
            positions.add(new BlockPos(oc.x(), oc.y(), oc.z()));
            Direction dir = switch (oc.facing()) {
                case EAST -> Direction.EAST;
                case SOUTH -> Direction.SOUTH;
                case WEST -> Direction.WEST;
                default -> Direction.NORTH;
            };
            BlockState st = targetBlock.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, dir);
            if (bendProp instanceof net.minecraft.world.level.block.state.properties.EnumProperty<?> ep) {
                var val = ep.getValue(oc.bend().serializedName());
                if (val.isPresent()) {
                    st = setUncheckedEnum(st, ep, val.get());
                }
            }
            states.add(st);
        }

        ExecutionContext ctx = ExecutionContext.creative(playerId);
        AtomicReference<JobOutcome> placeRef = new AtomicReference<>();
        AtomicReference<JobOutcome> undoRef = new AtomicReference<>();
        EditTaskScheduler.enqueueSparseMultiStateBlocks(
                ctx, level, positions, states, null, false, "gametest oriented route",
                (ok, txId, aff, b, msg) -> placeRef.set(new JobOutcome(ok, txId, aff, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(placeRef.get() != null, "Oriented route place finish"))
                .thenExecute(() -> {
                    helper.assertTrue(placeRef.get().success(), "Oriented route failed: " + placeRef.get().message());
                    BlockState startState = level.getBlockState(origin);
                    BlockState cornerState = level.getBlockState(origin.east(2));
                    BlockState endState = level.getBlockState(origin.offset(2, 0, 2));
                    helper.assertTrue(startState.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.EAST,
                            "Start should face EAST, got " + startState);
                    helper.assertTrue(cornerState.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.EAST,
                            "Corner should face incoming EAST, got " + cornerState);
                    helper.assertTrue(endState.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.SOUTH,
                            "End leg should face SOUTH, got " + endState);
                    if (ntmAvailable && bendProp != null) {
                        helper.assertTrue("straight".equalsIgnoreCase(startState.getValue(bendProp).toString()),
                                "Start bend should be straight, got " + startState.getValue(bendProp));
                        helper.assertTrue("right".equalsIgnoreCase(cornerState.getValue(bendProp).toString()),
                                "Corner bend should be right, got " + cornerState.getValue(bendProp));
                        helper.assertTrue("straight".equalsIgnoreCase(endState.getValue(bendProp).toString()),
                                "End bend should be straight, got " + endState.getValue(bendProp));
                    }
                    BlockEditRecord rec = ServerHistoryStore.find(playerId, placeRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, b, msg) -> undoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(undoRef.get() != null, "Oriented route undo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(undoRef.get().success(), "Oriented route undo failed");
                    for (BlockPos p : positions) {
                        helper.assertTrue(level.getBlockState(p).isAir(), "Undo should clear " + p);
                    }
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState setUncheckedEnum(
            BlockState state,
            net.minecraft.world.level.block.state.properties.EnumProperty prop,
            Object value) {
        return state.setValue(prop, (Comparable) value);
    }

    private static void foundationDatumSavedDataPersists(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var data = com.norman.openworldeditor.engine.world.FoundationDatumSavedData.get(level);
        data.update(80, true);
        var reloaded = com.norman.openworldeditor.engine.world.FoundationDatumSavedData.get(level);
        helper.assertTrue(reloaded.isInitialized(), "Datum SavedData should be marked initialized");
        helper.assertTrue(reloaded.datumY() == 80, "Expected datumY=80, got " + reloaded.datumY());
        helper.assertTrue(reloaded.isGridVisible(), "Expected gridVisible=true");
        helper.succeed();
    }

    private static void ordinaryBlockClassifierDistinguishesHighRisk(GameTestHelper helper) {
        helper.assertTrue(BlockWriteClassifier.isOrdinaryBlock(Blocks.STONE.defaultBlockState()),
                "STONE must be ordinary");
        helper.assertTrue(BlockWriteClassifier.isOrdinaryBlock(Blocks.AIR.defaultBlockState()),
                "AIR must be ordinary");
        helper.assertTrue(BlockWriteClassifier.isOrdinaryBlock(Blocks.COBBLESTONE.defaultBlockState()),
                "COBBLESTONE must be ordinary");
        helper.assertTrue(!BlockWriteClassifier.isOrdinaryBlock(Blocks.CHEST.defaultBlockState()),
                "CHEST must be high-risk");
        helper.assertTrue(!BlockWriteClassifier.isOrdinaryBlock(Blocks.WATER.defaultBlockState()),
                "WATER must be high-risk");
        helper.assertTrue(!BlockWriteClassifier.isOrdinaryBlock(Blocks.SAND.defaultBlockState()),
                "SAND must be high-risk");
        helper.assertTrue(!BlockWriteClassifier.isOrdinaryBlock(Blocks.REDSTONE_WIRE.defaultBlockState()),
                "REDSTONE_WIRE must be high-risk");
        helper.assertTrue(!BlockWriteClassifier.isOrdinaryBlock(Blocks.TORCH.defaultBlockState()),
                "TORCH must be high-risk");
        helper.succeed();
    }

    private static void fastPathOrdinaryFillAndUndoRedo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos minPos = helper.absolutePos(new BlockPos(0, 2, 0));
        BlockPos maxPos = minPos.offset(15, 3, 15);
        BlockBox box = BlockBox.between(
                minPos.getX(), minPos.getY(), minPos.getZ(),
                maxPos.getX(), maxPos.getY(), maxPos.getZ());

        for (int y = minPos.getY(); y <= maxPos.getY(); y++) {
            for (int z = minPos.getZ(); z <= maxPos.getZ(); z++) {
                for (int x = minPos.getX(); x <= maxPos.getX(); x++) {
                    level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                }
            }
        }

        ExecutionContext ctx = ExecutionContext.creative(playerId);
        AtomicReference<JobOutcome> fillRef = new AtomicReference<>();
        AtomicReference<JobOutcome> undoRef = new AtomicReference<>();
        AtomicReference<JobOutcome> redoRef = new AtomicReference<>();
        EditTaskScheduler.enqueueFill(
                ctx, level, box, Blocks.STONE.defaultBlockState(), "gametest fast-path stone fill",
                (ok, txId, aff, b, msg) -> fillRef.set(new JobOutcome(ok, txId, aff, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(fillRef.get() != null, "Fast-path fill finish"))
                .thenExecute(() -> {
                    helper.assertTrue(fillRef.get().success(), "Fast-path fill failed: " + fillRef.get().message());
                    helper.assertTrue(fillRef.get().affected() == 16 * 4 * 16,
                            "Expected 1024 affected blocks, got " + fillRef.get().affected());
                    for (int y = minPos.getY(); y <= maxPos.getY(); y++) {
                        for (int z = minPos.getZ(); z <= maxPos.getZ(); z++) {
                            for (int x = minPos.getX(); x <= maxPos.getX(); x++) {
                                helper.assertTrue(level.getBlockState(new BlockPos(x, y, z)).is(Blocks.STONE),
                                        "Expected STONE at " + x + "," + y + "," + z);
                            }
                        }
                    }
                    int surfaceY = level.getHeight(
                            net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                            minPos.getX() + 3, minPos.getZ() + 3);
                    helper.assertTrue(surfaceY > maxPos.getY(),
                            "Heightmap WORLD_SURFACE should be > " + maxPos.getY() + ", got " + surfaceY);

                    BlockEditRecord rec = ServerHistoryStore.find(playerId, fillRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, b, msg) -> undoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(undoRef.get() != null, "Fast-path undo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(undoRef.get().success(), "Fast-path undo failed");
                    helper.assertTrue(level.getBlockState(minPos).isAir(), "Undo should restore AIR at minPos");
                    helper.assertTrue(level.getBlockState(maxPos).isAir(), "Undo should restore AIR at maxPos");
                    BlockEditRecord rec = ServerHistoryStore.find(playerId, fillRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), false,
                            (ok, txId, aff, b, msg) -> redoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(redoRef.get() != null, "Fast-path redo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(redoRef.get().success(), "Fast-path redo failed");
                    helper.assertTrue(level.getBlockState(minPos).is(Blocks.STONE), "Redo should restore STONE at minPos");
                    helper.assertTrue(level.getBlockState(maxPos).is(Blocks.STONE), "Redo should restore STONE at maxPos");
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void fastPathAsyncRelightUpdatesSkylight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID playerId = UUID.randomUUID();
        ServerHistoryStore.clearPlayer(playerId);

        BlockPos roofMin = helper.absolutePos(new BlockPos(0, 10, 0));
        BlockPos roofMax = roofMin.offset(15, 0, 15);
        BlockPos underRoof = roofMin.offset(8, -5, 8);
        BlockBox box = BlockBox.between(
                roofMin.getX(), roofMin.getY(), roofMin.getZ(),
                roofMax.getX(), roofMax.getY(), roofMax.getZ());

        for (int z = roofMin.getZ(); z <= roofMax.getZ(); z++) {
            for (int x = roofMin.getX(); x <= roofMax.getX(); x++) {
                level.setBlock(new BlockPos(x, roofMin.getY(), z), Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
            }
        }
        level.setBlock(underRoof, Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);

        ExecutionContext ctx = ExecutionContext.creative(playerId);
        AtomicReference<JobOutcome> fillRef = new AtomicReference<>();
        AtomicReference<JobOutcome> undoRef = new AtomicReference<>();
        EditTaskScheduler.enqueueFill(
                ctx, level, box, Blocks.STONE.defaultBlockState(), "gametest async relight roof",
                (ok, txId, aff, b, msg) -> fillRef.set(new JobOutcome(ok, txId, aff, msg)));

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        fillRef.get() != null
                                && com.norman.openworldeditor.engine.world.ChunkLightSyncScheduler.isIdle(level),
                        "Async relight fill finish"))
                .thenExecute(() -> {
                    helper.assertTrue(fillRef.get().success(), "Roof fill failed");
                    int skyAfterRoof = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, underRoof);
                    helper.assertTrue(skyAfterRoof < 15,
                            "Skylight under 16x16 stone roof should drop below 15, got " + skyAfterRoof);

                    BlockEditRecord rec = ServerHistoryStore.find(playerId, fillRef.get().txId()).orElseThrow();
                    EditTaskScheduler.enqueueReplayBatch(ctx, level, List.of(rec), true,
                            (ok, txId, aff, b, msg) -> undoRef.set(new JobOutcome(ok, txId, aff, msg)));
                })
                .thenWaitUntil(() -> helper.assertTrue(
                        undoRef.get() != null
                                && com.norman.openworldeditor.engine.world.ChunkLightSyncScheduler.isIdle(level),
                        "Async relight undo finish"))
                .thenExecute(() -> {
                    helper.assertTrue(undoRef.get().success(), "Roof undo failed");
                    int skyAfterUndo = level.getBrightness(net.minecraft.world.level.LightLayer.SKY, underRoof);
                    helper.assertTrue(skyAfterUndo == 15,
                            "Skylight after roof undo should restore to 15, got " + skyAfterUndo);
                    ServerHistoryStore.clearPlayer(playerId);
                })
                .thenSucceed();
    }

    private static void machineTelemetryCollectsContainerAndNtmData(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos furnacePos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlock(furnacePos, Blocks.FURNACE.defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(furnacePos) instanceof net.minecraft.world.level.block.entity.FurnaceBlockEntity furnace) {
            furnace.setItem(0, new ItemStack(Items.IRON_ORE, 4));
        }

        var opt = com.norman.openworldeditor.engine.world.ServerMachineTelemetryCollector.collect(level, furnacePos);
        helper.assertTrue(opt.isPresent(), "Furnace telemetry should be present");
        var t = opt.get();
        helper.assertTrue(t.hasGui(), "Furnace should report hasGui=true");
        helper.assertTrue(t.items().size() == 1 && t.items().getFirst().count() == 4,
                "Expected 4 iron ore in furnace telemetry, got " + t.items());

        Block machineBlock = BuiltInRegistries.BLOCK
                .getOptional(Identifier.fromNamespaceAndPath("hbm", "machine_electric_furnace"))
                .orElse(null);
        if (machineBlock != null) {
            BlockPos ntmPos = helper.absolutePos(new BlockPos(5, 2, 5));
            level.setBlock(ntmPos, machineBlock.defaultBlockState(), Block.UPDATE_ALL);
            var ntmOpt = com.norman.openworldeditor.engine.world.ServerMachineTelemetryCollector.collect(level, ntmPos);
            helper.assertTrue(ntmOpt.isPresent(), "NTM electric furnace telemetry should be present");
            helper.assertTrue(ntmOpt.get().hasGui(), "NTM machine should report hasGui=true");
            helper.assertTrue(ntmOpt.get().energy() != null && ntmOpt.get().energy().capacity() > 0,
                    "NTM machine should report energy capacity");
        }
        helper.succeed();
    }
}
