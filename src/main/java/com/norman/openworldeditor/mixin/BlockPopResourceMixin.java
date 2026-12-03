package com.norman.openworldeditor.mixin;

import com.norman.openworldeditor.engine.world.EditorTransactionContext;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Supplier;

/**
 * Backstop drop suppression for {@link Block#popResource} calls triggered by block removal or
 * neighbor updates inside an active editor transaction.
 */
@Mixin(Block.class)
public abstract class BlockPopResourceMixin {

    @Inject(
            method = "popResource(Lnet/minecraft/world/level/Level;Ljava/util/function/Supplier;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"),
            cancellable = true)
    private static void owe$suppressPopResource(
            Level level, Supplier<ItemEntity> entityFactory, ItemStack itemStack, CallbackInfo ci) {
        if (!level.isClientSide() && EditorTransactionContext.isSuppressingDrops()) {
            ci.cancel();
        }
    }
}
