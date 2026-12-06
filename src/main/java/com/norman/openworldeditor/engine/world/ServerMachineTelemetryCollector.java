package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Collects read-only {@link MachineTelemetry} snapshots for vanilla containers/furnaces and
 * mod-compat machines (via {@link ModCompatRegistry#inspectMachine}).
 */
public final class ServerMachineTelemetryCollector {

    private ServerMachineTelemetryCollector() {
    }

    public static Optional<MachineTelemetry> collect(ServerLevel level, BlockPos rawPos) {
        if (level == null || rawPos == null || level.isOutsideBuildHeight(rawPos)) {
            return Optional.empty();
        }
        BlockState rawState = level.getBlockState(rawPos);
        if (rawState.isAir()) {
            return Optional.empty();
        }
        BlockPos corePos = ModCompatRegistry.resolveCorePos(level, rawPos, rawState);
        BlockState coreState = corePos.equals(rawPos) ? rawState : level.getBlockState(corePos);

        Optional<MachineTelemetry> compat = ModCompatRegistry.inspectMachine(level, corePos, coreState);
        if (compat.isPresent()) {
            return compat;
        }

        BlockEntity be = level.getBlockEntity(corePos);
        boolean hasGui = (be instanceof MenuProvider) || (coreState.getMenuProvider(level, corePos) != null);
        if (be == null && !hasGui) {
            return Optional.empty();
        }

        String blockId = BuiltInRegistries.BLOCK.getKey(coreState.getBlock()).toString();
        String displayName = coreState.getBlock().getName().getString();
        List<MachineTelemetry.ItemSlotInfo> items = new ArrayList<>();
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

        boolean active = false;
        int progress = 0;
        int maxProgress = 0;
        if (be instanceof AbstractFurnaceBlockEntity) {
            active = coreState.hasProperty(net.minecraft.world.level.block.AbstractFurnaceBlock.LIT)
                    && coreState.getValue(net.minecraft.world.level.block.AbstractFurnaceBlock.LIT);
            var tag = be.saveWithoutMetadata(level.registryAccess());
            progress = tag.getIntOr("cooking_time_spent", 0);
            maxProgress = tag.getIntOr("cooking_total_time", 0);
        }

        return Optional.of(new MachineTelemetry(
                corePos.getX(), corePos.getY(), corePos.getZ(),
                blockId, displayName, hasGui, active, progress, maxProgress, "",
                null, List.of(), items));
    }
}
