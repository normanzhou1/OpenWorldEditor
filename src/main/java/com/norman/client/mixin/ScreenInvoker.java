package com.norman.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Exposes protected {@link Screen#extractBackground} for pose-translated embedded rendering. */
@Mixin(Screen.class)
public interface ScreenInvoker {

    @Invoker("extractBackground")
    void openworldeditor$extractBackground(
            GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick);
}
