package com.norman.openworldeditor.gametest;

import com.norman.OpenWorldEditor;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.world.ExecutionContext;
import com.norman.openworldeditor.engine.core.world.FoundationFillMode;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import com.norman.openworldeditor.engine.world.BlockEditRecord;
import com.norman.openworldeditor.engine.world.EditTaskScheduler;
import com.norman.openworldeditor.engine.world.ServerHistoryStore;
import com.norman.openworldeditor.engine.world.WorldEditJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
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
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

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

    static {
        TEST_FUNCTIONS.register(LARGE_FILL_AND_UNDO_FN.identifier().getPath(),
                () -> WorldEditGameTests::largeSlicedFillAndUndo);
        TEST_FUNCTIONS.register(FOUNDATION_SOLID_FN.identifier().getPath(),
                () -> WorldEditGameTests::foundationSolidAndProtection);
        TEST_FUNCTIONS.register(FOUNDATION_PILLARS_FN.identifier().getPath(),
                () -> WorldEditGameTests::foundationDeckAndPillars);
        TEST_FUNCTIONS.register(TWO_PHASE_ROLLBACK_FN.identifier().getPath(),
                () -> WorldEditGameTests::twoPhaseRollbackZeroDrops);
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
