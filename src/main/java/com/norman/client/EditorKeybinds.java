package com.norman.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.ldlib.EditorSession;
import com.norman.client.tool.EditorTools;
import com.norman.client.viewport.EditorViewport;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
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
 * the presentation recipe, see ADR-0007). Number keys {@code 1}/{@code 2} switch tools when no text
 * field has focus.
 */
public final class EditorKeybinds {

    private static boolean editorKeyWasDown;
    private static boolean frameModeWasDown;
    private static boolean tool1WasDown;
    private static boolean tool2WasDown;
    private static boolean airToggleWasDown;
    private static boolean lockSelectionWasDown;
    private static boolean clearSelectionWasDown;

    private EditorKeybinds() {
    }

    /** Drains edge-triggered keys; call once per client tick. */
    public static void poll(Minecraft client) {
        pollEditorKey(client);
        pollFrameMode(client);
        pollToolHotkeys(client);
        pollToolActions(client);
        pollSelectionHotkeys(client);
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
        if (!EditorViewport.isActive() || EditorSession.isTextInputFocused()) {
            frameModeWasDown = false;
            return;
        }
        boolean down = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_P);
        if (down && !frameModeWasDown) {
            EditorViewport.cycleFrameMode();
        }
        frameModeWasDown = down;
    }

    private static void pollToolHotkeys(Minecraft client) {
        if (!EditorViewport.isActive() || EditorSession.isTextInputFocused()) {
            tool1WasDown = false;
            tool2WasDown = false;
            return;
        }
        boolean down1 = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_1);
        if (down1 && !tool1WasDown) {
            EditorTools.select(EditorTools.CAMERA_MOVE);
        }
        tool1WasDown = down1;

        boolean down2 = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_2);
        if (down2 && !tool2WasDown) {
            EditorTools.select(EditorTools.BOX_SELECT);
        }
        tool2WasDown = down2;
    }

    private static void pollToolActions(Minecraft client) {
        if (!EditorViewport.isActive()
                || EditorSession.isTextInputFocused()
                || EditorTools.active() != EditorTools.BOX_SELECT) {
            airToggleWasDown = false;
            return;
        }
        boolean downX = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_X);
        if (downX && !airToggleWasDown) {
            EditorTools.BOX_SELECT.toggleAirTargetMode();
        }
        airToggleWasDown = downX;
    }

    private static void pollSelectionHotkeys(Minecraft client) {
        if (!EditorViewport.isActive() || EditorSession.isTextInputFocused()) {
            lockSelectionWasDown = false;
            clearSelectionWasDown = false;
            return;
        }
        var window = client.getWindow();
        boolean downEnter = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_ENTER)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_KP_ENTER);
        if (downEnter && !lockSelectionWasDown) {
            EditorTools.BOX_SELECT.toggleSelectionLock();
        }
        lockSelectionWasDown = downEnter;

        boolean downClear = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_DELETE)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_BACKSPACE);
        if (downClear && !clearSelectionWasDown) {
            boolean hasAnySelection = EditorTools.BOX_SELECT.liveDisplayBox() != null
                    || ClientSelectionState.current().present()
                    || !ClientSelectionState.current().note().isEmpty();
            if (hasAnySelection) {
                EditorTools.BOX_SELECT.clearSelection();
            }
        }
        clearSelectionWasDown = downClear;
    }
}
