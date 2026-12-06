package com.norman.client.ui.core;

/**
 * Platform services abstracted away from Minecraft/GLFW specifics for testability and portability.
 */
public interface UiPlatform {

    String getClipboard();

    void setClipboard(String text);

    boolean isLeftMouseDown();

    String translate(String key);

    long currentTimeMillis();
}
