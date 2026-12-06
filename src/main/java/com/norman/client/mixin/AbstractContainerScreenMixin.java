package com.norman.client.mixin;

import com.norman.client.EmbeddedMachineGuiHost;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Suppresses {@code ScreenEvent.Render.Foreground} on hosted container screens so JEI's ingredient
 * overlay does not render over the editor sidebar while embedded hosting is active.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {

    @Redirect(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/neoforged/bus/api/IEventBus;post(Lnet/neoforged/bus/api/Event;)Lnet/neoforged/bus/api/Event;"))
    private <T extends Event> T openworldeditor$suppressForegroundEvent(IEventBus bus, T event) {
        if (EmbeddedMachineGuiHost.isHostedContainerScreen((Screen) (Object) this)) {
            return event;
        }
        return bus.post(event);
    }
}
