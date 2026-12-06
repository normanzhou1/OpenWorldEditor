package com.norman.client.ui.editor;

import com.norman.client.history.ClientHistoryManager;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientTelemetryManager;
import com.norman.client.tool.EditorTools;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiPlatform;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.core.WorkspaceSplitLayout;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiMenuBar;
import com.norman.client.viewport.EditorCameraController;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Full-screen OpenWorldEditor workspace assembled on top of the lightweight UI engine.
 */
public final class EditorWorkspace {

    private static boolean hotbarDetached;
    private static float floatingHotbarLeft = 140.0f;
    private static float floatingHotbarTop = 180.0f;

    private final UiRoot root;
    private final WorkspaceSplitLayout splitLayout;
    private final ToolBarPanel toolBarPanel;
    private final ViewportPanel viewportPanel;
    private final MassiveHotbarPanel dockedHotbar;
    private final CameraInspectorPanel cameraInspectorPanel;
    private final StatusBarPanel statusBarPanel;
    private final FloatingBlockLibraryWindow floatingHotbar;

    private final Map<BlockPos, MachineTelemetryWindow> telemetryWindows = new LinkedHashMap<>();
    private int shownTelemetryVersion = -1;

    private final Runnable onCloseEditor;
    private final Consumer<BlockPos> onOpenMachineGui;

    public EditorWorkspace(UiPlatform platform, Runnable onCloseEditor, Consumer<BlockPos> onOpenMachineGui) {
        this.onCloseEditor = onCloseEditor;
        this.onOpenMachineGui = onOpenMachineGui;

        this.root = new UiRoot(platform) {
            @Override
            public void tick() {
                super.tick();
                syncTelemetryWindows();
            }
        };

        this.toolBarPanel = new ToolBarPanel();
        this.viewportPanel = new ViewportPanel();
        this.dockedHotbar = new MassiveHotbarPanel(this::openBlockPickerForSlot, () -> setHotbarDetached(true));
        this.cameraInspectorPanel = new CameraInspectorPanel();
        this.statusBarPanel = new StatusBarPanel();

        UiBox centerPane = UiBox.column();
        centerPane.setWidthPercent(100);
        centerPane.setHeightPercent(100);
        centerPane.setDirection(UiDirection.COLUMN);
        centerPane.addAll(viewportPanel, dockedHotbar);

        UiMenuBar menuBar = buildMenuBar();

        this.splitLayout = new WorkspaceSplitLayout();
        this.splitLayout.setSlots(menuBar, toolBarPanel, centerPane, cameraInspectorPanel, statusBarPanel);
        this.root.setWorkspaceRoot(splitLayout);

        this.floatingHotbar = new FloatingBlockLibraryWindow(
                floatingHotbarLeft,
                floatingHotbarTop,
                this::openBlockPickerForSlot,
                () -> setHotbarDetached(false),
                (x, y) -> {
                    floatingHotbarLeft = x;
                    floatingHotbarTop = y;
                });
        this.root.addFloatingWindow(floatingHotbar);
        setHotbarDetached(hotbarDetached);
        syncTelemetryWindows();
    }

    public UiRoot root() {
        return root;
    }

    private void openBlockPickerForSlot(int slot) {
        BlockPickerWindow.show(root, slot, () -> {
            dockedHotbar.forceSync();
            floatingHotbar.forceSync();
        });
    }

    public void setHotbarDetached(boolean detached) {
        hotbarDetached = detached;
        dockedHotbar.setVisible(!detached);
        if (!detached) {
            dockedHotbar.forceSync();
        }
        floatingHotbar.setVisible(detached);
        if (detached) {
            floatingHotbar.forceSync();
        }
        root.invalidateLayout();
    }

