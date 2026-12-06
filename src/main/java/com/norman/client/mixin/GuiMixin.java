package com.norman.client.mixin;

import com.norman.client.EmbeddedMachineGuiHost;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.ClientHooks;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Stack;

/**
 * Intercepts {@link Gui#setScreen} while the editor is hosting an embedded machine container GUI so
 * the underlying LDLib2 {@code ModularUIScreen} stays alive across opening and closing the machine
 * screen.
 */
@Mixin(Gui.class)
public abstract class GuiMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Nullable
    private Screen screen;

    @Shadow
    private boolean clientLevelTeardownInProgress;

    @Shadow
    protected abstract void clearScreenLayers();

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void openworldeditor$interceptSetScreen(@Nullable Screen incoming, CallbackInfo ci) {
        if (EmbeddedMachineGuiHost.handleSetScreen(
                minecraft,
                this.screen,
                incoming,
                this.clientLevelTeardownInProgress,
                this::clearScreenLayers,
                next -> this.screen = next)) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/client/ClientHooks;extractScreen(Lnet/minecraft/client/gui/screens/Screen;Ljava/util/Stack;Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
    private void openworldeditor$bypassScreenRenderEventsForHostedContainer(
            Screen screen,
            Stack<Screen> backgroundLayers,
            GuiGraphicsExtractor graphics,
            int mouseX,
            int mouseY,
            float partialTick) {
        if (EmbeddedMachineGuiHost.isHostedContainerScreen(screen)) {
            screen.extractRenderStateWithTooltipAndSubtitles(graphics, mouseX, mouseY, partialTick);
            return;
        }
        ClientHooks.extractScreen(screen, backgroundLayers, graphics, mouseX, mouseY, partialTick);
    }
}
