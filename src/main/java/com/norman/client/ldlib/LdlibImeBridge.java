package com.norman.client.ldlib;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextArea;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.IMEPreeditOverlay;
import net.minecraft.client.input.PreeditEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Bridges Minecraft 26.2's GLFW {@code TextInputManager} and {@link IMEPreeditOverlay} to focused
 * LDLib2 {@link TextField}/{@link TextArea} controls inside the editor screen so CJK IME
 * composition works reliably.
 */
public final class LdlibImeBridge {

    private static boolean imeActive;
    private static IMEPreeditOverlay activePreeditOverlay;

    private LdlibImeBridge() {
    }

    /** Synchronizes {@code TextInputManager} activation and candidate-window area with current focus. */
    public static void syncFocus(Minecraft client) {
        if (client == null) {
            return;
        }
        UIElement focused = focusedTextInput(client);
        if (focused != null) {
            if (!imeActive) {
                imeActive = true;
                client.textInputManager().startTextInput();
            }
            if (activePreeditOverlay == null) {
                int x0 = Math.round(focused.getPositionX());
                int y0 = Math.round(focused.getPositionY());
                int x1 = Math.round(focused.getPositionX() + focused.getSizeWidth());
                int y1 = Math.round(focused.getPositionY() + focused.getSizeHeight());
                client.textInputManager().setTextInputArea(x0, y0, x1, y1);
            }
        } else if (imeActive) {
            reset(client);
        }
    }

    /** Deactivates IME composition and clears any floating pre-edit overlay. */
    public static void reset(Minecraft client) {
        activePreeditOverlay = null;
        if (imeActive) {
            imeActive = false;
            if (client != null) {
                client.textInputManager().stopTextInput();
            }
        }
    }

    /** Captures live IME pre-edit composition events while an LDLib2 text field is focused. */
    public static void onScreenPreedit(ScreenEvent.Preedit.Pre event) {
        Minecraft client = Minecraft.getInstance();
        UIElement focused = focusedTextInput(client);
        if (focused == null) {
            activePreeditOverlay = null;
            return;
        }
        PreeditEvent preedit = event.getPreeditEvent();
        if (preedit == null) {
            activePreeditOverlay = null;
        } else {
            activePreeditOverlay = new IMEPreeditOverlay(
                    preedit, client.font, Math.max(10, Math.round(focused.getSizeHeight())));
        }
        event.setCanceled(true);
    }

    /** Draws the active IME pre-edit overlay above the focused LDLib2 field. */
    public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        if (activePreeditOverlay == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        UIElement focused = focusedTextInput(client);
        if (focused == null) {
            activePreeditOverlay = null;
            return;
        }
        GuiGraphicsExtractor graphics = event.getGuiGraphics();
        graphics.nextStratum();
        activePreeditOverlay.updateInputPosition(
                Math.round(focused.getContentX()), Math.round(focused.getContentY()));
        activePreeditOverlay.extractRenderState(
                graphics, event.getMouseX(), event.getMouseY(), event.getPartialTick());
    }

    private static UIElement focusedTextInput(Minecraft client) {
        if (!EditorSession.isOpen() || !(client.gui.screen() instanceof ModularUIScreen screen)) {
            return null;
        }
        ModularUI ui = screen.getModularUI();
        if (ui == null) {
            return null;
        }
        UIElement focused = ui.getFocusedElement();
        if ((focused instanceof TextField || focused instanceof TextArea)
                && focused.isDisplayed()
                && focused.isActiveInHierarchy()) {
            return focused;
        }
        return null;
    }
}
