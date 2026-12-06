package com.norman.client.ldlib;

import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.editor.ui.SplittableWindow;
import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.editor.ui.ViewContainer;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.ldlib.ui.AxiomTheme;
import com.norman.client.ldlib.ui.CameraView;
import com.norman.client.ldlib.ui.FloatingBlockLibraryWindow;
import com.norman.client.ldlib.ui.MachineTelemetryWindow;
import com.norman.client.ldlib.ui.MassiveHotbarPanel;
import com.norman.client.ldlib.ui.SimpleMenuTab;
import com.norman.client.ldlib.ui.StatusBarView;
import com.norman.client.ldlib.ui.ToolBarView;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientTelemetryManager;
import com.norman.client.tool.EditorTools;
import com.norman.client.viewport.EditorCameraController;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The OpenWorldEditor workspace, built on LDLib2's editor framework but dressed as an Axiom-style
 * full-screen editor: a flat menu bar on top, a tool panel on the left, the world viewport in the
 * middle, a stack of collapsible sections on the right and a status bar across the bottom.
 *
 * <p>LDLib2's default tab headers and window buttons are hidden. The dock tree still comes from
 * LDLib2, so the panes keep their splitters and the framework's view lifecycle; only the default
 * four-pane arrangement is rebuilt into three columns plus the bottom bar.
 *
 * <p>Widths are percentages of the pane's parent: left 12% of the window, right 13% of the window
 * (which is 13/88 of the inner split), status bar 3% of the height.
 */
public class ViewportEditor extends Editor {

    private static final float LEFT_PERCENT = 12.0f;
    private static final float RIGHT_PERCENT = 13.0f;
    private static final float CENTER_OF_INNER_PERCENT =
            (100.0f - LEFT_PERCENT - RIGHT_PERCENT) / (100.0f - LEFT_PERCENT) * 100.0f;
    private static final float STATUS_PERCENT = 3.0f;

    private static boolean hotbarDetached;
    private static float floatingHotbarLeft = 140.0f;
    private static float floatingHotbarTop = 180.0f;

    private CameraView cameraView;
    private MassiveHotbarPanel dockedHotbar;
    private FloatingBlockLibraryWindow floatingHotbar;
    private final Map<BlockPos, MachineTelemetryWindow> telemetryWindows = new LinkedHashMap<>();
    private int shownTelemetryVersion = -1;

    public ViewportEditor() {
        super();
        rebuildDockLayout();
        hideFrameworkChrome();

        this.cameraView = new CameraView();
        addPane(centerWindow.getLeftTop(), viewportView());
        addPane(leftWindow.getLeftTop(), new ToolBarView());
        addPane(rightWindow.getRightTop(), cameraView);
        addPane(bottomWindow.getLeftTop(), new StatusBarView());

        this.floatingHotbar = new FloatingBlockLibraryWindow(
                floatingHotbarLeft,
                floatingHotbarTop,
                () -> setHotbarDetached(false),
                (x, y) -> {
                    floatingHotbarLeft = x;
                    floatingHotbarTop = y;
                });
        addChildren(floatingHotbar);
        setHotbarDetached(hotbarDetached);
        syncTelemetryWindows();
        addEventListener(UIEvents.TICK, e -> syncTelemetryWindows());
    }

