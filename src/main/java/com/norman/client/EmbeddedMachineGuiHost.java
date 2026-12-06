package com.norman.client;

import com.norman.client.ui.mc26.EditorSession;
import com.norman.client.mixin.AbstractContainerScreenAccessor;
import com.norman.client.mixin.ScreenInvoker;
import com.norman.client.tool.ClientTelemetryManager;
import com.norman.client.viewport.EditorViewport;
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
import net.minecraft.world.inventory.Slot;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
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
    private static Screen justClosedHostedScreen;

    private static Integer savedLeft;
    private static Integer savedTop;
    private static int windowOffsetX;
    private static int windowOffsetY;
    private static boolean renderingHostedTooltip;
    private static int preservedW;
    private static int preservedH;

    private static boolean draggingWindow;
    private static double dragOffsetX;
    private static double dragOffsetY;
    private static boolean editorPointerCaptured;

    private EmbeddedMachineGuiHost() {
    }

    /** Registers NeoForge screen event hooks for embedded container positioning & pointer routing. */
    public static void register() {
        NeoForge.EVENT_BUS.addListener(EmbeddedMachineGuiHost::onScreenInitPost);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EmbeddedMachineGuiHost::onMousePressedPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EmbeddedMachineGuiHost::onMouseDraggedPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EmbeddedMachineGuiHost::onMouseReleasedPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EmbeddedMachineGuiHost::onMouseScrolledPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EmbeddedMachineGuiHost::onKeyPressedPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EmbeddedMachineGuiHost::onKeyReleasedPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, EmbeddedMachineGuiHost::onCharacterTypedPre);
        NeoForge.EVENT_BUS.addListener(EmbeddedMachineGuiHost::onRenderTooltipPre);
    }

    public static boolean isPendingOpen() {
        return pendingOpen;
    }

    public static boolean isHostingActive() {
        return hostingActive;
    }

    @Nullable
    public static Screen preservedEditorScreen() {
        return hostingActive ? preservedEditorScreen : null;
    }

    public static boolean isPlayerAnchored() {
        return pendingOpen || hostingActive;
    }

    /** True when {@code screen} is an embedded {@link AbstractContainerScreen} currently hosted by the editor. */
    public static boolean isHostedContainerScreen(@Nullable Screen screen) {
        return hostingActive
                && preservedEditorScreen != null
                && screen instanceof AbstractContainerScreen<?>
                && screen != preservedEditorScreen;
    }

    public static int windowOffsetX() {
        return windowOffsetX;
    }

    public static int windowOffsetY() {
        return windowOffsetY;
    }

    public static double translateMouseX(@Nullable Screen screen, double mx) {
        return isHostedContainerScreen(screen) ? mx - windowOffsetX : mx;
    }

    public static double translateMouseY(@Nullable Screen screen, double my) {
        return isHostedContainerScreen(screen) ? my - windowOffsetY : my;
    }

    /**
     * Suppresses the trailing {@code super.onClose()} inside {@link AbstractContainerScreen#onClose()}
     * after {@code player.closeContainer()} already restored {@link #preservedEditorScreen}.
     */
    public static boolean shouldSuppressDuplicateOnClose(@Nullable Screen screen) {
        if (screen != null && screen == justClosedHostedScreen) {
            justClosedHostedScreen = null;
            Minecraft mc = Minecraft.getInstance();
            return mc.gui.screen() != screen;
        }
        return false;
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

    /** Switches an already-open floating machine GUI to another machine block. */
    public static void requestSwitch(Minecraft client, BlockPos pos) {
        if (!hostingActive || client == null || client.player == null || pos == null || pos.equals(activeMachinePos)) {
            return;
        }
        pendingSwitchPos = pos.immutable();
        client.player.closeContainer();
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
            return;
        }
        if (hostingActive && preservedEditorScreen != null) {
            preservedEditorScreen.tick();
        }
    }

    /**
     * True when editor hotkeys (1-6, Q, R, F, G, X, Ctrl+C/X/M/Z/Y/F, etc.) should remain active
     * because the cursor is outside the floating machine window and no container text box has focus.
     */
    public static boolean allowsEditorHotkeys(Minecraft client) {
        if (!hostingActive) {
            return true;
        }
        if (client == null || !(client.gui.screen() instanceof AbstractContainerScreen<?> acs)) {
            return false;
        }
        if (acs.getFocused() instanceof EditBox box && box.canConsumeInput()) {
            return false;
        }
        var window = client.getWindow();
        if (window == null) {
            return false;
        }
        double mx = client.mouseHandler.getScaledXPos(window);
        double my = client.mouseHandler.getScaledYPos(window);
        return !draggingWindow && !isPointerOverHostedWindow(acs, mx, my);
    }

    /**
     * True when WASD / Space / Shift camera flight should remain enabled behind the hosted GUI.
     */
    public static boolean allowsCameraFlight(Minecraft client) {
        if (!hostingActive || client == null || EditorSession.isTextInputFocused()) {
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
        windowOffsetX = 0;
        windowOffsetY = 0;
        renderingHostedTooltip = false;
        endViewportDrags();
        Screen editorScreen = preservedEditorScreen;
        preservedEditorScreen = null;
        activeMachinePos = null;
        justClosedHostedScreen = null;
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
            pendingOpen = false;
            hostingActive = true;
            justClosedHostedScreen = null;
            next.init(minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
            minecraft.updateTitle();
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
            justClosedHostedScreen = current;
            hostingActive = false;
            draggingWindow = false;
            windowOffsetX = 0;
            windowOffsetY = 0;
            renderingHostedTooltip = false;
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
     * Renders the live editor viewport, floating frame, pose-translated container screen, and
     * deferred tooltips without firing JEI's {@code ScreenEvent.Render.Background}.
     */
    public static boolean renderHostedContainerScreen(
            Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (!isHostedContainerScreen(screen)) {
            return false;
        }
        AbstractContainerScreen<?> acs = (AbstractContainerScreen<?>) screen;
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
        int baseLeft = acc.openworldeditor$getLeftPos();
        int baseTop = acc.openworldeditor$getTopPos();
        int imgW = acc.openworldeditor$getImageWidth();
        int imgH = acc.openworldeditor$getImageHeight();

        int[] clamped = FloatingWindowBounds.clamp(
                baseLeft + windowOffsetX, baseTop + windowOffsetY, acs.width, acs.height, imgW, imgH);
        int winLeft = clamped[0];
        int winTop = clamped[1];
        windowOffsetX = winLeft - baseLeft;
        windowOffsetY = winTop - baseTop;

        boolean pointerOverWindow = draggingWindow || isPointerOverHostedWindow(acs, mouseX, mouseY);
        boolean carryingItem = !acs.getMenu().getCarried().isEmpty();

        graphics.nextStratum();
        preservedEditorScreen.extractRenderState(
                graphics, pointerOverWindow ? -1000 : mouseX, pointerOverWindow ? -1000 : mouseY, partialTick);
        graphics.nextStratum();
        renderFloatingWindowFrame(acs, graphics, winLeft, winTop, imgW, imgH, mouseX, mouseY);
        graphics.nextStratum();

        int localMouseX = mouseX - windowOffsetX;
        int localMouseY = mouseY - windowOffsetY;
        int containerMouseX = (pointerOverWindow || carryingItem) ? localMouseX : -1000;
        int containerMouseY = (pointerOverWindow || carryingItem) ? localMouseY : -1000;
        graphics.pose().pushMatrix();
        graphics.pose().translate(windowOffsetX, windowOffsetY);
        try {
            ((ScreenInvoker) acs).openworldeditor$extractBackground(
                    graphics, containerMouseX, containerMouseY, partialTick);
            // Intentionally omit ScreenEvent.Render.Background so JEI overlay does not draw over editor UI.
            graphics.nextStratum();
            acs.extractRenderState(graphics, containerMouseX, containerMouseY, partialTick);
        } finally {
            graphics.pose().popMatrix();
        }

        renderingHostedTooltip = pointerOverWindow;
        try {
            graphics.extractDeferredElements(
                    pointerOverWindow ? localMouseX : mouseX,
                    pointerOverWindow ? localMouseY : mouseY,
                    partialTick);
        } finally {
            renderingHostedTooltip = false;
        }
        return true;
    }

    /**
     * Suppresses vanilla's full-screen dark/blur backdrop on hosted container screens and renders the
     * live editor viewport behind secondary sub-screens (e.g. NTM recipe selector).
     */
    public static boolean renderEmbeddedBackground(
            Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (isHostedContainerScreen(screen)) {
            return true;
        }
        if (!hostingActive || preservedEditorScreen == null || screen == preservedEditorScreen) {
            return false;
        }
        preservedEditorScreen.extractRenderState(graphics, -1000, -1000, partialTick);
        graphics.nextStratum();
        graphics.fill(0, 0, screen.width, screen.height, 0x66000000);
        return true;
    }

    private static void renderFloatingWindowFrame(
            Screen screen,
            GuiGraphicsExtractor graphics,
            int winLeft,
            int winTop,
            int imgW,
            int imgH,
            int mouseX,
            int mouseY) {
        int fx0 = winLeft - FloatingWindowBounds.FRAME_PADDING;
        int fy0 = winTop - FloatingWindowBounds.TITLE_BAR_HEIGHT;
        int fx1 = winLeft + imgW + FloatingWindowBounds.FRAME_PADDING;
        int fy1 = winTop + imgH + FloatingWindowBounds.FRAME_PADDING;

        graphics.fill(fx0 - 1, fy0 - 1, fx1 + 1, fy1 + 1, 0xFF3A4452);
        graphics.fill(fx0, fy0, fx1, fy1, 0xEE181C22);

        graphics.fill(fx0, fy0, fx1, winTop, 0xFF232933);
        graphics.fill(fx0, winTop - 1, fx1, winTop, 0xFF3A4452);

        var font = Minecraft.getInstance().font;
        String titleStr = screen.getTitle().getString();
        int maxTitleW = Math.max(24, imgW - FloatingWindowBounds.CLOSE_BTN_WIDTH - FloatingWindowBounds.RESET_BTN_WIDTH - 12);
        if (font.width(titleStr) > maxTitleW) {
            titleStr = font.plainSubstrByWidth(titleStr, Math.max(12, maxTitleW - 8)) + "…";
        }
        graphics.text(font, Component.literal(titleStr), fx0 + 6, fy0 + 5, 0xFFEAEFF5, false);

        int closeRight = fx1 - 2;
        int closeLeft = closeRight - FloatingWindowBounds.CLOSE_BTN_WIDTH;
        int resetRight = closeLeft - FloatingWindowBounds.BTN_GAP;
        int resetLeft = resetRight - FloatingWindowBounds.RESET_BTN_WIDTH;
        int btnTop = fy0 + 2;
        int btnBottom = winTop - 2;

        boolean hoverReset = FloatingWindowBounds.isInResetButton(mouseX, mouseY, winLeft, winTop, imgW);
        graphics.fill(resetLeft, btnTop, resetRight, btnBottom, hoverReset ? 0xFF3D4756 : 0xFF2B323D);
        graphics.text(font, Component.literal("居中"), resetLeft + 4, btnTop + 3, 0xFFD0D8E2, false);

        boolean hoverClose = FloatingWindowBounds.isInCloseButton(mouseX, mouseY, winLeft, winTop, imgW);
        graphics.fill(closeLeft, btnTop, closeRight, btnBottom, hoverClose ? 0xFFD64535 : 0xFF8C2A1E);
        graphics.text(font, Component.literal("×"), closeLeft + 5, btnTop + 3, 0xFFFFFFFF, false);
    }

    private static void onRenderTooltipPre(RenderTooltipEvent.Pre event) {
        if (renderingHostedTooltip) {
            event.setX(event.getX() + windowOffsetX);
            event.setY(event.getY() + windowOffsetY);
        }
    }

    private static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (!hostingActive || !(event.getScreen() instanceof AbstractContainerScreen<?> acs)) {
            return;
        }
        updateWindowOffset(acs);
    }

    private static void updateWindowOffset(AbstractContainerScreen<?> acs) {
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
        int baseLeft = acc.openworldeditor$getLeftPos();
        int baseTop = acc.openworldeditor$getTopPos();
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
        windowOffsetX = target[0] - baseLeft;
        windowOffsetY = target[1] - baseTop;
    }

    private static void onMousePressedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!hostingActive || !(event.getScreen() instanceof AbstractContainerScreen<?> acs)) {
            return;
        }
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
        int baseLeft = acc.openworldeditor$getLeftPos();
        int baseTop = acc.openworldeditor$getTopPos();
        int winLeft = baseLeft + windowOffsetX;
        int winTop = baseTop + windowOffsetY;
        int imgW = acc.openworldeditor$getImageWidth();
        int imgH = acc.openworldeditor$getImageHeight();
        double mx = event.getMouseX();
        double my = event.getMouseY();
        int btn = event.getButton();

        if (FloatingWindowBounds.isInTitleBar(mx, my, winLeft, winTop, imgW)) {
            if (btn == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (FloatingWindowBounds.isInCloseButton(mx, my, winLeft, winTop, imgW)) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null) {
                        mc.player.closeContainer();
                    } else {
                        acs.onClose();
                    }
                } else if (FloatingWindowBounds.isInResetButton(mx, my, winLeft, winTop, imgW)) {
                    savedLeft = null;
                    savedTop = null;
                    updateWindowOffset(acs);
                } else {
                    draggingWindow = true;
                    dragOffsetX = mx - winLeft;
                    dragOffsetY = my - winTop;
                }
                event.setCanceled(true);
            }
            return;
        }

        if (isPointerOverHostedWindow(acs, mx, my)) {
            return;
        }

        if (!acs.getMenu().getCarried().isEmpty() && btn == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return;
        }

        // Outside the floating machine window: route pointer to the underlying LDLib2 editor screen!
        if (preservedEditorScreen != null) {
            editorPointerCaptured = true;
            preservedEditorScreen.mouseClicked(event.getMouseButtonEvent(), event.isDoubleClick());
            event.setCanceled(true);
        }
    }

    private static void onMouseDraggedPre(ScreenEvent.MouseDragged.Pre event) {
        if (!hostingActive || !(event.getScreen() instanceof AbstractContainerScreen<?> acs)) {
            return;
        }
        if (draggingWindow) {
            AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
            int baseLeft = acc.openworldeditor$getLeftPos();
            int baseTop = acc.openworldeditor$getTopPos();
            int imgW = acc.openworldeditor$getImageWidth();
            int imgH = acc.openworldeditor$getImageHeight();
            int rawLeft = (int) Math.round(event.getMouseX() - dragOffsetX);
            int rawTop = (int) Math.round(event.getMouseY() - dragOffsetY);
            int[] clamped = FloatingWindowBounds.clamp(rawLeft, rawTop, acs.width, acs.height, imgW, imgH);
            windowOffsetX = clamped[0] - baseLeft;
            windowOffsetY = clamped[1] - baseTop;
            savedLeft = clamped[0];
            savedTop = clamped[1];
            event.setCanceled(true);
            return;
        }
        if (editorPointerCaptured && preservedEditorScreen != null) {
            preservedEditorScreen.mouseDragged(event.getMouseButtonEvent(), event.getDragX(), event.getDragY());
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
            return;
        }
        if (editorPointerCaptured && preservedEditorScreen != null) {
            preservedEditorScreen.mouseReleased(event.getMouseButtonEvent());
            editorPointerCaptured = false;
            event.setCanceled(true);
        }
    }

    private static void onMouseScrolledPre(ScreenEvent.MouseScrolled.Pre event) {
        if (!hostingActive || !(event.getScreen() instanceof AbstractContainerScreen<?> acs)) {
            return;
        }
        if (isPointerOverHostedWindow(acs, event.getMouseX(), event.getMouseY())) {
            return;
        }
        if (preservedEditorScreen != null) {
            preservedEditorScreen.mouseScrolled(
                    event.getMouseX(), event.getMouseY(), event.getScrollDeltaX(), event.getScrollDeltaY());
            event.setCanceled(true);
        }
    }

    private static void onKeyPressedPre(ScreenEvent.KeyPressed.Pre event) {
        if (hostingActive && preservedEditorScreen != null
                && (EditorSession.isTextInputFocused() || EditorSession.isModalDialogOpen())) {
            preservedEditorScreen.keyPressed(event.getKeyEvent());
            event.setCanceled(true);
        }
    }

    private static void onKeyReleasedPre(ScreenEvent.KeyReleased.Pre event) {
        if (hostingActive && preservedEditorScreen != null
                && (EditorSession.isTextInputFocused() || EditorSession.isModalDialogOpen())) {
            preservedEditorScreen.keyReleased(event.getKeyEvent());
            event.setCanceled(true);
        }
    }

    private static void onCharacterTypedPre(ScreenEvent.CharacterTyped.Pre event) {
        if (hostingActive && preservedEditorScreen != null
                && (EditorSession.isTextInputFocused() || EditorSession.isModalDialogOpen())) {
            preservedEditorScreen.charTyped(event.getCharacterEvent());
            event.setCanceled(true);
        }
    }

    /** Routes hover/move to {@link #preservedEditorScreen} when outside the floating machine window. */
    public static boolean handleMouseMoved(Screen screen, double mouseX, double mouseY) {
        if (!isHostedContainerScreen(screen) || preservedEditorScreen == null) {
            return false;
        }
        AbstractContainerScreen<?> acs = (AbstractContainerScreen<?>) screen;
        if (editorPointerCaptured || (!draggingWindow && !isPointerOverHostedWindow(acs, mouseX, mouseY))) {
            preservedEditorScreen.mouseMoved(mouseX, mouseY);
            return true;
        }
        return false;
    }

    private static boolean isPointerOverHostedWindow(AbstractContainerScreen<?> acs, double mx, double my) {
        AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) acs;
        int winLeft = acc.openworldeditor$getLeftPos() + windowOffsetX;
        int winTop = acc.openworldeditor$getTopPos() + windowOffsetY;
        int imgW = acc.openworldeditor$getImageWidth();
        int imgH = acc.openworldeditor$getImageHeight();
        return isInHostedInteractiveArea(acs, acc, winLeft, winTop, imgW, imgH, mx, my);
    }

    private static boolean isInHostedInteractiveArea(
            AbstractContainerScreen<?> acs,
            AbstractContainerScreenAccessor acc,
            int winLeft,
            int winTop,
            int imgW,
            int imgH,
            double mx,
            double my) {
        if (FloatingWindowBounds.isInFrame(mx, my, winLeft, winTop, imgW, imgH)) {
            return true;
        }
        double localX = mx - windowOffsetX;
        double localY = my - windowOffsetY;
        for (GuiEventListener child : acs.children()) {
            if (child instanceof AbstractWidget w && w.visible) {
                if (localX >= w.getX() - 2 && localX <= w.getX() + w.getWidth() + 2
                        && localY >= w.getY() - 2 && localY <= w.getY() + w.getHeight() + 2) {
                    return true;
                }
            }
        }
        int baseLeft = acc.openworldeditor$getLeftPos();
        int baseTop = acc.openworldeditor$getTopPos();
        for (Slot slot : acs.getMenu().slots) {
            if (slot.isActive()) {
                int sx = baseLeft + slot.x;
                int sy = baseTop + slot.y;
                if (localX >= sx - 4 && localX <= sx + 20 && localY >= sy - 4 && localY <= sy + 20) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void endViewportDrags() {
        editorPointerCaptured = false;
    }

    private static void resetTransientState() {
        pendingOpen = false;
        hostingActive = false;
        pendingSwitchPos = null;
        preservedEditorScreen = null;
        activeMachinePos = null;
        justClosedHostedScreen = null;
        draggingWindow = false;
        windowOffsetX = 0;
        windowOffsetY = 0;
        renderingHostedTooltip = false;
        endViewportDrags();
    }
}
