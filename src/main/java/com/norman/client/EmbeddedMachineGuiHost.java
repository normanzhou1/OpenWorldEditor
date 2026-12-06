package com.norman.client;

import com.norman.client.mixin.AbstractContainerScreenAccessor;
import com.norman.client.tool.ClientTelemetryManager;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.ui.FloatingWindowBounds;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jspecify.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/**
 * Hosts native {@link AbstractContainerScreen} machine GUIs as a transparent, draggable floating
 * window directly inside the live editor viewport (Plan A experiment), keeping the underlying
 * editor {@code Screen} alive and forwarding outside-window camera orbit/look/dolly/flight.
 *
 * <p>Must not import any LDLib2 classes (enforced by {@code ArchitectureContractTest}).
 */
public final class EmbeddedMachineGuiHost {

    private static final long OPEN_TIMEOUT_NANOS = 2_000_000_000L;

    private static Screen preservedEditorScreen;
    private static boolean pendingOpen;
    private static long pendingOpenAtNanos;
    private static BlockPos pendingSwitchPos;
    private static boolean hostingActive;
    private static BlockPos activeMachinePos;

    private static Integer savedLeft;
    private static Integer savedTop;
    private static int preservedW;
    private static int preservedH;

    private static boolean draggingWindow;
    private static double dragOffsetX;
    private static double dragOffsetY;
    private static boolean viewportOrbiting;
    private static boolean viewportLooking;

    private EmbeddedMachineGuiHost() {
    }

    /** Registers NeoForge screen event hooks for embedded container positioning & pointer routing. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(EmbeddedMachineGuiHost::onScreenInitPost);
        NeoForge.EVENT_BUS.addListener(EmbeddedMachineGuiHost::onMousePressedPre);
        NeoForge.EVENT_BUS.addListener(EmbeddedMachineGuiHost::onMouseDraggedPre);
        NeoForge.EVENT_BUS.addListener(EmbeddedMachineGuiHost::onMouseReleasedPre);
        NeoForge.EVENT_BUS.addListener(EmbeddedMachineGuiHost::onMouseScrolledPre);
    }

    public static boolean isPendingOpen() {
        return pendingOpen;
    }

    public static boolean isHostingActive() {
        return hostingActive;
    }

    public static boolean isPlayerAnchored() {
        return pendingOpen || hostingActive;
    }

    /**
     * Initiates opening {@code pos} inside the floating host while preserving {@code editorScreen}.
     */
    public static void requestOpen(Minecraft client, Screen editorScreen, BlockPos pos) {
        if (client == null || editorScreen == null || pos == null) {
            return;
        }
        if (hostingActive && client.player != null) {
            pendingSwitchPos = pos.immutable();
            client.player.closeContainer();
            return;
        }
        preservedEditorScreen = editorScreen;
        preservedW = editorScreen.width;
        preservedH = editorScreen.height;
        activeMachinePos = pos.immutable();
        pendingOpen = true;
        pendingOpenAtNanos = System.nanoTime();
        EditorClientNetwork.sendOpenMachineGui(pos);
    }

    public static void tick(Minecraft client) {
        if (pendingOpen && !hostingActive && System.nanoTime() - pendingOpenAtNanos > OPEN_TIMEOUT_NANOS) {
            pendingOpen = false;
            pendingSwitchPos = null;
            preservedEditorScreen = null;
            activeMachinePos = null;
            EditorClientNetwork.sendResumeEditorAfterGui();
            if (client != null && client.player != null) {
                client.player.sendOverlayMessage(Component.literal("该方块没有可打开的操作界面"));
            }
        }
    }

    /**
     * True when WASD / Space / Shift camera flight should remain enabled behind the hosted GUI.
     */
    public static boolean allowsCameraFlight(Minecraft client) {
        if (!hostingActive || client == null) {
            return false;
        }
        if (client.gui.screen() instanceof AbstractContainerScreen<?> acs) {
            return !(acs.getFocused() instanceof EditBox box && box.canConsumeInput());
        }
        return false;
    }

    /** Force-tears down any active or pending embedded host (called when closing editor / disconnect). */
    public static void forceClose(Minecraft client) {
        if (!hostingActive && !pendingOpen && preservedEditorScreen == null) {
            return;
        }
        pendingSwitchPos = null;
        boolean wasAnchored = hostingActive || pendingOpen;
        hostingActive = false;
        pendingOpen = false;
        draggingWindow = false;
        endViewportDrags();
        Screen editorScreen = preservedEditorScreen;
        preservedEditorScreen = null;
        activeMachinePos = null;
        if (client != null && client.player != null && client.player.containerMenu != client.player.inventoryMenu) {
            client.player.closeContainer();
        }
        if (wasAnchored) {
            EditorClientNetwork.sendResumeEditorAfterGui();
        }
        if (client != null && editorScreen != null && client.gui.screen() != editorScreen) {
            // Let caller close or restore editor screen cleanly.
            editorScreen.removed();
        }
    }

