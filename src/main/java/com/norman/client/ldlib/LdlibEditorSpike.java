package com.norman.client.ldlib;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * The verification spike for the LDLib2 editor framework: opens a real {@code EditorWindow} whose
 * center view hosts the world viewport, so the two unknowns can be checked in game — can the
 * viewport target be presented inside LDLib2's UI, and can the mouse drive the editor camera from
 * inside an LDLib2 view?
 *
 * <p>Deliberately separate from the old {@code EditorScreen}: the working vanilla-screen viewport
 * stays untouched behind the O key while this spike is bound to <b>L</b>.
 */
public final class LdlibEditorSpike {

    public static final Identifier WINDOW_ID = LDLib2.id("viewport_editor");

    private static boolean open;
    private static EditorWindow window;

    private LdlibEditorSpike() {
    }

    public static boolean isOpen() {
        return open;
    }

    /** Toggles the LDLib2 editor (called from the client tick when the physical L key goes down). */
    public static void toggle(Minecraft client) {
        if (open) {
            close(client);
        } else {
            open(client);
        }
    }

    private static void open(Minecraft client) {
        if (client.level == null || client.player == null) {
            return;
        }
        // Activate first: the viewport renderer needs to render into the target before the view draws.
        EditorViewport.setActive(true);
        open = true;
        window = EditorWindow.show(WINDOW_ID, ViewportEditor::new);
        ViewportLog.event("ldlib editor: opened window {} -> {}", WINDOW_ID, window == null ? "none" : window);
    }

    private static void close(Minecraft client) {
        open = false;
        EditorViewport.setActive(false);
        EditorViewport.setPresentationRect(null);
        if (window != null) {
            window.closeWindow();
            window = null;
        }
        if (client.gui.screen() != null) {
            client.gui.setScreen(null);
        }
        ViewportLog.event("ldlib editor: closed");
    }

    /** Keeps the viewport state in sync when the editor window closes itself (File &gt; Exit). */
    public static void tick(Minecraft client) {
        if (open && client.gui.screen() == null) {
            open = false;
            window = null;
            EditorViewport.setActive(false);
            EditorViewport.setPresentationRect(null);
        }
    }
}
