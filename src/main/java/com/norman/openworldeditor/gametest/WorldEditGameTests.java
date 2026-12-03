package com.norman.openworldeditor.gametest;

import com.norman.OpenWorldEditor;
import com.norman.openworldeditor.engine.core.blueprint.Blueprint;
import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.blueprint.LitematicaCodec;
import com.norman.openworldeditor.engine.core.blueprint.VanillaStructureCodec;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.core.world.ExecutionContext;
import com.norman.openworldeditor.engine.core.world.FoundationFillMode;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import com.norman.openworldeditor.engine.world.BlockEditRecord;
import com.norman.openworldeditor.engine.world.BlockStateTransformHelper;
import com.norman.openworldeditor.engine.world.EditTaskScheduler;
import com.norman.openworldeditor.engine.world.ServerHistoryStore;
import com.norman.openworldeditor.engine.world.WorldEditJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import java.util.List;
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
}
