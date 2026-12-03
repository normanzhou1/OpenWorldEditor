package com.norman.openworldeditor.mixin;

import com.norman.openworldeditor.engine.world.EditorTransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses container content spills in MC 26.2 {@link BlockEntity#preRemoveSideEffects} during
 * non-destructive editor overwrites and undo/redo rollbacks.
 */
@Mixin(BlockEntity.class)
public abstract class BlockEntityDropSuppressMixin {

    @Inject(method = "preRemoveSideEffects", at = @At("HEAD"), cancellable = true)
    private void owe$suppressPreRemoveSideEffects(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (EditorTransactionContext.isSuppressingDrops()) {
            ci.cancel();
        }
    }
}
