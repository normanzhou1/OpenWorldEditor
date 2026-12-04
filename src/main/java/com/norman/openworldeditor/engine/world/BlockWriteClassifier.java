package com.norman.openworldeditor.engine.world;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Set;

/**
 * Classifies blocks for the Dual-Path 2PC engine (Fast Path vs. Controlled Lifecycle Path) and
 * protects fragile decorative/physics blocks during Phase B topology awakening.
 */
public final class BlockWriteClassifier {

    private static final Set<String> DIRECTIONAL_PROP_NAMES =
            Set.of("north", "south", "east", "west", "up", "down");

    private BlockWriteClassifier() {
    }

    /** True if {@code state} belongs to any non-vanilla namespace. */
    public static boolean isModdedBlock(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        String namespace = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace();
        return !"minecraft".equals(namespace);
    }

    /**
     * True when {@code state} requires Phase B capability invalidation / shape / neighbor awakening
     * (block entities, entity blocks, connecting blocks, or third-party modded blocks).
     */
    public static boolean isLifecycleBlock(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        if (state.hasBlockEntity() || block instanceof EntityBlock || isConnectingBlock(state)) {
            return true;
        }
        return isModdedBlock(state);
    }

    /** True for blocks whose visual shape depends on neighboring blocks (wires, fences, pipes, etc.). */
    public static boolean isConnectingBlock(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CrossCollisionBlock
                || block instanceof WallBlock
                || block instanceof RedStoneWireBlock
                || block instanceof DiodeBlock
                || block instanceof BaseRailBlock
                || block instanceof DoorBlock
                || block instanceof BedBlock
                || block instanceof ChestBlock
                || block instanceof StairBlock
                || block instanceof PipeBlock) {
            return true;
        }
        return isModdedBlock(state) && hasDirectionalConnectionProperties(state);
    }

    private static boolean hasDirectionalConnectionProperties(BlockState state) {
        int hits = 0;
        for (Property<?> prop : state.getProperties()) {
            if (DIRECTIONAL_PROP_NAMES.contains(prop.getName())) {
                hits++;
                if (hits >= 2) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * True for blocks whose vanilla neighbor update would immediately pop off, spread, or fall if
     * nudged in Phase B without surrounding support changes.
     */
    public static boolean isPhysicsFragile(BlockState state) {
        Block block = state.getBlock();
        return block instanceof FallingBlock
                || block instanceof LiquidBlock
                || block instanceof TorchBlock
                || block instanceof WallTorchBlock
                || block instanceof ButtonBlock
                || block instanceof LeverBlock
                || block instanceof PressurePlateBlock
                || block instanceof CarpetBlock
                || block instanceof VegetationBlock
                || block instanceof VineBlock;
    }
}
