package com.norman.client.ui.mc26;

import com.norman.client.EditorClientNetwork;
import com.norman.client.EmbeddedMachineGuiHost;
import com.norman.client.history.ClientHistoryEntry;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientTelemetryManager;
import com.norman.client.tool.EditorTool;
import com.norman.client.tool.EditorTools;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.editor.EditorWorkspace;
import com.norman.client.ui.editor.HighRiskConfirmModal;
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

/**
 * Client-side lifetime of the editor: opens and closes {@link Mc26EditorScreen} and keeps the
 * viewport renderer, vanilla HUD, GUI scale, and camera controller in step with it.
 */
public final class EditorSession {

    private static final long ENTER_TIMEOUT_NANOS = 2_000_000_000L;
    private static final int EDITOR_GUI_WIDTH = 960;

    private static boolean open;
    private static boolean enterPending;
    private static long enterRequestedAtNanos;
    private static ClientLevel openedLevel;
    private static boolean suspendedForMachineGui;
    private static boolean sawForeignScreen;
    private static long suspendedAtNanos;
    private static ClientHistoryEntry.CameraPose savedCameraPose;
    private static EditorTool savedTool;
    private static boolean hidHud;
    private static Integer savedGuiScale;
    private static int guiScaleTicks;

    private EditorSession() {
    }

    public static boolean isOpen() {
        return open;
    }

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

        applyEditorGuiScale(client);
        EditorViewport.setActive(true);

        hidHud = false;
        if (!client.gui.hud.isHidden()) {
            client.gui.hud.toggle();
            hidHud = true;
        }

        open = true;
        openedLevel = client.level;
        try {
            EditorWorkspace workspace = new EditorWorkspace(
                    new Mc26UiPlatform(client),
                    () -> close(client),
                    pos -> openMachineGui(client, pos));
            Mc26EditorScreen screen = new Mc26EditorScreen(workspace.root());
            client.gui.setScreen(screen);
        } catch (Throwable t) {
            ViewportLog.event("editor: failed to open Mc26EditorScreen: {}", t.toString());
            org.slf4j.LoggerFactory.getLogger("openworldeditor").error("Failed to open Mc26EditorScreen", t);
            open = false;
            openedLevel = null;
            EditorViewport.setActive(false);
            restoreHud(client);
            restoreEditorGuiScale(client);
            EditorClientNetwork.sendExit();
            return;
        }

