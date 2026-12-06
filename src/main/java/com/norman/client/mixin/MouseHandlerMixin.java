package com.norman.client.mixin;

import com.norman.client.EmbeddedMachineGuiHost;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Inverse-translates mouse coordinates passed into hosted {@code AbstractContainerScreen}s so
 * vanilla, NTM, and AE2 screens can operate in their native centered coordinate space while
 * rendered inside a movable floating window.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {

    @Redirect(
            method = "onButton",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z"))
    private boolean openworldeditor$translateMouseClicked(
            Screen screen, MouseButtonEvent event, boolean doubleClick) {
        return screen.mouseClicked(openworldeditor$translateEvent(screen, event), doubleClick);
    }

    @Redirect(
            method = "onButton",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;mouseReleased(Lnet/minecraft/client/input/MouseButtonEvent;)Z"))
    private boolean openworldeditor$translateMouseReleased(Screen screen, MouseButtonEvent event) {
        return screen.mouseReleased(openworldeditor$translateEvent(screen, event));
    }

    @Redirect(
            method = "onScroll",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;mouseScrolled(DDDD)Z"))
    private boolean openworldeditor$translateMouseScrolled(
            Screen screen, double mouseX, double mouseY, double scrollX, double scrollY) {
        return screen.mouseScrolled(
                EmbeddedMachineGuiHost.translateMouseX(screen, mouseX),
                EmbeddedMachineGuiHost.translateMouseY(screen, mouseY),
                scrollX,
                scrollY);
    }

    @Redirect(
            method = "handleAccumulatedMovement",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;mouseMoved(DD)V"))
    private void openworldeditor$translateMouseMoved(Screen screen, double mouseX, double mouseY) {
        if (EmbeddedMachineGuiHost.handleMouseMoved(screen, mouseX, mouseY)) {
            return;
        }
        screen.mouseMoved(
                EmbeddedMachineGuiHost.translateMouseX(screen, mouseX),
                EmbeddedMachineGuiHost.translateMouseY(screen, mouseY));
    }

    @Redirect(
            method = "handleAccumulatedMovement",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/Screen;mouseDragged(Lnet/minecraft/client/input/MouseButtonEvent;DD)Z"))
    private boolean openworldeditor$translateMouseDragged(
            Screen screen, MouseButtonEvent event, double dx, double dy) {
        return screen.mouseDragged(openworldeditor$translateEvent(screen, event), dx, dy);
    }

    @Unique
    private static MouseButtonEvent openworldeditor$translateEvent(Screen screen, MouseButtonEvent event) {
        if (!EmbeddedMachineGuiHost.isHostedContainerScreen(screen)) {
            return event;
        }
        return new MouseButtonEvent(
                EmbeddedMachineGuiHost.translateMouseX(screen, event.x()),
                EmbeddedMachineGuiHost.translateMouseY(screen, event.y()),
                event.buttonInfo());
    }
}
