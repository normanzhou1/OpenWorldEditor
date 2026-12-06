package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.norman.client.history.ClientHistoryEntry;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTools;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.openworldeditor.engine.core.blueprint.BomCalculator;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Axiom-style right pane wrapped in a vertical {@link ScrollerView}:
 * view cube, live camera readout, selection actions (including fill), block selector + eyedropper,
 * interactive history timeline (block / selection / camera), and world quick toggles.
 */
public class CameraView extends View {

    private static final int ERROR_COLOR = 0xFFFF6E6E;
    private static final int LOCKED_COLOR = 0xFFFFD54F;
    private static final int FUTURE_TEXT = 0xFF707070;

    private final Label modeLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 9.0f);
    private final Label posX = valueLabel();
    private final Label posZ = valueLabel();
    private final Label posY = valueLabel();
    private final Label speedValue = valueLabel();
    private final Label yawValue = valueLabel();
    private final Label pitchValue = valueLabel();

    private final Label selectionSummary = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 8.0f);
    private final Label selectionCoords = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.0f);
    private final Label selectionHint = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 8.0f);
    private final UIElement selectionActions = new UIElement();
    private final Button lockSelectionButton = new Button();
    private final Button clearSelectionButton = new Button();
    private final Button fillSelectionButton = new Button();

    private final UIElement blockPreviewIcon = new UIElement();
    private final Label blockPreviewName = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 8.5f);
    private final Label blockPreviewId = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.0f);
    private final Button searchBlockButton = new Button();
    private final Button eyedropperButton = new Button();
    private final UIElement recentBlocksRow = new UIElement();

    private final Label historyStats = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.5f);
    private final Button undoButton = new Button();
    private final Button redoButton = new Button();
    private final ScrollerView historyList = new ScrollerView();

    private final Label timeValue = valueLabel();
    private final Label weatherValue = valueLabel();
    private final Button datumGridToggleButton = new Button();
    private final ViewCubeElement cube = new ViewCubeElement();

    private PanelSection placementSection;
    private final Label placementInfoLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 7.5f);
    private final Button keepExistingButton = new Button();
    private final Button pasteAirButton = new Button();
    private final Button smartCopyButton = new Button();
    private final Button clipboardSmartCopyButton = new Button();
    private final Button confirmPasteButton = new Button();

    private final Label clipboardStatusLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 7.5f);
    private final Label clipboardBomLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.0f);
    private final Button copyButton = new Button();
    private final Button cutButton = new Button();
    private final Button moveButton = new Button();
    private final Button pastePreviewButton = new Button();
    private final Button saveBlueprintButton = new Button();
    private final Button loadBlueprintButton = new Button();

    private EditorCameraController.ViewMode shownMode;
    private SelectionStatePayload shownSelection;
    private BlockBox shownDragBox;
    private boolean shownLocked;
    private boolean shownDatumVisible;
    private ClientBlockPalette.PaletteEntry shownPaletteEntry;
    private boolean shownEyedropperArmed;
    private int shownPaletteVersion = -1;
    private int shownHistoryVersion = -1;
    private int shownBlueprintVersion = -1;
    private int ticks;

    public CameraView() {
        super("view.openworldeditor.camera");
        setFloatable(false);
        style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        var scroller = new ScrollerView();
        scroller.layout(layout -> layout.widthPercent(100).heightPercent(100));
        scroller.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.AUTO)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .scrollerViewStyle(1));

        var stack = new UIElement();
        stack.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .paddingAll(2)
                .gapAll(2));
        placementSection = new PanelSection(Component.literal("放置选项"), placementContent());
        stack.addChildren(
                placementSection,
                new PanelSection(Component.literal("剪贴板 / 蓝图"), clipboardContent()),
                new PanelSection(Component.literal("视角"), viewContent()),
                new PanelSection(Component.literal("相机"), cameraContent()),
                new PanelSection(Component.literal("选择"), selectionContent()),
                new PanelSection(Component.literal("选择的方块"), blockPaletteContent()),
                new PanelSection(Component.literal("历史记录"), historyContent()),
                new PanelSection(Component.literal("世界选项"), worldContent()));
        scroller.addScrollViewChild(stack);
        addChildren(scroller);

        syncMode();
        syncSelection(true);
        syncBlockPalette(true);
        syncHistory(true);
        syncBlueprintUi(true);
        updateLiveInfo();
        addEventListener(UIEvents.TICK, event -> {
            syncMode();
            syncSelection(false);
            syncBlockPalette(false);
            syncHistory(false);
            syncBlueprintUi(false);
            if (++ticks % 5 == 0) {
                updateLiveInfo();
            }
        });
    }

    /** Opens the searchable block dialog anchored over this view's ModularUI. */
    public void openBlockPicker() {
        BlockPickerDialog.show(getModularUI(), () -> syncBlockPalette(true));
    }

    public void openSaveBlueprintDialog() {
        BlueprintDialog.showSaveDialog(getModularUI(), () -> syncBlueprintUi(true));
    }

    public void openLoadBlueprintDialog() {
        BlueprintDialog.showLoadDialog(getModularUI(), () -> syncBlueprintUi(true));
    }

    private UIElement placementContent() {
        var content = column();
        content.layout(layout -> layout.widthPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(2));

        placementInfoLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        placementInfoLabel.layout(layout -> layout.widthPercent(100));

        var toggleRow = twoButtonRow(
                configureActionButton(keepExistingButton, "保留已有:关", 49, ClientBlueprintPreview::toggleKeepExisting),
                configureActionButton(pasteAirButton, "粘贴空气:关", 49, ClientBlueprintPreview::togglePasteAir));
        configureActionButton(smartCopyButton, "智能防刷物:关", 100, ClientBlueprintPreview::toggleSmartCopy);

        var rotRow = twoButtonRow(
                smallButton("顺时针90° (R)", ClientBlueprintPreview::rotateCw90),
                smallButton("逆时针 (Shift+R)", ClientBlueprintPreview::rotateCcw90));
        var mirrorRow = twoButtonRow(
                smallButton("X 镜像 (F)", ClientBlueprintPreview::mirrorX),
                smallButton("Z 镜像 (Shift+F)", ClientBlueprintPreview::mirrorZ));
        var snapBtn = smallButton("贴合地面",
                () -> ClientBlueprintPreview.snapToGround(Minecraft.getInstance()));
        snapBtn.layout(layout -> layout.widthPercent(100).height(13));

        configureActionButton(confirmPasteButton, "确认放置 (Enter)", 100,
                () -> ClientBlueprintPreview.confirm(Minecraft.getInstance(), false, false));
        confirmPasteButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(0xFF1F6E4A))
                .hoverTexture(AxiomTheme.fill(0xFF288D5F))
                .pressedTexture(AxiomTheme.fill(0xFF165236)));

        var copySelectRow = twoButtonRow(
                smallButton("粘贴副本", () -> ClientBlueprintPreview.confirm(Minecraft.getInstance(), true, false)),
                smallButton("放置并选中", () -> ClientBlueprintPreview.confirm(Minecraft.getInstance(), false, true)));
        var cancelBtn = smallButton("取消预览 (Esc)", ClientBlueprintPreview::cancel);
        cancelBtn.layout(layout -> layout.widthPercent(100).height(13));

        content.addChildren(
                placementInfoLabel,
                toggleRow,
                smartCopyButton,
                rotRow,
                mirrorRow,
                snapBtn,
                confirmPasteButton,
                copySelectRow,
                cancelBtn);
        return content;
    }

    private UIElement clipboardContent() {
        var content = column();
        content.layout(layout -> layout.widthPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(2));

        clipboardStatusLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        clipboardStatusLabel.layout(layout -> layout.widthPercent(100));
        clipboardBomLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        clipboardBomLabel.layout(layout -> layout.widthPercent(100));

        var row1 = twoButtonRow(
                configureActionButton(copyButton, "复制 (Ctrl+C)", 49,
                        () -> ClientBlueprintPreview.requestCopy(Minecraft.getInstance())),
                configureActionButton(cutButton, "剪切 (Ctrl+X)", 49,
                        () -> ClientBlueprintPreview.requestCut(Minecraft.getInstance())));
        var row2 = twoButtonRow(
                configureActionButton(moveButton, "移动 (Ctrl+M)", 49,
                        () -> ClientBlueprintPreview.requestMove(Minecraft.getInstance())),
                configureActionButton(pastePreviewButton, "粘贴 (Ctrl+V)", 49,
                        () -> ClientBlueprintPreview.enterPastePreview(Minecraft.getInstance())));
        var row3 = twoButtonRow(
                configureActionButton(saveBlueprintButton, "保存 / 导出", 49, this::openSaveBlueprintDialog),
                configureActionButton(loadBlueprintButton, "加载 / 导入", 49, this::openLoadBlueprintDialog));
        configureActionButton(clipboardSmartCopyButton, "智能防刷物:关", 100, ClientBlueprintPreview::toggleSmartCopy);

        content.addChildren(clipboardStatusLabel, clipboardBomLabel, row1, row2, row3, clipboardSmartCopyButton);
        return content;
    }

    private void syncBlueprintUi(boolean force) {
        int v = ClientBlueprintPreview.uiVersion();
        if (!force && v == shownBlueprintVersion) {
            return;
        }
        shownBlueprintVersion = v;

        boolean preview = ClientBlueprintPreview.isPreviewActive();
        String smartCopyText = ClientBlueprintPreview.isSmartCopy() ? "智能防刷物:开" : "智能防刷物:关";
        clipboardSmartCopyButton.setText(Component.literal(smartCopyText));
        if (placementSection != null) {
            placementSection.setDisplay(preview);
        }
        if (preview) {
            boolean coarse = ClientBlueprintPreview.isCoarseStage();
            String modeTag = ClientBlueprintPreview.isMoveMode()
                    ? (coarse ? "[移动·粗调]" : "[移动·微调]")
                    : (coarse ? "[放置·粗调]" : "[放置·微调]");
            String coarseHint = coarse
                    ? (ClientBlueprintPreview.isCoarseAirMode()
                            ? String.format(" · 浮空 %d 格", Math.round(ClientBlueprintPreview.coarseAirDistance()))
                            : " · 贴合地面/基准")
                    : "";
            placementInfoLabel.setText(Component.literal(String.format("%s (%d,%d,%d) %d×%d×%d · %s%s",
                    modeTag,
                    ClientBlueprintPreview.originX(),
                    ClientBlueprintPreview.originY(),
                    ClientBlueprintPreview.originZ(),
                    ClientBlueprintPreview.currentSizeX(),
                    ClientBlueprintPreview.currentSizeY(),
                    ClientBlueprintPreview.currentSizeZ(),
                    ClientBlueprintPreview.transform().describe(),
                    coarseHint)));
            keepExistingButton.setText(Component.literal(
                    ClientBlueprintPreview.isKeepExisting() ? "保留已有:开" : "保留已有:关"));
            pasteAirButton.setText(Component.literal(
                    ClientBlueprintPreview.isPasteAir() ? "粘贴空气:开" : "粘贴空气:关"));
            smartCopyButton.setText(Component.literal(smartCopyText));
            confirmPasteButton.setActive(!coarse);
            confirmPasteButton.setText(Component.literal(coarse
                    ? "左键点击确定粗调位置"
                    : (ClientBlueprintPreview.isMoveMode() ? "确认移动 (Enter)" : "确认放置 (Enter)")));
        }
        undoButton.setActive(ClientHistoryManager.canUndo());
        redoButton.setActive(ClientHistoryManager.canRedo());

        if (ClientBlueprintPreview.hasClipboard()) {
            BomCalculator.Bom bom = ClientBlueprintPreview.clipboardBom();
            clipboardStatusLabel.setText(Component.literal(String.format("%s · %d×%d×%d (%d 格)",
                    ClientBlueprintPreview.clipboardName(),
                    ClientBlueprintPreview.baseSizeX(),
                    ClientBlueprintPreview.baseSizeY(),
                    ClientBlueprintPreview.baseSizeZ(),
                    bom.totalNonAirBlocks())));
            StringBuilder bomText = new StringBuilder();
            int limit = Math.min(3, bom.entries().size());
            for (int i = 0; i < limit; i++) {
                BomCalculator.Entry e = bom.entries().get(i);
                if (i > 0) {
                    bomText.append(" · ");
                }
                bomText.append(e.blockId().replace("minecraft:", "")).append("×").append(e.count());
            }
            clipboardBomLabel.setText(Component.literal(bomText.length() == 0 ? "（仅空气）" : bomText.toString()));
        } else {
            clipboardStatusLabel.setText(Component.literal("剪贴板：空"));
            clipboardBomLabel.setText(Component.literal("框选后按 Ctrl+C 复制 / Ctrl+M 移动"));
        }
    }

    private static UIElement twoButtonRow(Button left, Button right) {
        var row = new UIElement();
        row.layout(layout -> layout.widthPercent(100).flexDirection(FlexDirection.ROW).gapAll(2));
        left.layout(layout -> layout.widthPercent(49).height(13));
        right.layout(layout -> layout.widthPercent(49).height(13));
        row.addChildren(left, right);
        return row;
    }

    private static Button smallButton(String text, Runnable action) {
        var btn = new Button();
        return configureActionButton(btn, text, 49, action);
    }

    private UIElement viewContent() {
        var content = new UIElement();
        content.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .alignItems(AlignItems.CENTER)
                .gapAll(3));

        cube.layout(layout -> layout.widthPercent(100).height(118));
        content.addChildren(cube);

        modeLabel.layout(layout -> layout.widthPercent(100));
        modeLabel.textStyle(style -> style
                .textAlignHorizontal(Horizontal.CENTER)
                .fontSize(9.0f)
                .textShadow(false));
        content.addChildren(modeLabel);

        var reset = new Button();
        reset.setText(Component.literal("回到透视"));
        reset.setFocusable(false);
        reset.layout(layout -> layout.widthPercent(100).height(13));
        reset.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(8.0f));
        reset.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        reset.setOnClick(event -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.PERSPECTIVE));
        content.addChildren(reset);

        content.addChildren(wrappedHint("点击面切换视角"));
        return content;
    }

    private UIElement selectionContent() {
        var content = column();
        selectionSummary.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        selectionSummary.layout(layout -> layout.widthPercent(100));
        selectionCoords.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        selectionCoords.layout(layout -> layout.widthPercent(100));
        selectionHint.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        selectionHint.layout(layout -> layout.widthPercent(100));

        selectionActions.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(2));
        var lockClearRow = new UIElement();
        lockClearRow.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        configureActionButton(lockSelectionButton, "固定 (Enter)", 49, () -> {
            EditorTools.BOX_SELECT.toggleSelectionLock();
            syncSelection(true);
        });
        configureActionButton(clearSelectionButton, "取消 (Esc)", 49, () -> {
            EditorTools.BOX_SELECT.clearSelection();
            syncSelection(true);
        });
        lockClearRow.addChildren(lockSelectionButton, clearSelectionButton);

        configureActionButton(fillSelectionButton, "填充所选方块 (Ctrl+F)", 100,
                () -> ClientBlockPalette.requestFillSelection(Minecraft.getInstance()));
        fillSelectionButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(0xFF284664))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.ACCENT))
                .pressedTexture(AxiomTheme.fill(0xFF1F364E)));

        selectionActions.addChildren(lockClearRow, fillSelectionButton);
        content.addChildren(selectionSummary, selectionCoords, selectionHint, selectionActions);
        return content;
    }

    private UIElement blockPaletteContent() {
        var content = column();
        content.layout(layout -> layout.widthPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(3));

        var previewBtn = new Button();
        previewBtn.noText();
        previewBtn.setFocusable(false);
        previewBtn.layout(layout -> layout
                .widthPercent(100)
                .height(26)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(3)
                .gapAll(4));
        previewBtn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        previewBtn.setOnClick(e -> openBlockPicker());
        previewBtn.style(style -> style.tooltips(Component.literal("点击打开方块搜索窗口")));

        blockPreviewIcon.layout(layout -> layout.width(20).height(20));

        var labels = new UIElement();
        labels.layout(layout -> layout.flex(1).flexDirection(FlexDirection.COLUMN).gapAll(1));
        blockPreviewName.textStyle(style -> style.textWrap(TextWrap.HIDE));
        blockPreviewName.layout(layout -> layout.widthPercent(100).height(9));
        blockPreviewId.textStyle(style -> style.textWrap(TextWrap.HIDE));
        blockPreviewId.layout(layout -> layout.widthPercent(100).height(8));
        labels.addChildren(blockPreviewName, blockPreviewId);
        previewBtn.addChildren(blockPreviewIcon, labels);

        var buttonsRow = new UIElement();
        buttonsRow.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        configureActionButton(searchBlockButton, "搜索方块", 49, this::openBlockPicker);
        configureActionButton(eyedropperButton, "取色器 (Q)", 49, () -> {
            ClientBlockPalette.toggleEyedropper();
            syncBlockPalette(true);
        });
        buttonsRow.addChildren(searchBlockButton, eyedropperButton);

        recentBlocksRow.layout(layout -> layout
                .widthPercent(100)
                .height(18)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(2));

        content.addChildren(previewBtn, buttonsRow, recentBlocksRow);
        return content;
    }

    private UIElement historyContent() {
        var content = column();
        content.layout(layout -> layout.widthPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(2));

        historyStats.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        historyStats.layout(layout -> layout.widthPercent(100));

        var actionsRow = new UIElement();
        actionsRow.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        configureActionButton(undoButton, "撤销 (Ctrl+Z)", 49,
                () -> ClientHistoryManager.undo(Minecraft.getInstance()));
        configureActionButton(redoButton, "重做 (Ctrl+Y)", 49,
                () -> ClientHistoryManager.redo(Minecraft.getInstance()));
        actionsRow.addChildren(undoButton, redoButton);

        historyList.layout(layout -> layout.widthPercent(100).height(92));
        historyList.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.AUTO)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .scrollerViewStyle(1));
        historyList.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        content.addChildren(historyStats, actionsRow, historyList);
        return content;
    }

    private static Button configureActionButton(
            Button button, String text, float widthPercent, Runnable action) {
        button.setText(Component.literal(text));
        button.setFocusable(false);
        button.layout(layout -> layout.widthPercent(widthPercent).height(13));
        button.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.0f));
        button.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        button.setOnClick(event -> action.run());
        return button;
    }

    private void syncSelection(boolean force) {
        boolean locked = EditorTools.BOX_SELECT.isSelectionLocked();
        if (EditorTools.BOX_SELECT.hasPendingLocalBox()) {
            BlockBox dragBox = EditorTools.BOX_SELECT.liveDisplayBox();
            if (dragBox != null && (force || !dragBox.equals(shownDragBox) || locked != shownLocked)) {
                shownDragBox = dragBox;
                shownSelection = null;
                shownLocked = locked;
                showBoxReadout(dragBox, false, locked);
            }
            return;
        }
        SelectionStatePayload current = ClientSelectionState.current();
        if (!force && current == shownSelection && shownDragBox == null && locked == shownLocked) {
            return;
        }
        shownDragBox = null;
        shownSelection = current;
        shownLocked = locked;
        if (current.present()) {
            BlockBox box = new BlockBox(
                    current.minX(), current.minY(), current.minZ(),
                    current.maxX(), current.maxY(), current.maxZ());
            showBoxReadout(box, EditorTools.BOX_SELECT.isAwaitingSecondCorner(), locked);
            return;
        }
        selectionActions.setDisplay(false);
        if (!current.note().isEmpty()) {
            selectionSummary.setText(Component.literal("选区被拒绝"));
            selectionSummary.textStyle(style -> style.textColor(ERROR_COLOR));
            selectionCoords.setDisplay(false);
            selectionHint.setDisplay(true);
            selectionHint.textStyle(style -> style.textColor(ERROR_COLOR));
            selectionHint.setText(Component.literal(current.note()));
            return;
        }
        selectionSummary.setText(Component.literal("未选择任何方块"));
        selectionSummary.textStyle(style -> style.textColor(AxiomTheme.TEXT_MUTED));
        selectionCoords.setDisplay(false);
        selectionHint.setDisplay(false);
    }

    private void showBoxReadout(BlockBox box, boolean singleCornerPending, boolean locked) {
        selectionSummary.setText(Component.literal(String.format(
                "%d × %d × %d (%d 格)",
                box.sizeX(), box.sizeY(), box.sizeZ(), box.volume())));
        selectionSummary.textStyle(style -> style.textColor(locked ? LOCKED_COLOR : AxiomTheme.TEXT));
        selectionCoords.setDisplay(true);
        selectionCoords.setText(Component.literal(String.format(
                "(%d, %d, %d) → (%d, %d, %d)",
                box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ())));
        selectionActions.setDisplay(true);
        lockSelectionButton.setText(Component.literal(locked ? "解锁 (Enter)" : "固定 (Enter)"));
        if (locked) {
            selectionHint.setDisplay(true);
            selectionHint.textStyle(style -> style.textColor(LOCKED_COLOR));
            selectionHint.setText(Component.literal("已固定（Enter 解锁 / Esc 取消）"));
        } else if (singleCornerPending) {
            selectionHint.setDisplay(true);
            selectionHint.textStyle(style -> style.textColor(AxiomTheme.TEXT_MUTED));
            selectionHint.setText(Component.literal("已定首角，再点击对角完成选区"));
        } else {
            selectionHint.setDisplay(false);
        }
    }

    private void syncBlockPalette(boolean force) {
        ClientBlockPalette.ensureLoaded();
        ClientBlockPalette.PaletteEntry selected = ClientBlockPalette.selectedEntry();
        boolean armed = ClientBlockPalette.isEyedropperArmed();
        int palVer = ClientBlockPalette.version();
        if (!force && palVer == shownPaletteVersion && selected.equals(shownPaletteEntry) && armed == shownEyedropperArmed) {
            return;
        }
        shownPaletteVersion = palVer;
        shownPaletteEntry = selected;
        shownEyedropperArmed = armed;

        Block block = selected.state().getBlock();
        blockPreviewIcon.style(style -> style.backgroundTexture(BlockPickerDialog.iconForEntry(selected)));
        blockPreviewName.setText(ModCompatRegistry.formatPaletteLabel(selected.state(), selected.compatTag()));
        blockPreviewId.setText(Component.literal(BuiltInRegistries.BLOCK.getKey(block).toString()));

        eyedropperButton.setText(Component.literal(armed ? "点击世界采样..." : "取色器 (Q)"));
        eyedropperButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(armed ? AxiomTheme.ACCENT : AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));

        recentBlocksRow.clearAllChildren();
        List<ClientBlockPalette.PaletteEntry> recent = ClientBlockPalette.recentEntries();
        int count = Math.min(6, recent.size());
        for (int i = 0; i < count; i++) {
            ClientBlockPalette.PaletteEntry entry = recent.get(i);
            var slot = new Button();
            slot.noText();
            slot.setFocusable(false);
            slot.layout(layout -> layout.width(16).height(16).paddingAll(1));
            boolean isCurrent = entry.equals(selected);
            slot.buttonStyle(style -> style
                    .baseTexture(AxiomTheme.fill(isCurrent ? AxiomTheme.ACCENT : AxiomTheme.CELL))
                    .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                    .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
            var icon = new UIElement();
            icon.layout(layout -> layout.widthPercent(100).heightPercent(100));
            icon.style(style -> style.backgroundTexture(BlockPickerDialog.iconForEntry(entry)));
            slot.addChildren(icon);
            slot.style(style -> style.tooltips(
                    ModCompatRegistry.formatPaletteLabel(entry.state(), entry.compatTag())));
            slot.setOnClick(e -> {
                ClientBlockPalette.select(entry);
                syncBlockPalette(true);
            });
            recentBlocksRow.addChildren(slot);
        }
    }

    private void syncHistory(boolean force) {
        int v = ClientHistoryManager.version();
        if (!force && v == shownHistoryVersion) {
            return;
        }
        shownHistoryVersion = v;

        int size = ClientHistoryManager.size();
        int cursor = ClientHistoryManager.currentIndex();
        boolean busy = ClientHistoryManager.isServerBusy();
        if (busy) {
            historyStats.setText(Component.literal("正在应用世界事务..."));
            historyStats.textStyle(style -> style.textColor(LOCKED_COLOR));
        } else if (size == 0) {
            historyStats.setText(Component.literal("没有历史记录 (0 bytes)"));
            historyStats.textStyle(style -> style.textColor(AxiomTheme.TEXT_MUTED));
        } else {
            historyStats.setText(Component.literal(String.format(
                    "共 %d 条 · 内存 %s", size, formatBytes(ClientHistoryManager.totalBytes()))));
            historyStats.textStyle(style -> style.textColor(AxiomTheme.TEXT_MUTED));
        }

        undoButton.setActive(ClientHistoryManager.canUndo());
        redoButton.setActive(ClientHistoryManager.canRedo());

        historyList.clearAllScrollViewChildren();
        historyList.addScrollViewChild(historyRow(-1, cursor == -1, false, "初始状态"));
        List<ClientHistoryEntry> entries = ClientHistoryManager.entries();
        for (int i = 0; i < entries.size(); i++) {
            ClientHistoryEntry entry = entries.get(i);
            String prefix = switch (entry.kind()) {
                case BLOCK -> "[方块] ";
                case SELECTION -> "[选区] ";
                case CAMERA -> "[视角] ";
                case PIPE_ORDER -> "[管线] ";
            };
            historyList.addScrollViewChild(historyRow(i, i == cursor, i > cursor, prefix + entry.label()));
        }
    }

    private UIElement historyRow(int index, boolean current, boolean future, String label) {
        var btn = new Button();
        btn.setText(Component.literal(label));
        btn.setFocusable(false);
        btn.layout(layout -> layout.widthPercent(100).height(13).paddingHorizontal(3));
        int textColor = current ? 0xFFFFFFFF : future ? FUTURE_TEXT : AxiomTheme.TEXT;
        btn.textStyle(style -> style
                .textColor(textColor)
                .fontSize(7.0f)
                .textAlignHorizontal(Horizontal.LEFT)
                .textWrap(TextWrap.HIDE));
        int baseBg = current ? AxiomTheme.ACCENT : AxiomTheme.PANEL;
        btn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(baseBg))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.CELL)));
        btn.setOnClick(e -> ClientHistoryManager.jumpTo(Minecraft.getInstance(), index));
        return btn;
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private UIElement cameraContent() {
        var content = column();
        content.addChildren(row(posX, posZ), row(posY, speedValue), row(yawValue, pitchValue),
                wrappedHint("左键拖动：平移 · 中键：视角 · 右键：旋转"));
        return content;
    }

    private UIElement worldContent() {
        var content = column();
        content.addChildren(row(timeValue, weatherValue));
        var buttons = new UIElement();
        buttons.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        buttons.addChildren(commandButton("白天", "time set day"), commandButton("夜晚", "time set midnight"));
        configureActionButton(datumGridToggleButton, "基准平面：关", 100,
                () -> EditorTools.FOUNDATION.toggleGridVisible(Minecraft.getInstance()));
        content.addChildren(buttons, datumGridToggleButton);
        return content;
    }

    private static Button commandButton(String label, String command) {
        var button = new Button();
        button.setText(Component.literal(label));
        button.setFocusable(false);
        button.layout(layout -> layout.widthPercent(49).height(13));
        button.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.0f));
        button.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        button.setOnClick(event -> {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                player.connection.sendCommand(command);
            }
        });
        return button;
    }

    private static UIElement column() {
        var content = new UIElement();
        content.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(1));
        return content;
    }

    private static UIElement row(Label left, Label right) {
        var row = new UIElement();
        row.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        left.layout(layout -> layout.widthPercent(50));
        right.layout(layout -> layout.widthPercent(50));
        row.addChildren(left, right);
        return row;
    }

    private static Label valueLabel() {
        var label = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.0f);
        label.textStyle(style -> style.textWrap(TextWrap.HIDE));
        return label;
    }

    private static Label wrappedHint(String text) {
        var label = AxiomTheme.label(Component.literal(text), AxiomTheme.TEXT_MUTED, 8.0f);
        label.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        label.layout(layout -> layout.widthPercent(100));
        return label;
    }

    private void syncMode() {
        var mode = EditorCameraController.viewMode();
        if (mode == shownMode) {
            return;
        }
        shownMode = mode;
        modeLabel.setText(Component.translatable("view.openworldeditor.camera.current",
                Component.translatable(mode.translationKey())));
    }

    private void updateLiveInfo() {
        boolean gridVisible = EditorTools.FOUNDATION.isGridVisible();
        if (gridVisible != shownDatumVisible) {
            shownDatumVisible = gridVisible;
            datumGridToggleButton.setText(Component.literal(gridVisible ? "基准平面：开" : "基准平面：关"));
            datumGridToggleButton.buttonStyle(style -> style
                    .baseTexture(AxiomTheme.fill(gridVisible ? 0xFF1F6E4A : AxiomTheme.CELL))
                    .hoverTexture(AxiomTheme.fill(gridVisible ? 0xFF288D5F : AxiomTheme.HEADER))
                    .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        }
        var camera = EditorViewport.camera();
        posX.setText(Component.literal(String.format("X %.1f", camera.x())));
        posZ.setText(Component.literal(String.format("Z %.1f", camera.z())));
        posY.setText(Component.literal(String.format("Y %.1f", camera.y())));
        speedValue.setText(Component.literal(String.format("速度 %.1f", camera.speed())));
        yawValue.setText(Component.literal(String.format("朝向 %.0f", camera.yaw())));
        pitchValue.setText(Component.literal(String.format("俯仰 %.0f", camera.pitch())));

        var level = Minecraft.getInstance().level;
        if (level == null) {
            timeValue.setText(Component.literal("时间 —"));
            weatherValue.setText(Component.literal("天气 —"));
            return;
        }
        long time = level.getOverworldClockTime() % 24000L;
        String phase;
        if (time < 12000L) {
            phase = "白天";
        } else if (time < 13800L) {
            phase = "黄昏";
        } else if (time < 22200L) {
            phase = "夜晚";
        } else {
            phase = "黎明";
        }
        String weather = level.isThundering() ? "雷雨" : level.isRaining() ? "下雨" : "晴朗";
        timeValue.setText(Component.literal("时间 " + phase));
        weatherValue.setText(Component.literal("天气 " + weather));
    }
}