    private void syncTelemetryWindows() {
        int ver = ClientTelemetryManager.uiVersion();
        if (ver == shownTelemetryVersion) {
            return;
        }
        shownTelemetryVersion = ver;
        var entries = ClientTelemetryManager.entries();
        var activeKeys = new java.util.HashSet<BlockPos>();
        for (var entry : entries) {
            activeKeys.add(entry.pos);
            MachineTelemetryWindow win = telemetryWindows.get(entry.pos);
            if (win == null) {
                win = new MachineTelemetryWindow(entry);
                telemetryWindows.put(entry.pos, win);
                addChildren(win);
            } else {
                win.refreshIfNeeded(entry, ver);
            }
        }
        var it = telemetryWindows.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!activeKeys.contains(e.getKey())) {
                removeChild(e.getValue());
                it.remove();
            }
        }
    }

    public void setHotbarDetached(boolean detached) {
        hotbarDetached = detached;
        if (dockedHotbar != null) {
            dockedHotbar.setDisplay(!detached);
            if (!detached) {
                dockedHotbar.forceSync();
            }
        }
        if (floatingHotbar != null) {
            floatingHotbar.setDisplay(detached);
            if (detached) {
                floatingHotbar.forceSync();
            }
        }
    }

    private View viewportView() {
        var view = new View("view.openworldeditor.viewport");
        // Rendered against the game window's dimensions; tearing it into an OS window would break
        // the mouse-to-view mapping (see View#isFloatable).
        view.setFloatable(false);
        view.layout(layout -> layout.flexDirection(dev.vfyjxf.taffy.style.FlexDirection.COLUMN));
        var viewportElement = new ViewportElement();
        viewportElement.layout(layout -> layout.widthPercent(100).flex(1));
        this.dockedHotbar = new MassiveHotbarPanel(() -> setHotbarDetached(true));
        view.addChildren(viewportElement, dockedHotbar);
        return view;
    }

    /**
     * Rebuilds LDLib2's default left/right/bottom/center tree into the editor's Axiom-style shape.
     *
     * <p>Bottom comes back as the status bar (the default layout's resource browser is not placed);
     * the left/center/right panes keep their anchors so the editor's field references stay valid.
     */
    private void rebuildDockLayout() {
        var anchors = new HashMap<String, SplittableWindow>();
        anchors.put(ANCHOR_LEFT, leftWindow);
        anchors.put(ANCHOR_CENTER, centerWindow);
        anchors.put(ANCHOR_RIGHT, rightWindow);
        anchors.put(ANCHOR_BOTTOM, bottomWindow);

        var columns = new SplittableWindow.LayoutConfig(null, false, LEFT_PERCENT,
                new SplittableWindow.LayoutConfig(ANCHOR_LEFT, false, 50.0f, null, null),
                new SplittableWindow.LayoutConfig(null, false, CENTER_OF_INNER_PERCENT,
                        new SplittableWindow.LayoutConfig(ANCHOR_CENTER, false, 50.0f, null, null),
                        new SplittableWindow.LayoutConfig(ANCHOR_RIGHT, false, 50.0f, null, null)));
        var root = new SplittableWindow.LayoutConfig(ANCHOR_ROOT, true, 100.0f - STATUS_PERCENT,
                columns,
                new SplittableWindow.LayoutConfig(ANCHOR_BOTTOM, false, 50.0f, null, null));

        rootWindow.rebuildFromLayoutConfig(root, anchors);

        rootWindow.splitStyle(style -> style
                .percentage(100.0f - STATUS_PERCENT)
                .minPercentage(100.0f - STATUS_PERCENT - 2.0f)
                .maxPercentage(100.0f - STATUS_PERCENT + 1.0f));
        var columnWindow = rootWindow.getFirst();
        columnWindow.splitStyle(style -> style
                .percentage(LEFT_PERCENT)
                .minPercentage(8.0f)
                .maxPercentage(18.0f));
        var innerWindow = columnWindow.getSecond();
        innerWindow.splitStyle(style -> style
                .percentage(CENTER_OF_INNER_PERCENT)
                .minPercentage(72.0f)
                .maxPercentage(92.0f));
    }

    /** Hides LDLib2's window buttons and icon, and turns the top strip into a flat menu bar. */
    private void hideFrameworkChrome() {
        icon.setDisplay(false);
        buttonContainer.setDisplay(false);
        top.layout(layout -> layout.height(16));
        top.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.BG_TOP)));
    }

    /** Makes one leaf look like a flat Axiom pane: hidden tab header, 1 px border, dark view. */
    private static void addPane(ViewContainer container, View view) {
        container.tabView.tabHeaderContainer.setDisplay(false);
        container.tabView.tabContentContainer.getLayout().paddingAll(0);
        container.getLayout().paddingAll(1);
        container.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.BORDER)));
        view.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));
        container.addView(view);
        container.selectView(view);
    }

    @Override
    protected void initMenus() {
        addMenu(Component.literal("文件"), menu ->
                menu.leaf(Component.literal("关闭编辑器"), () -> EditorSession.close(Minecraft.getInstance())));
        addMenu(Component.literal("编辑"), menu -> {
            menu.leaf(Component.literal("撤销 (Ctrl+Z)"),
                    () -> ClientHistoryManager.undo(Minecraft.getInstance()));
            menu.leaf(Component.literal("重做 (Ctrl+Y)"),
                    () -> ClientHistoryManager.redo(Minecraft.getInstance()));
            menu.leaf(Component.literal("复制选区 (Ctrl+C)"),
                    () -> ClientBlueprintPreview.requestCopy(Minecraft.getInstance()));
            menu.leaf(Component.literal("剪切选区 (Ctrl+X)"),
                    () -> ClientBlueprintPreview.requestCut(Minecraft.getInstance()));
            menu.leaf(Component.literal("移动选区 (Ctrl+M)"),
                    () -> ClientBlueprintPreview.requestMove(Minecraft.getInstance()));
            menu.leaf(Component.literal("粘贴预览 (Ctrl+V)"),
                    () -> ClientBlueprintPreview.enterPastePreview(Minecraft.getInstance()));
            menu.leaf(Component.literal("导出蓝图 (.indbp/.litematic/.nbt)"), () -> {
                if (cameraView != null) {
                    cameraView.openSaveBlueprintDialog();
                }
            });
            menu.leaf(Component.literal("导入蓝图 (.indbp/.litematic/.nbt)"), () -> {
                if (cameraView != null) {
                    cameraView.openLoadBlueprintDialog();
                }
            });
            menu.leaf(Component.literal("填充选区 (Ctrl+F)"),
                    () -> ClientBlockPalette.requestFillSelection(Minecraft.getInstance()));
            menu.leaf(Component.literal("一键平整视野绿网"),
                    () -> EditorTools.FOUNDATION.executePlanarizeVisibleGrid(Minecraft.getInstance()));
            menu.leaf(Component.literal("平整当前选区"),
                    () -> EditorTools.FOUNDATION.executePlanarize(Minecraft.getInstance()));
            menu.leaf(Component.literal("搜索方块"), () -> {
                if (cameraView != null) {
                    cameraView.openBlockPicker();
                }
            });
            menu.leaf(Component.literal("取色器 (Q)"), ClientBlockPalette::armEyedropper);
            menu.leaf(Component.literal("固定 / 解锁选区 (Enter)"),
                    EditorTools.BOX_SELECT::toggleSelectionLock);
            menu.leaf(Component.literal("取消选区 (Esc)"),
                    EditorTools.BOX_SELECT::clearSelection);
        });
        addMenu(Component.literal("视图"), menu -> {
            menu.leaf(Component.literal("透视视角"),
                    () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.PERSPECTIVE));
            menu.leaf(Component.literal("俯视图"),
                    () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.TOP));
            menu.leaf(Component.literal("左侧视图"),
                    () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.LEFT));
            menu.leaf(Component.literal("右侧视图"),
                    () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.RIGHT));
            menu.leaf(Component.literal("显示 / 隐藏基准平面"),
                    () -> EditorTools.FOUNDATION.toggleGridVisible(Minecraft.getInstance()));
            menu.leaf(Component.literal("方块栏：停靠 / 独立窗口"),
                    () -> setHotbarDetached(!hotbarDetached));
        });
        addMenu(Component.literal("工具"), menu -> {
            menu.leaf(Component.literal("相机移动 (1)"), () -> EditorTools.select(EditorTools.CAMERA_MOVE));
            menu.leaf(Component.literal("盒选工具 (2)"), () -> EditorTools.select(EditorTools.BOX_SELECT));
            menu.leaf(Component.literal("基准地基工具 (3)"), () -> EditorTools.select(EditorTools.FOUNDATION));
            menu.leaf(Component.literal("放置工具 (4)"), () -> EditorTools.select(EditorTools.PLACEMENT));
            menu.leaf(Component.literal("铺线工具 (5)"), () -> EditorTools.select(EditorTools.PIPE_ROUTE));
            menu.leaf(Component.literal("单方块/机器选择工具 (6)"), () -> EditorTools.select(EditorTools.INSPECT_SELECT));
        });
        addMenu(Component.literal("帮助"), menu ->
                menu.disabledLeaf(Component.literal("OpenWorldEditor 26.2 · LDLib2")));
    }

    private void addMenu(Component name, Consumer<TreeBuilder.Menu> builder) {
        menuContainer.addChildren(new SimpleMenuTab(this, name, builder).createMenuTab());
    }

    /**
     * Suppresses LDLib2's default global editor shortcuts (notably {@code Ctrl+M} maximize pane
     * and {@code Ctrl+S/O/W}) so {@link com.norman.client.EditorKeybinds} exclusively owns editor keys.
     */
    @Override
    protected void initKeymap() {
    }

    @Override
    protected boolean toggleFocusedPaneMaximized() {
        return false;
    }

    // The default inspector/history/resource views are not placed yet: there is nothing to inspect
    // or browse until selection and projects exist, and the rebuilt tree does not use their panes.
    @Override
    protected void onPrepareInspectorView() {
    }

    @Override
    protected void onPrepareHistoryView() {
    }

    @Override
    protected void onPrepareResourceView() {
    }

    @Override
    protected Editor createNewEditorInstance() {
        return new ViewportEditor();
    }
}
