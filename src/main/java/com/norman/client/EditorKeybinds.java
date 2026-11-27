package com.norman.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.ldlib.EditorSession;
import com.norman.client.viewport.EditorViewport;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Physical-key polling for the editor.
 *
 * <p>Right shift opens and closes the editor, like Axiom. It is read from the keyboard rather than
 * through a {@code KeyMapping} on purpose: the editor is itself a screen, and Minecraft stops feeding
 * key presses into key mappings while a screen is open, so the same key could open the editor but
 * never close it again. Physical state is available whether a screen is open or not, and edge
 * detection here gives the same one-shot behaviour a mapping would.
 *
 * <p>P still cycles the viewport frame-fitting mode while the editor is open (a development knob for
 * the presentation recipe, see ADR-0007).
 */
public final class EditorKeybinds {

    private static boolean editorKeyWasDown;
    private static boolean frameModeWasDown;

    private EditorKeybinds() {
    }

    /** Drains edge-triggered keys; call once per client tick. */
    public static void poll(Minecraft client) {
        pollEditorKey(client);
        pollFrameMode(client);
    }

    private static void pollEditorKey(Minecraft client) {
        boolean down = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT);
        boolean pressed = down && !editorKeyWasDown;
        editorKeyWasDown = down;
        if (pressed) {
            EditorSession.toggle(client);
        }
    }

    private static void pollFrameMode(Minecraft client) {
        if (!EditorViewport.isActive()) {
            frameModeWasDown = false;
            return;
        }
        boolean down = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_P);
        if (down && !frameModeWasDown) {
            EditorViewport.cycleFrameMode();
        }
        frameModeWasDown = down;
    }
}
