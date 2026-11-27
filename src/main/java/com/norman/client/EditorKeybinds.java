package com.norman.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.ldlib.LdlibEditorSpike;
import com.norman.client.viewport.EditorScreen;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportLog;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/**
 * The one key that matters for the viewport spike: toggling the editor.
 *
 * <p>Uses a real {@link KeyMapping} so Minecraft owns the edge detection and the key shows up in the
 * controls screen. The editor state is client-local for now; the server session arrives later.
 */
public final class EditorKeybinds {

    private static KeyMapping toggle;
    private static boolean frameModeWasDown;
    private static boolean ldlibEditorWasDown;

    private EditorKeybinds() {
    }

    /** Registers the editor toggle on NeoForge's mod-bus key-mapping event. */
    public static void register(RegisterKeyMappingsEvent event) {
        toggle = new KeyMapping(
                "key.openworldeditor.toggle", GLFW.GLFW_KEY_O, KeyMapping.Category.MISC);
        event.register(toggle);
    }

    /** Drains queued clicks; call once per client tick. */
    public static void poll(Minecraft client) {
        if (toggle == null) {
            return;
        }
        while (toggle.consumeClick()) {
            setEditorOpen(client, !EditorViewport.isActive());
        }
        pollFrameMode(client);
        pollLdlibEditor(client);
        // The screen can be closed by other means (ESC is handled by the screen itself, the LDLib2
        // editor closes itself); keep the viewport state and the screen in sync so the renderer never
        // runs without visible geometry.
        if (EditorViewport.isActive() && client.gui.screen() == null) {
            EditorViewport.setActive(false);
        }
    }

    /**
     * L toggles the LDLib2 editor spike. Read from the physical key: the LDLib2 editor is itself a
     * screen, and Minecraft stops feeding key mappings while a screen is open, so closing it again
     * needs the same physical read.
     */
    private static void pollLdlibEditor(Minecraft client) {
        boolean down = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_L);
        if (down && !ldlibEditorWasDown) {
            LdlibEditorSpike.toggle(client);
        }
        ldlibEditorWasDown = down;
    }

    /**
     * P cycles the frame-fitting mode (letterbox / widen / native).
     *
     * <p>Read from the physical key rather than through a {@link KeyMapping}: Minecraft stops feeding
     * key presses into key mappings while a screen is open, and this key is only useful with the
     * editor screen open.
     */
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

    private static void setEditorOpen(Minecraft client, boolean open) {
        if (open) {
            if (client.player == null || client.level == null) {
                return;
            }
            ViewportLog.resetBudget();
            EditorViewport.setActive(true);
            client.gui.setScreen(new EditorScreen());
        } else {
            EditorViewport.setActive(false);
            if (client.gui.screen() instanceof EditorScreen) {
                client.gui.setScreen(null);
            }
        }
    }
}
