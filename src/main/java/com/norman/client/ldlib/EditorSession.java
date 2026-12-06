package com.norman.client.ldlib;

import com.lowdragmc.lowdraglib2.LDLib2;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIScreen;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextArea;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.norman.client.EditorClientNetwork;
import com.norman.client.EmbeddedMachineGuiHost;
import com.norman.client.history.ClientHistoryEntry;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.ldlib.ui.HighRiskConfirmDialog;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientTelemetryManager;
import com.norman.client.tool.EditorTool;
import com.norman.client.tool.EditorTools;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportLog;
import com.norman.openworldeditor.network.protocol.ClientEditorState;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.EditorStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Client-side lifetime of the editor: opens and closes the LDLib2 editor window and keeps the
 * viewport renderer, the vanilla HUD and the camera controller in step with it.
 *
 * <p>The key itself is polled in {@code EditorKeybinds}: the editor is a screen, and Minecraft stops
 * feeding key mappings while one is open, so the same physical key has to both open and close it.
 * Opening hides the vanilla HUD (Axiom-style: no hotbar, no crosshair) and closing restores whatever
 * it was before, so a player who edits with F1 toggled does not get the HUD forced back on.
 *
 * <p>The editor window can also close itself (its title-bar X, the File menu, a project closing).
 * {@link #tick} notices that the screen is gone and performs the same cleanup, so the viewport
 * renderer never keeps rendering an invisible world.
 */
public final class EditorSession {

    private static final Identifier WINDOW_ID = LDLib2.id("openworldeditor");
    private static final long ENTER_TIMEOUT_NANOS = 2_000_000_000L;

    private static boolean open;
    private static boolean enterPending;
    private static long enterRequestedAtNanos;
    private static EditorWindow window;
    private static ClientLevel openedLevel;
    /** True while the editor is temporarily suspended so the player can use a native machine GUI. */
    private static boolean suspendedForMachineGui;
    private static boolean sawForeignScreen;
    private static long suspendedAtNanos;
    private static ClientHistoryEntry.CameraPose savedCameraPose;
    private static EditorTool savedTool;
    /** True while the editor hid the HUD, i.e. it was visible when the editor opened. */
    private static boolean hidHud;
    /** GUI scale that was in effect before the editor forced its own, or {@code null} if unchanged. */
    private static Integer savedGuiScale;
    /** Ticks since the editor opened; used to notice a window resize. */
    private static int guiScaleTicks;

    private EditorSession() {
    }

    public static boolean isOpen() {
        return open;
    }

    /**
     * Toggles the editor. Entering requests server authorization first via
     * {@link EditorClientNetwork#requestEnter()}; closing notifies the server immediately.
     */
    public static void toggle(Minecraft client) {
        if (open) {
            close(client);
            return;
        }
        if (client.gui.screen() != null || client.level == null || client.player == null) {
            return;
        }
        long now = System.nanoTime();
        if (enterPending && now - enterRequestedAtNanos < ENTER_TIMEOUT_NANOS) {
            return;
        }
        enterPending = true;
        enterRequestedAtNanos = now;
        EditorClientNetwork.requestEnter();
        ViewportLog.event("editor: requested server authorization");
    }

    /** Applies an authoritative {@link EditorStatePayload} pushed by the server. */
    public static void onServerState(Minecraft client, EditorStatePayload payload) {
        boolean wasPending = enterPending;
        enterPending = false;
        if (payload.active()) {
            if (!open) {
                if (client.gui.screen() == null && client.level != null && client.player != null) {
                    openAuthorized(client);
                } else {
                    EditorClientNetwork.sendExit();
                }
            }
            return;
        }
        if (open) {
            closeInternal(client, false);
        } else if (wasPending && client.player != null) {
            client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.enter_refused"));
            ViewportLog.event("editor: enter request refused by server");
        }
    }

    private static void openAuthorized(Minecraft client) {
        if (open || client.level == null || client.player == null || client.gui.screen() != null) {
            return;
        }
        ViewportLog.resetBudget();
        EditorCameraController.resetViewMode();
        EditorTools.reset();
        ClientHistoryManager.reset();
        ClientBlueprintPreview.resetSessionState();
        ClientBlockPalette.disarmEyedropper();
        guiScaleTicks = 0;
        // A 4K window on GUI scale auto ends up around scale 6 (480x300 GUI px), which leaves the
        // dock panes too small for their content and the cube. The editor picks a scale that gives it
        // a ~960 px-wide working area and puts the player's scale back when it closes.
        applyEditorGuiScale(client);
        // Activate first: the viewport renderer has to render into the target before the view element
        // draws it, and the view element's first frame reports the docked rectangle.
        EditorViewport.setActive(true);
        // The editor owns the whole screen: the HUD (crosshair included) is not part of its UI. The
        // viewport itself deliberately draws no crosshair. 26.2 has no hideGui option any more; the
        // HUD is hidden through its own toggle, and only if it was visible to begin with.
        hidHud = false;
        if (!client.gui.hud.isHidden()) {
            client.gui.hud.toggle();
            hidHud = true;
        }

        open = true;
        openedLevel = client.level;
        EditorWindow shown;
        try {
            shown = EditorWindow.show(WINDOW_ID, ViewportEditor::new);
        } catch (Throwable t) {
            ViewportLog.event("editor: failed to open ViewportEditor: {}", t.toString());
            org.slf4j.LoggerFactory.getLogger("openworldeditor").error("Failed to open ViewportEditor", t);
            open = false;
            openedLevel = null;
            EditorViewport.setActive(false);
            restoreHud(client);
            restoreEditorGuiScale(client);
            EditorClientNetwork.sendExit();
            return;
        }
        if (shown == null) {
            // Already hosted in a window of its own. The game-window session cannot manage that host,
            // so undo the activation instead of leaving a viewport with no screen behind it.
            ViewportLog.event("editor: already open in a separate OS window, not taking it over");
            open = false;
            openedLevel = null;
            EditorViewport.setActive(false);
            restoreHud(client);
            restoreEditorGuiScale(client);
            EditorClientNetwork.sendExit();
            return;
        }
        window = shown;
        ClientBlockPalette.setHighRiskConfirmHandler((req, onConfirm) -> {
            var ui = activeModularUI();
            if (ui == null) {
                onConfirm.run();
            } else {
                HighRiskConfirmDialog.show(ui, req.operationName(), req.state(), onConfirm);
            }
        });
        ClientTelemetryManager.setOpenMachineGuiHandler(pos -> openMachineGui(client, pos));
        ViewportLog.event("editor: opened {} (right shift closes)", WINDOW_ID);
    }

    /** Closes the editor and restores the player pose, the camera and the HUD. */
    public static void close(Minecraft client) {
        closeInternal(client, true);
    }

    private static void closeInternal(Minecraft client, boolean notifyServer) {
        if (!open) {
            return;
        }
        open = false;
        enterPending = false;
        EditorWindow closing = window;
        window = null;
        openedLevel = null;
        // The player pose is restored here, before the screen goes away, so the next frame's main
        // camera is already the player again.
        EmbeddedMachineGuiHost.forceClose(client);
        EditorTools.reset();
        ClientHistoryManager.reset();
        ClientBlueprintPreview.resetSessionState();
        ClientTelemetryManager.closeAll();
        ClientBlockPalette.disarmEyedropper();
        ClientSelectionState.reset();
        LdlibImeBridge.reset(client);
        EditorViewport.setPresentationRect(null);
        EditorViewport.setActive(false);
        EditorCameraController.resetViewMode();
        if (closing != null) {
            closing.closeWindow();
        }
        if (client.gui.screen() != null) {
            client.gui.setScreen(null);
        }
        restoreHud(client);
        scheduleEditorGuiScaleRestore(client);
        if (notifyServer) {
            EditorClientNetwork.sendExit();
        }
        ViewportLog.event("editor: closed");
    }

    /**
     * Cleans up client editor state on disconnect or world/dimension switch without attempting to
     * restore the player's pose into the new/missing level, and releases the off-screen GPU target.
     */
    public static void onDisconnectOrLevelChange(Minecraft client) {
        boolean hasState = open || enterPending || savedGuiScale != null || hidHud
                || EditorViewport.targetOrNull() != null
                || ClientEditorState.isActive()
                || ClientSelectionState.current().present();
        if (!hasState) {
            return;
        }
        open = false;
        enterPending = false;
        EditorWindow closing = window;
        window = null;
        openedLevel = null;
        EmbeddedMachineGuiHost.forceClose(client);
        EditorTools.reset();
        EditorTools.FOUNDATION.resetWorldState();
        ClientEditorState.reset();
        ClientBlueprintPreview.resetSessionState();
        ClientTelemetryManager.closeAll();
        ClientSelectionState.reset();
        suspendedForMachineGui = false;
        sawForeignScreen = false;
        savedCameraPose = null;
        savedTool = null;
        LdlibImeBridge.reset(client);
        EditorViewport.resetWithoutRestore();
        EditorCameraController.resetViewMode();
        if (closing != null) {
            closing.closeWindow();
            scheduleEditorGuiScaleRestore(client);
        } else {
            restoreEditorGuiScale(client);
        }
        if (client.gui.screen() instanceof ModularUIScreen) {
            client.gui.setScreen(null);
        }
        restoreHud(client);
        ViewportLog.event("editor: cleaned up after disconnect or level change");
    }

    /**
     * Temporarily suspends the editor UI so a native machine container {@code Screen} can open
     * cleanly, preserving camera pose, active tool, selection, and telemetry cards.
     */
    public static void openMachineGui(Minecraft client, BlockPos pos) {
        if (!open || client == null || pos == null || client.level == null || client.player == null) {
            return;
        }
        if (EmbeddedMachineGuiHost.isHostingActive()) {
            EmbeddedMachineGuiHost.requestSwitch(client, pos);
            return;
        }
        if (client.gui.screen() instanceof ModularUIScreen editorScreen) {
            EmbeddedMachineGuiHost.requestOpen(client, editorScreen, pos);
            return;
        }
        savedCameraPose = EditorCameraController.capturePose();
        savedTool = EditorTools.active();
        suspendedForMachineGui = true;
        sawForeignScreen = false;
        suspendedAtNanos = System.nanoTime();
        open = false;

        EditorWindow closing = window;
        window = null;
        LdlibImeBridge.reset(client);
        EditorViewport.setPresentationRect(null);
        EditorViewport.setActive(false);
        if (closing != null) {
            closing.closeWindow();
        }
        if (client.gui.screen() != null) {
            client.gui.setScreen(null);
        }
        restoreHud(client);
        scheduleEditorGuiScaleRestore(client);
        EditorClientNetwork.sendOpenMachineGui(pos);
    }

    private static void resumeFromMachineGui(Minecraft client) {
        if (client == null || client.level == null || client.player == null || client.gui.screen() != null) {
            return;
        }
        applyEditorGuiScale(client);
        EditorViewport.setActive(true);
        if (savedCameraPose != null) {
            EditorCameraController.restorePose(savedCameraPose);
            savedCameraPose = null;
        }
        if (savedTool != null) {
            EditorTools.select(savedTool);
            savedTool = null;
        }
        hidHud = false;
        if (!client.gui.hud.isHidden()) {
            client.gui.hud.toggle();
            hidHud = true;
        }
        open = true;
        openedLevel = client.level;
        EditorWindow shown;
        try {
            shown = EditorWindow.show(WINDOW_ID, ViewportEditor::new);
        } catch (Throwable t) {
            ViewportLog.event("editor: failed to open ViewportEditor: {}", t.toString());
            org.slf4j.LoggerFactory.getLogger("openworldeditor").error("Failed to open ViewportEditor", t);
            open = false;
            openedLevel = null;
            EditorViewport.setActive(false);
            restoreHud(client);
            restoreEditorGuiScale(client);
            EditorClientNetwork.sendExit();
            return;
        }
        if (shown == null) {
            open = false;
            EditorViewport.setActive(false);
            restoreHud(client);
            restoreEditorGuiScale(client);
            EditorClientNetwork.sendExit();
            return;
        }
        window = shown;
        ClientTelemetryManager.resubscribeAll();
        ClientBlockPalette.setHighRiskConfirmHandler((req, onConfirm) -> {
            var ui = activeModularUI();
            if (ui == null) {
                onConfirm.run();
            } else {
                HighRiskConfirmDialog.show(ui, req.operationName(), req.state(), onConfirm);
            }
        });
        ClientTelemetryManager.setOpenMachineGuiHandler(pos -> openMachineGui(client, pos));
    }

    /**
     * Called every client tick: detects disconnect/level change, suspended machine GUI close,
     * or the window closing itself (title-bar X, File menu) and runs the matching cleanup.
     */
    public static void tick(Minecraft client) {
        EmbeddedMachineGuiHost.tick(client);
        if (EmbeddedMachineGuiHost.isHostingActive() || EmbeddedMachineGuiHost.isPendingOpen()) {
            return;
        }
        if (suspendedForMachineGui) {
            if (client.level == null || client.player == null || client.level != openedLevel) {
                suspendedForMachineGui = false;
                sawForeignScreen = false;
                onDisconnectOrLevelChange(client);
                return;
            }
            var screen = client.gui.screen();
            if (screen != null && !(screen instanceof ModularUIScreen)) {
                sawForeignScreen = true;
            } else if ((sawForeignScreen && screen == null)
                    || (!sawForeignScreen && System.nanoTime() - suspendedAtNanos > 2_000_000_000L)) {
                suspendedForMachineGui = false;
                sawForeignScreen = false;
                EditorClientNetwork.sendResumeEditorAfterGui();
                resumeFromMachineGui(client);
            }
            return;
        }
        if (enterPending && System.nanoTime() - enterRequestedAtNanos >= ENTER_TIMEOUT_NANOS) {
            enterPending = false;
        }
        if (open && (client.level == null || client.player == null || client.level != openedLevel)) {
            onDisconnectOrLevelChange(client);
            return;
        }
        if (open && client.gui.screen() == null) {
            open = false;
            enterPending = false;
            window = null;
            openedLevel = null;
            EditorTools.reset();
            ClientBlueprintPreview.resetSessionState();
            ClientSelectionState.reset();
            LdlibImeBridge.reset(client);
            EditorViewport.setPresentationRect(null);
            EditorViewport.setActive(false);
            EditorCameraController.resetViewMode();
            restoreHud(client);
            scheduleEditorGuiScaleRestore(client);
            EditorClientNetwork.sendExit();
            ViewportLog.event("editor: closed from its own UI");
            return;
        }
        if (open) {
            LdlibImeBridge.syncFocus(client);
        }
        if (open && ++guiScaleTicks % 20 == 0) {
            // The window can be resized or maximized after the editor opened (quickPlay starts it in
            // a small window); the editor scale has to follow or the whole UI ends up microscopic.
            applyEditorGuiScale(client);
        }
    }

    /**
     * Whether the focused element is currently a text input.
     *
     * <p>The camera controller reads the physical movement keys every tick (key mappings do not fire
     * while a screen is open), so typing into an LDLib2 text field would otherwise fly the camera
     * around behind the dialog. The controller asks this before building its movement input.
     */
    public static boolean isTextInputFocused() {
        ModularUIScreen screen = activeEditorScreen();
        if (screen == null) {
            return false;
        }
        var ui = screen.getModularUI();
        var focused = ui == null ? null : ui.getFocusedElement();
        return focused instanceof TextField || focused instanceof TextArea;
    }

    private static com.lowdragmc.lowdraglib2.gui.ui.ModularUI activeModularUI() {
        ModularUIScreen screen = activeEditorScreen();
        return screen == null ? null : screen.getModularUI();
    }

    /**
     * Whether a modal LDLib2 {@link Dialog} (e.g. block picker or blueprint save/load) is
     * currently displayed on top of the editor workspace.
     */
    public static boolean isModalDialogOpen() {
        ModularUIScreen screen = activeEditorScreen();
        if (screen == null) {
            return false;
        }
        var ui = screen.getModularUI();
        if (ui == null || ui.ui == null || ui.ui.rootElement == null) {
            return false;
        }
        for (UIElement child : ui.ui.rootElement.getChildren()) {
            if (child instanceof Dialog && child.isDisplayed()) {
                return true;
            }
        }
        return false;
    }

    private static ModularUIScreen activeEditorScreen() {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof ModularUIScreen screen) {
            return screen;
        }
        if (EmbeddedMachineGuiHost.preservedEditorScreen() instanceof ModularUIScreen preserved) {
            return preserved;
        }
        return null;
    }

    /**
     * Roughly how wide the editor's working area should be in GUI pixels. The editor UI is laid out
     * proportionally, so a very high auto GUI scale (4K window, scale 6 → 480 px) leaves the right
     * pane too narrow for the view cube and its captions.
     */
    private static final int EDITOR_GUI_WIDTH = 960;

    /** Forces a GUI scale that gives the editor a usable working area; remembers the old one. */
    private static void applyEditorGuiScale(Minecraft client) {
        var window = client.getWindow();
        int target = Math.max(1, Math.min(4, Math.round(window.getWidth() / (float) EDITOR_GUI_WIDTH)));
        if (window.getGuiScale() == target) {
            return;
        }
        // Only the first call records the player's scale; later calls are the window being resized or
        // maximized while the editor is open, and must not overwrite the value to restore.
        if (savedGuiScale == null) {
            savedGuiScale = client.options.guiScale().get();
        }
        int previous = window.getGuiScale();
        client.options.guiScale().set(target);
        client.resizeGui();
        ViewportLog.event("editor: gui scale {} -> {} ({}x{} px window)", previous, target,
                window.getWidth(), window.getHeight());
    }

    /**
     * Queues the player's GUI scale restore for after the current tick.
     *
     * <p>{@code EditorWindow} records the GUI scale in its constructor and schedules its own restore
     * while the closing screen is still current — it recorded the editor's scale (we changed the
     * scale before creating it), so it would put the player back at the editor scale. Scheduling ours
     * afterwards makes the player's original value the one that wins.
     */
    private static void scheduleEditorGuiScaleRestore(Minecraft client) {
        if (savedGuiScale == null) {
            return;
        }
        client.schedule(() -> restoreEditorGuiScale(client));
    }

    /** Puts the player's GUI scale back, if the editor changed it. */
    private static void restoreEditorGuiScale(Minecraft client) {
        if (savedGuiScale == null) {
            return;
        }
        int saved = savedGuiScale;
        savedGuiScale = null;
        if (client.options.guiScale().get() != saved) {
            client.options.guiScale().set(saved);
            client.resizeGui();
            ViewportLog.event("editor: gui scale restored to {}", saved);
        }
    }

    /** Puts the HUD back on if the editor hid it and the player has not re-shown it meanwhile. */
    private static void restoreHud(Minecraft client) {
        if (!hidHud) {
            return;
        }
        hidHud = false;
        if (client.gui.hud.isHidden()) {
            client.gui.hud.toggle();
        }
    }
}
