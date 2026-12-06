package com.norman.client.mixin;

import com.norman.client.EmbeddedMachineGuiHost;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces vanilla full-screen dark/blur background on embedded machine container screens with the
 * live editor viewport + compact floating frame.
 */
@Mixin(Screen.class)
public abstract class ScreenMixin {

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"), cancellable = true)
    private void openworldeditor$renderHostedContainerScreen(
            GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (EmbeddedMachineGuiHost.renderHostedContainerScreen(
                (Screen) (Object) this, graphics, mouseX, mouseY, partialTick)) {
            ci.cancel();
        }
    }

    @Inject(method = "extractBackground", at = @At("HEAD"), cancellable = true)
    private void openworldeditor$extractEmbeddedBackground(
            GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        if (EmbeddedMachineGuiHost.renderEmbeddedBackground(
                (Screen) (Object) this, graphics, mouseX, mouseY, partialTick)) {
            ci.cancel();
        }
    }

    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void openworldeditor$skipDuplicateOnClose(CallbackInfo ci) {
        if (EmbeddedMachineGuiHost.shouldSuppressDuplicateOnClose((Screen) (Object) this)) {
            ci.cancel();
        }
    }
}
