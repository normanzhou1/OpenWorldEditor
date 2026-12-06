package com.norman.client.ui.mc26;

import com.norman.client.ui.core.UiCharEvent;
import com.norman.client.ui.core.UiKeyEvent;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.core.UiScrollEvent;
import com.norman.client.ui.widget.UiTextInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.IMEPreeditOverlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;

/**
 * Thin Minecraft 26.2 {@link Screen} host for {@link UiRoot} with native IME composition support.
 * Safe to invoke while background-preserved by {@code EmbeddedMachineGuiHost}.
 */
public final class Mc26EditorScreen extends Screen {

    private final UiRoot uiRoot;
    private final Mc26UiCanvas canvas;
    private boolean imeActive;
    private IMEPreeditOverlay preeditOverlay;

    public Mc26EditorScreen(UiRoot uiRoot) {
        super(Component.literal("OpenWorldEditor"));
        this.uiRoot = uiRoot;
        this.canvas = new Mc26UiCanvas(Minecraft.getInstance());
    }

    public UiRoot uiRoot() {
        return uiRoot;
    }

    public boolean isTextInputFocused() {
        return uiRoot.isTextInputFocused();
    }

    public boolean isModalDialogOpen() {
        return uiRoot.isModalOpen();
    }

    @Override
    protected void init() {
        super.init();
        uiRoot.resize(this.width, this.height);
        uiRoot.ensureLayout(canvas);
    }

    @Override
    public void resize(int width, int height) {
        super.resize(width, height);
        uiRoot.resize(width, height);
        uiRoot.ensureLayout(canvas);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // World viewport is rendered into the center pane; no dimmed/blurred screen background.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        canvas.bind(graphics);
        uiRoot.render(canvas, mouseX, mouseY, partialTick);
        UiTextInput focused = uiRoot.focusedTextInput();
        if (focused != null && preeditOverlay != null) {
            UiRect b = focused.bounds();
            graphics.nextStratum();
            preeditOverlay.updateInputPosition(Math.round(focused.cursorScreenX()), Math.round(b.y() + 3.0f));
            preeditOverlay.extractRenderState(graphics, mouseX, mouseY, partialTick);
        } else if (focused == null) {
            preeditOverlay = null;
        }
    }

    @Override
    public void tick() {
        uiRoot.tick();
        syncImeFocus();
    }

    private void syncImeFocus() {
        Minecraft client = Minecraft.getInstance();
        UiTextInput focused = uiRoot.focusedTextInput();
        if (focused != null) {
            if (!imeActive) {
                imeActive = true;
                client.textInputManager().startTextInput();
            }
            UiRect b = focused.bounds();
            client.textInputManager().setTextInputArea(
                    Math.round(b.x()), Math.round(b.y()),
                    Math.round(b.right()), Math.round(b.bottom()));
        } else {
            resetIme(client);
        }
    }

    public void resetIme(Minecraft client) {
        preeditOverlay = null;
        if (imeActive) {
            imeActive = false;
            if (client != null) {
                client.textInputManager().stopTextInput();
            }
        }
    }

    @Override
    public void onClose() {
        resetIme(Minecraft.getInstance());
        super.onClose();
    }

    @Override
    public boolean preeditUpdated(PreeditEvent event) {
        UiTextInput focused = uiRoot.focusedTextInput();
        if (focused == null) {
            preeditOverlay = null;
            return false;
        }
        if (event == null) {
            preeditOverlay = null;
        } else {
            Minecraft client = Minecraft.getInstance();
            preeditOverlay = new IMEPreeditOverlay(
                    event, client.font, Math.max(10, Math.round(focused.bounds().height())));
        }
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return uiRoot.dispatchMouseDown(new UiMouseEvent(
                (float) event.x(), (float) event.y(), event.button(), event.modifiers(), doubleClick));
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return uiRoot.dispatchMouseUp(new UiMouseEvent(
                (float) event.x(), (float) event.y(), event.button(), event.modifiers(), false));
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return uiRoot.dispatchMouseDrag(
                new UiMouseEvent((float) event.x(), (float) event.y(), event.button(), event.modifiers(), false),
                dragX, dragY);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        uiRoot.dispatchMouseMove((float) mouseX, (float) mouseY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return uiRoot.dispatchMouseWheel(new UiScrollEvent((float) mouseX, (float) mouseY, scrollX, scrollY));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return uiRoot.dispatchKeyPressed(new UiKeyEvent(event.key(), event.scancode(), event.modifiers()));
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        return uiRoot.dispatchKeyReleased(new UiKeyEvent(event.key(), event.scancode(), event.modifiers()));
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return uiRoot.dispatchCharTyped(new UiCharEvent(event.codepoint()));
    }
}