    private void syncTelemetryWindows() {
        int ver = ClientTelemetryManager.uiVersion();
        if (ver == shownTelemetryVersion) {
            return;
        }
        shownTelemetryVersion = ver;
        var entries = ClientTelemetryManager.entries();
        var activeKeys = new HashSet<BlockPos>();
        for (var entry : entries) {
            activeKeys.add(entry.pos);
            MachineTelemetryWindow win = telemetryWindows.get(entry.pos);
            if (win == null) {
                win = new MachineTelemetryWindow(entry, onOpenMachineGui);
                telemetryWindows.put(entry.pos, win);
                root.addFloatingWindow(win);
            } else {
                win.refreshIfNeeded(entry, ver);
            }
        }
        var it = telemetryWindows.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!activeKeys.contains(e.getKey())) {
                root.removeFloatingWindow(e.getValue());
                it.remove();
            }
        }
    }

    private UiMenuBar buildMenuBar() {
        UiMenuBar bar = new UiMenuBar();
        Minecraft client = Minecraft.getInstance();

        bar.addMenu("文件", menu ->
                menu.addItem("关闭编辑器", () -> {
                    if (onCloseEditor != null) {
                        onCloseEditor.run();
                    }
                }));
        bar.addMenu("编辑", menu -> {
            menu.addItem("撤销 (Ctrl+Z)", () -> ClientHistoryManager.undo(client));
            menu.addItem("重做 (Ctrl+Y)", () -> ClientHistoryManager.redo(client));
            menu.addItem("复制选区 (Ctrl+C)", () -> ClientBlueprintPreview.requestCopy(client));
            menu.addItem("剪切选区 (Ctrl+X)", () -> ClientBlueprintPreview.requestCut(client));
            menu.addItem("移动选区 (Ctrl+M)", () -> ClientBlueprintPreview.requestMove(client));
            menu.addItem("粘贴预览 (Ctrl+V)", () -> ClientBlueprintPreview.enterPastePreview(client));
            menu.addItem("导出蓝图 (.indbp/.litematic/.nbt)", cameraInspectorPanel::openSaveBlueprintDialog);
            menu.addItem("导入蓝图 (.indbp/.litematic/.nbt)", cameraInspectorPanel::openLoadBlueprintDialog);
            menu.addItem("填充选区 (Ctrl+F)", () -> ClientBlockPalette.requestFillSelection(client));
            menu.addItem("一键平整视野绿网", () -> EditorTools.FOUNDATION.executePlanarizeVisibleGrid(client));
            menu.addItem("平整当前选区", () -> EditorTools.FOUNDATION.executePlanarize(client));
            menu.addItem("搜索方块", cameraInspectorPanel::openBlockPicker);
            menu.addItem("取色器 (Q)", ClientBlockPalette::armEyedropper);
            menu.addItem("固定 / 解锁选区 (Enter)", EditorTools.BOX_SELECT::toggleSelectionLock);
            menu.addItem("取消选区 (Esc)", EditorTools.BOX_SELECT::clearSelection);
        });
        bar.addMenu("视图", menu -> {
            menu.addItem("透视视角", () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.PERSPECTIVE));
            menu.addItem("俯视图", () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.TOP));
            menu.addItem("左侧视图", () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.LEFT));
            menu.addItem("右侧视图", () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.RIGHT));
            menu.addItem("显示 / 隐藏基准平面", () -> EditorTools.FOUNDATION.toggleGridVisible(client));
            menu.addItem("方块栏：停靠 / 独立窗口", () -> setHotbarDetached(!hotbarDetached));
        });
        bar.addMenu("工具", menu -> {
            menu.addItem("相机移动 (1)", () -> EditorTools.select(EditorTools.CAMERA_MOVE));
            menu.addItem("盒选工具 (2)", () -> EditorTools.select(EditorTools.BOX_SELECT));
            menu.addItem("基准地基工具 (3)", () -> EditorTools.select(EditorTools.FOUNDATION));
            menu.addItem("放置工具 (4)", () -> EditorTools.select(EditorTools.PLACEMENT));
            menu.addItem("铺线工具 (5)", () -> EditorTools.select(EditorTools.PIPE_ROUTE));
            menu.addItem("单方块/机器选择工具 (6)", () -> EditorTools.select(EditorTools.INSPECT_SELECT));
            menu.addItem("框选工具 (7)", () -> EditorTools.select(EditorTools.FRUSTUM_SELECT));
            menu.addItem("魔法选择工具 (8)", () -> EditorTools.select(EditorTools.MAGIC_SELECT));
        });
        bar.addMenu("帮助", menu ->
                menu.addDisabled("OpenWorldEditor 26.2 · Native UI"));
        return bar;
    }
}
