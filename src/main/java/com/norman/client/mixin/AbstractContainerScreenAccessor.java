package com.norman.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes container GUI bounds so {@code EmbeddedMachineGuiHost} can dock and drag native screens. */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {

    @Accessor("leftPos")
    int openworldeditor$getLeftPos();

    @Accessor("leftPos")
    void openworldeditor$setLeftPos(int leftPos);

    @Accessor("topPos")
    int openworldeditor$getTopPos();

    @Accessor("topPos")
    void openworldeditor$setTopPos(int topPos);

    @Accessor("imageWidth")
    int openworldeditor$getImageWidth();

    @Accessor("imageHeight")
    int openworldeditor$getImageHeight();
}