    /**
     * Intercepts {@link net.minecraft.client.gui.Gui#setScreen} to keep {@link #preservedEditorScreen}
     * alive across opening and closing an embedded machine container GUI.
     */
    public static boolean handleSetScreen(
            Minecraft minecraft,
            @Nullable Screen current,
            @Nullable Screen incoming,
            boolean clientLevelTeardownInProgress,
            Runnable clearScreenLayers,
            Consumer<Screen> screenSetter) {
        if (!pendingOpen && !hostingActive) {
            return false;
        }
        if (clientLevelTeardownInProgress
                || incoming instanceof TitleScreen
                || incoming instanceof DeathScreen) {
            resetTransientState();
            return false;
        }

        // Case A: Opening the first embedded container screen over the live editor screen
        if (pendingOpen && !hostingActive && current == preservedEditorScreen && incoming != null) {
            var opening = new ScreenEvent.Opening(current, incoming);
            if (NeoForge.EVENT_BUS.post(opening).isCanceled()) {
                pendingOpen = false;
                preservedEditorScreen = null;
                activeMachinePos = null;
                EditorClientNetwork.sendResumeEditorAfterGui();
                return true;
            }
            Screen next = opening.getNewScreen();
            clearScreenLayers.run();
            screenSetter.accept(next);
            next.added();
            minecraft.mouseHandler.releaseMouse();
            KeyMapping.releaseAll();
            next.init(minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
            minecraft.updateTitle();
            pendingOpen = false;
            hostingActive = true;
            return true;
        }

        // Case B: Closing the embedded machine GUI -> seamlessly restore the preserved editor screen
        if (hostingActive && incoming == null) {
            if (minecraft.level == null || minecraft.player == null || minecraft.player.isDeadOrDying()) {
                resetTransientState();
                return false;
            }
            if (current != null) {
                NeoForge.EVENT_BUS.post(new ScreenEvent.Closing(current));
                current.removed();
            }
            clearScreenLayers.run();
            Screen restore = preservedEditorScreen;
            hostingActive = false;
            draggingWindow = false;
            endViewportDrags();

            int guiW = minecraft.getWindow().getGuiScaledWidth();
            int guiH = minecraft.getWindow().getGuiScaledHeight();
            screenSetter.accept(restore);
            if (restore != null && (preservedW != guiW || preservedH != guiH)) {
                restore.resize(guiW, guiH);
                preservedW = guiW;
                preservedH = guiH;
            }
            minecraft.mouseHandler.releaseMouse();
            KeyMapping.releaseAll();
            minecraft.updateTitle();

            BlockPos nextSwitch = pendingSwitchPos;
            pendingSwitchPos = null;
            if (nextSwitch != null && restore != null) {
                activeMachinePos = nextSwitch;
                pendingOpen = true;
                pendingOpenAtNanos = System.nanoTime();
                EditorClientNetwork.sendOpenMachineGui(nextSwitch);
            } else {
                preservedEditorScreen = null;
                activeMachinePos = null;
                EditorClientNetwork.sendResumeEditorAfterGui();
                ClientTelemetryManager.resubscribeAll();
            }
            return true;
        }

        // Case C: Secondary sub-screen inside machine GUI (e.g. NTM GUIScreenRecipeSelector)
        return false;
    }

    /**
     * Renders the live editor viewport behind the embedded machine GUI plus a compact Axiom-style
     * title bar & border frame instead of vanilla's full-screen black/blur backdrop.
     */
    public static boolean renderEmbeddedBackground(
            Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (!hostingActive || preservedEditorScreen == null || screen == preservedEditorScreen) {
            return false;
        }
        preservedEditorScreen.extractRenderState(graphics, -1000, -1000, partialTick);
        graphics.nextStratum();

        if (screen instanceof AbstractContainerScreen<?> acs) {
            AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
            int left = acc.openworldeditor$getLeftPos();
            int top = acc.openworldeditor$getTopPos();
            int imgW = acc.openworldeditor$getImageWidth();
            int imgH = acc.openworldeditor$getImageHeight();

            int fx0 = left - FloatingWindowBounds.FRAME_PADDING;
            int fy0 = top - FloatingWindowBounds.TITLE_BAR_HEIGHT;
            int fx1 = left + imgW + FloatingWindowBounds.FRAME_PADDING;
            int fy1 = top + imgH + FloatingWindowBounds.FRAME_PADDING;

            // Outer border + dark panel body
            graphics.fill(fx0 - 1, fy0 - 1, fx1 + 1, fy1 + 1, 0xFF3A4452);
            graphics.fill(fx0, fy0, fx1, fy1, 0xEE181C22);

            // Title bar
            graphics.fill(fx0, fy0, fx1, top, 0xFF232933);
            graphics.fill(fx0, top - 1, fx1, top, 0xFF3A4452);

            var font = Minecraft.getInstance().font;
            String titleStr = screen.getTitle().getString();
            int maxTitleW = Math.max(24, imgW - FloatingWindowBounds.CLOSE_BTN_WIDTH - FloatingWindowBounds.RESET_BTN_WIDTH - 12);
            if (font.width(titleStr) > maxTitleW) {
                titleStr = font.plainSubstrByWidth(titleStr, Math.max(12, maxTitleW - 8)) + "…";
            }
            graphics.text(font, Component.literal(titleStr), fx0 + 6, fy0 + 5, 0xFFEAEFF5, false);

            // [居中] button
            int closeRight = fx1 - 2;
            int closeLeft = closeRight - FloatingWindowBounds.CLOSE_BTN_WIDTH;
            int resetRight = closeLeft - FloatingWindowBounds.BTN_GAP;
            int resetLeft = resetRight - FloatingWindowBounds.RESET_BTN_WIDTH;
            int btnTop = fy0 + 2;
            int btnBottom = top - 2;

            boolean hoverReset = FloatingWindowBounds.isInResetButton(mouseX, mouseY, left, top, imgW);
            graphics.fill(resetLeft, btnTop, resetRight, btnBottom, hoverReset ? 0xFF3D4756 : 0xFF2B323D);
            graphics.text(font, Component.literal("居中"), resetLeft + 4, btnTop + 3, 0xFFD0D8E2, false);

            // [×] button
            boolean hoverClose = FloatingWindowBounds.isInCloseButton(mouseX, mouseY, left, top, imgW);
            graphics.fill(closeLeft, btnTop, closeRight, btnBottom, hoverClose ? 0xFFD64535 : 0xFF8C2A1E);
            graphics.text(font, Component.literal("×"), closeLeft + 5, btnTop + 3, 0xFFFFFFFF, false);
        } else {
            graphics.fill(0, 0, screen.width, screen.height, 0x66000000);
        }
        return true;
    }

    private static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (!hostingActive || !(event.getScreen() instanceof AbstractContainerScreen<?> acs)) {
            return;
        }
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
        int imgW = acc.openworldeditor$getImageWidth();
        int imgH = acc.openworldeditor$getImageHeight();
        int screenW = acs.width;
        int screenH = acs.height;

        int[] target;
        if (savedLeft != null && savedTop != null) {
            target = FloatingWindowBounds.clamp(savedLeft, savedTop, screenW, screenH, imgW, imgH);
        } else {
            var rect = EditorViewport.viewportRect();
            int vpRight = rect != null && rect.width() > 0 ? Math.round(rect.x() + rect.width()) : screenW;
            target = FloatingWindowBounds.defaultDockedPos(screenW, screenH, vpRight, imgW, imgH);
        }
        moveContainerScreenTo(acs, acc, target[0], target[1]);
    }