        ClientBlockPalette.setHighRiskConfirmHandler((req, onConfirm) -> {
            UiRoot uiRoot = activeUiRoot();
            if (uiRoot == null) {
                onConfirm.run();
            } else {
                HighRiskConfirmModal.show(uiRoot, req.operationName(), req.state(), onConfirm);
            }
        });
        ClientTelemetryManager.setOpenMachineGuiHandler(pos -> openMachineGui(client, pos));
        ViewportLog.event("editor: opened native UI (right shift closes)");
    }

    public static void close(Minecraft client) {
        closeInternal(client, true);
    }

    private static void closeInternal(Minecraft client, boolean notifyServer) {
        if (!open) {
            return;
        }
        open = false;
        enterPending = false;
        openedLevel = null;

        EmbeddedMachineGuiHost.forceClose(client);
        Mc26EditorScreen active = activeEditorScreen();
        if (active != null) {
            active.resetIme(client);
        }
        EditorTools.reset();
        ClientHistoryManager.reset();
        ClientBlueprintPreview.resetSessionState();
        ClientTelemetryManager.closeAll();
        ClientBlockPalette.disarmEyedropper();
        ClientSelectionState.reset();
        EditorViewport.setPresentationRect(null);
        EditorViewport.setActive(false);
        EditorCameraController.resetViewMode();

        if (client.gui.screen() != null) {
            client.gui.setScreen(null);
        }
        restoreHud(client);
        restoreEditorGuiScale(client);
        if (notifyServer) {
            EditorClientNetwork.sendExit();
        }
        ViewportLog.event("editor: closed");
    }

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
        openedLevel = null;

        EmbeddedMachineGuiHost.forceClose(client);
        Mc26EditorScreen active = activeEditorScreen();
        if (active != null) {
            active.resetIme(client);
        }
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
        EditorViewport.resetWithoutRestore();
        EditorCameraController.resetViewMode();

        if (client.gui.screen() instanceof Mc26EditorScreen) {
            client.gui.setScreen(null);
        }
        restoreEditorGuiScale(client);
        restoreHud(client);
        ViewportLog.event("editor: cleaned up after disconnect or level change");
    }

    public static void openMachineGui(Minecraft client, BlockPos pos) {
        if (!open || client == null || pos == null || client.level == null || client.player == null) {
            return;
        }
        if (EmbeddedMachineGuiHost.isHostingActive()) {
            EmbeddedMachineGuiHost.requestSwitch(client, pos);
            return;
        }
        if (client.gui.screen() instanceof Mc26EditorScreen editorScreen) {
            EmbeddedMachineGuiHost.requestOpen(client, editorScreen, pos);
            return;
        }
        savedCameraPose = EditorCameraController.capturePose();
        savedTool = EditorTools.active();
        suspendedForMachineGui = true;
        sawForeignScreen = false;
        suspendedAtNanos = System.nanoTime();
        open = false;

        EditorViewport.setPresentationRect(null);
        EditorViewport.setActive(false);
        if (client.gui.screen() != null) {
            client.gui.setScreen(null);
        }
        restoreHud(client);
        restoreEditorGuiScale(client);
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
        try {
            EditorWorkspace workspace = new EditorWorkspace(
                    new Mc26UiPlatform(client),
                    () -> close(client),
                    pos -> openMachineGui(client, pos));
            client.gui.setScreen(new Mc26EditorScreen(workspace.root()));
        } catch (Throwable t) {
            ViewportLog.event("editor: failed to resume Mc26EditorScreen: {}", t.toString());
            open = false;
            openedLevel = null;
            EditorViewport.setActive(false);
            restoreHud(client);
            restoreEditorGuiScale(client);
            EditorClientNetwork.sendExit();
            return;
        }

        ClientTelemetryManager.resubscribeAll();
        ClientBlockPalette.setHighRiskConfirmHandler((req, onConfirm) -> {
            UiRoot uiRoot = activeUiRoot();
            if (uiRoot == null) {
                onConfirm.run();
            } else {
                HighRiskConfirmModal.show(uiRoot, req.operationName(), req.state(), onConfirm);
            }
        });
        ClientTelemetryManager.setOpenMachineGuiHandler(pos -> openMachineGui(client, pos));
    }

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
            if (screen != null && !(screen instanceof Mc26EditorScreen)) {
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
            openedLevel = null;
            EditorTools.reset();
            ClientBlueprintPreview.resetSessionState();
            ClientSelectionState.reset();
            EditorViewport.setPresentationRect(null);
            EditorViewport.setActive(false);
            EditorCameraController.resetViewMode();
            restoreHud(client);
            restoreEditorGuiScale(client);
            EditorClientNetwork.sendExit();
            ViewportLog.event("editor: closed from its own UI");
            return;
        }
        if (open && ++guiScaleTicks % 20 == 0) {
            applyEditorGuiScale(client);
        }
    }

    public static boolean isTextInputFocused() {
        Mc26EditorScreen screen = activeEditorScreen();
        return screen != null && screen.isTextInputFocused();
    }

    public static boolean isModalDialogOpen() {
        Mc26EditorScreen screen = activeEditorScreen();
        return screen != null && screen.isModalDialogOpen();
    }

    private static UiRoot activeUiRoot() {
        Mc26EditorScreen screen = activeEditorScreen();
        return screen == null ? null : screen.uiRoot();
    }

    private static Mc26EditorScreen activeEditorScreen() {
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof Mc26EditorScreen screen) {
            return screen;
        }
        if (EmbeddedMachineGuiHost.preservedEditorScreen() instanceof Mc26EditorScreen preserved) {
            return preserved;
        }
        return null;
    }

    private static void applyEditorGuiScale(Minecraft client) {
        var window = client.getWindow();
        int target = Math.max(1, Math.min(4, Math.round(window.getWidth() / (float) EDITOR_GUI_WIDTH)));
        if (window.getGuiScale() == target) {
            return;
        }
        if (savedGuiScale == null) {
            savedGuiScale = client.options.guiScale().get();
        }
        int previous = window.getGuiScale();
        client.options.guiScale().set(target);
        client.resizeGui();
        ViewportLog.event("editor: gui scale {} -> {} ({}x{} px window)", previous, target,
                window.getWidth(), window.getHeight());
    }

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
