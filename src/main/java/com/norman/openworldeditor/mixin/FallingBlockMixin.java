package com.norman.openworldeditor.mixin;

import com.norman.openworldeditor.engine.world.EditorTransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents sand/gravel/concrete-powder cascades when editing or undoing inside an active editor
 * transaction.
 */
@Mixin(FallingBlock.class)
public abstract class FallingBlockMixin {

    @Inject(method = "onPlace", at = @At("HEAD"), cancellable = true)
    private void owe$suppressFallingOnPlace(
            BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston, CallbackInfo ci) {
        if (!level.isClientSide() && EditorTransactionContext.isSuppressingPhysics()) {
            ci.cancel();
        }
    }

    @Inject(method = "updateShape", at = @At("HEAD"), cancellable = true)
    private void owe$suppressFallingUpdateShape(
            BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction directionToNeighbour, BlockPos neighbourPos, BlockState neighbourState,
            RandomSource random, CallbackInfoReturnable<BlockState> cir) {
        if (EditorTransactionContext.isSuppressingPhysics()) {
            cir.setReturnValue(state);
        }
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void owe$suppressFallingTick(
            BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (EditorTransactionContext.isSuppressingPhysics()) {
            ci.cancel();
        }
    }
}
