package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.world.BlockTerrainClass;
import com.norman.openworldeditor.engine.core.world.TerrainPlanarizer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Classifies live Minecraft 26.2 {@link BlockState} instances for {@link TerrainPlanarizer},
 * preserving player-built structures, block entities, cables/pipes, and modded machines by default.
 */
public final class TerrainBlockClassifier implements TerrainPlanarizer.BlockClassifier<BlockState> {

    public static final TerrainBlockClassifier INSTANCE = new TerrainBlockClassifier();

    private TerrainBlockClassifier() {
    }

    @Override
    public BlockTerrainClass classify(BlockState state, boolean hasBlockEntity) {
        if (state == null || state.isAir()) {
            return BlockTerrainClass.AIR_OR_REPLACEABLE;
        }
        Block block = state.getBlock();
        if (isUnbreakable(state, block)) {
            return BlockTerrainClass.UNBREAKABLE;
        }
        if (!state.getFluidState().isEmpty()
                || state.canBeReplaced()
                || state.is(BlockTags.REPLACEABLE)
                || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.SNOW)
                || block instanceof VegetationBlock) {
            return BlockTerrainClass.AIR_OR_REPLACEABLE;
        }
        if (hasBlockEntity
                || state.hasBlockEntity()
                || block instanceof EntityBlock
                || BlockWriteClassifier.isConnectingBlock(state)) {
            return BlockTerrainClass.PROTECTED_STRUCTURE;
        }
        var key = BuiltInRegistries.BLOCK.getKey(block);
        if (!"minecraft".equals(key.getNamespace())) {
            return BlockTerrainClass.PROTECTED_STRUCTURE;
        }
        if (isNaturalTerrain(state, block, key.getPath())) {
            return BlockTerrainClass.NATURAL_TERRAIN;
        }
        // Crafted vanilla building blocks (bricks, planks, concrete, metal blocks, etc.) stay protected.
        return BlockTerrainClass.PROTECTED_STRUCTURE;
    }

    private static boolean isUnbreakable(BlockState state, Block block) {
        if (block == Blocks.BEDROCK
                || block == Blocks.BARRIER
                || block == Blocks.END_PORTAL_FRAME
                || block == Blocks.END_PORTAL
                || block == Blocks.NETHER_PORTAL
                || block == Blocks.COMMAND_BLOCK
                || block == Blocks.CHAIN_COMMAND_BLOCK
                || block == Blocks.REPEATING_COMMAND_BLOCK
                || block == Blocks.JIGSAW
                || block == Blocks.STRUCTURE_BLOCK
                || block == Blocks.STRUCTURE_VOID) {
            return true;
        }
        return state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) < 0.0f;
    }

    private static boolean isNaturalTerrain(BlockState state, Block block, String path) {
        if (state.is(BlockTags.DIRT)
                || state.is(BlockTags.SAND)
                || state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.TERRACOTTA)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.ICE)
                || state.is(BlockTags.OVERWORLD_CARVER_REPLACEABLES)) {
            return true;
        }
        if (path.endsWith("_ore") || path.startsWith("raw_")) {
            return true;
        }
        return block == Blocks.GRAVEL
                || block == Blocks.CLAY
                || block == Blocks.SANDSTONE
                || block == Blocks.RED_SANDSTONE
                || block == Blocks.END_STONE
                || block == Blocks.COBBLESTONE
                || block == Blocks.MOSSY_COBBLESTONE
                || block == Blocks.OBSIDIAN
                || block == Blocks.CRYING_OBSIDIAN
                || block == Blocks.NETHERRACK
                || block == Blocks.SOUL_SAND
                || block == Blocks.SOUL_SOIL
                || block == Blocks.BASALT
                || block == Blocks.BLACKSTONE
                || block == Blocks.CALCITE
                || block == Blocks.DRIPSTONE_BLOCK
                || block == Blocks.MAGMA_BLOCK
                || block == Blocks.CACTUS
                || block == Blocks.SUGAR_CANE
                || block == Blocks.BAMBOO
                || block == Blocks.MUSHROOM_STEM
                || block == Blocks.RED_MUSHROOM_BLOCK
                || block == Blocks.BROWN_MUSHROOM_BLOCK;
    }
}
