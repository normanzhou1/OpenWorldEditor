package com.norman.client.mixin;

import com.norman.client.EmbeddedMachineGuiHost;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
}
