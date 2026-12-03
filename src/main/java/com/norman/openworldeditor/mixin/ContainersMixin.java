package com.norman.openworldeditor.mixin;

import com.norman.openworldeditor.engine.world.EditorTransactionContext;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Backstop drop suppression for modded/vanilla containers calling {@link Containers#dropItemStack}
 * during an editor transaction.
 */
@Mixin(Containers.class)
public abstract class ContainersMixin {

    @Inject(method = "dropItemStack", at = @At("HEAD"), cancellable = true)
    private static void owe$suppressContainerDrops(
            Level level, double x, double y, double z, ItemStack itemStack, CallbackInfo ci) {
        if (!level.isClientSide() && EditorTransactionContext.isSuppressingDrops()) {
            ci.cancel();
        }
    }
}