    private static void onMousePressedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!hostingActive || !(event.getScreen() instanceof AbstractContainerScreen<?> acs)) {
            return;
        }
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
        int left = acc.openworldeditor$getLeftPos();
        int top = acc.openworldeditor$getTopPos();
        int imgW = acc.openworldeditor$getImageWidth();
        int imgH = acc.openworldeditor$getImageHeight();
        double mx = event.getMouseX();
        double my = event.getMouseY();
        int btn = event.getButton();

        if (FloatingWindowBounds.isInTitleBar(mx, my, left, top, imgW)) {
            if (btn == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (FloatingWindowBounds.isInCloseButton(mx, my, left, top, imgW)) {
                    acs.onClose();
                } else if (FloatingWindowBounds.isInResetButton(mx, my, left, top, imgW)) {
                    savedLeft = null;
                    savedTop = null;
                    var rect = EditorViewport.viewportRect();
                    int vpRight = rect != null && rect.width() > 0 ? Math.round(rect.x() + rect.width()) : acs.width;
                    int[] target = FloatingWindowBounds.defaultDockedPos(acs.width, acs.height, vpRight, imgW, imgH);
                    moveContainerScreenTo(acs, acc, target[0], target[1]);
                } else {
                    draggingWindow = true;
                    dragOffsetX = mx - left;
                    dragOffsetY = my - top;
                }
                event.setCanceled(true);
            }
            return;
        }

        if (FloatingWindowBounds.isInFrame(mx, my, left, top, imgW, imgH)) {
            return;
        }

        // Outside the floating machine window: route pointer to the 3D editor viewport!
        Minecraft client = Minecraft.getInstance();
        if (btn == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            EditorCameraController.beginOrbit(client, mx, my);
            viewportOrbiting = true;
            event.setCanceled(true);
        } else if (btn == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            EditorCameraController.beginLook(client, mx, my);
            viewportLooking = true;
            event.setCanceled(true);
        } else if (btn == GLFW.GLFW_MOUSE_BUTTON_LEFT && acs.getMenu().getCarried().isEmpty()) {
            var window = client.getWindow();
            boolean altDown = window != null && (org.lwjgl.glfw.GLFW.glfwGetKey(window.handle(), GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                    || org.lwjgl.glfw.GLFW.glfwGetKey(window.handle(), GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS);
            if (altDown) {
                BlockPos hit = ViewportPicking.pickBlock(client, mx, my, ViewportPicking.REACH_BLOCKS);
                if (hit != null && !hit.equals(activeMachinePos) && client.player != null) {
                    pendingSwitchPos = hit.immutable();
                    client.player.closeContainer();
                    event.setCanceled(true);
                }
            }
        }
    }

    private static void onMouseDraggedPre(ScreenEvent.MouseDragged.Pre event) {
        if (!hostingActive || !(event.getScreen() instanceof AbstractContainerScreen<?> acs)) {
            return;
        }
        if (draggingWindow) {
            AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
            int imgW = acc.openworldeditor$getImageWidth();
            int imgH = acc.openworldeditor$getImageHeight();
            int rawLeft = (int) Math.round(event.getMouseX() - dragOffsetX);
            int rawTop = (int) Math.round(event.getMouseY() - dragOffsetY);
            int[] clamped = FloatingWindowBounds.clamp(rawLeft, rawTop, acs.width, acs.height, imgW, imgH);
            moveContainerScreenTo(acs, acc, clamped[0], clamped[1]);
            savedLeft = clamped[0];
            savedTop = clamped[1];
            event.setCanceled(true);
        }
    }

    private static void onMouseReleasedPre(ScreenEvent.MouseButtonReleased.Pre event) {
        if (!hostingActive) {
            return;
        }
        int btn = event.getButton();
        if (draggingWindow && btn == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            draggingWindow = false;
            event.setCanceled(true);
        }
        if (viewportOrbiting && btn == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            EditorCameraController.endOrbit();
            viewportOrbiting = false;
            event.setCanceled(true);
        }
        if (viewportLooking && btn == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            EditorCameraController.endLook();
            viewportLooking = false;
            event.setCanceled(true);
        }
    }

    private static void onMouseScrolledPre(ScreenEvent.MouseScrolled.Pre event) {
        if (!hostingActive || !(event.getScreen() instanceof AbstractContainerScreen<?> acs)) {
            return;
        }
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
        int left = acc.openworldeditor$getLeftPos();
        int top = acc.openworldeditor$getTopPos();
        int imgW = acc.openworldeditor$getImageWidth();
        int imgH = acc.openworldeditor$getImageHeight();
        if (FloatingWindowBounds.isInFrame(event.getMouseX(), event.getMouseY(), left, top, imgW, imgH)) {
            return;
        }
        EditorCameraController.dolly(event.getScrollDeltaY());
        event.setCanceled(true);
    }

    private static void moveContainerScreenTo(
            AbstractContainerScreen<?> acs,
            AbstractContainerScreenAccessor acc,
            int newLeft,
            int newTop) {
        int oldLeft = acc.openworldeditor$getLeftPos();
        int oldTop = acc.openworldeditor$getTopPos();
        int dx = newLeft - oldLeft;
        int dy = newTop - oldTop;
        if (dx == 0 && dy == 0) {
            return;
        }
        acc.openworldeditor$setLeftPos(newLeft);
        acc.openworldeditor$setTopPos(newTop);
        for (GuiEventListener child : acs.children()) {
            if (child instanceof AbstractWidget widget) {
                widget.setX(widget.getX() + dx);
                widget.setY(widget.getY() + dy);
            }
        }
    }

    private static void endViewportDrags() {
        if (viewportOrbiting) {
            EditorCameraController.endOrbit();
            viewportOrbiting = false;
        }
        if (viewportLooking) {
            EditorCameraController.endLook();
            viewportLooking = false;
        }
    }

    private static void resetTransientState() {
        pendingOpen = false;
        hostingActive = false;
        pendingSwitchPos = null;
        preservedEditorScreen = null;
        activeMachinePos = null;
        draggingWindow = false;
        endViewportDrags();
    }
}
