package com.norman.client.ui.mc26;

import com.norman.client.ui.core.UiPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * MC 26.2 platform implementation for clipboard, GLFW mouse state, and i18n translation.
 */
public final class Mc26UiPlatform implements UiPlatform {

    private final Minecraft minecraft;

    public Mc26UiPlatform(Minecraft minecraft) {
        this.minecraft = minecraft;
    }

    @Override
    public String getClipboard() {
        return minecraft.keyboardHandler.getClipboard();
    }

    @Override
    public void setClipboard(String text) {
        minecraft.keyboardHandler.setClipboard(text == null ? "" : text);
    }

    @Override
    public boolean isLeftMouseDown() {
        var win = minecraft.getWindow();
        return win != null && GLFW.glfwGetMouseButton(win.handle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    @Override
    public String translate(String key) {
        return Component.translatable(key).getString();
    }

    @Override
    public long currentTimeMillis() {
        return System.currentTimeMillis();
    }
}
