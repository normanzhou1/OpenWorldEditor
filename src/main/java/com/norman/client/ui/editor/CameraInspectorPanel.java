package com.norman.client.ui.editor;

import com.norman.client.history.ClientHistoryEntry;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientIrregularSelection;
import com.norman.client.tool.EditorTools;
import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiButton;
import com.norman.client.ui.widget.UiItemSlot;
import com.norman.client.ui.widget.UiLabel;
import com.norman.client.ui.widget.UiScrollView;
import com.norman.client.ui.widget.UiSection;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.openworldeditor.engine.core.blueprint.BomCalculator;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

import java.util.List;

/**
 * Right inspector pane wrapped in a vertical {@link UiScrollView}.
 */
public class CameraInspectorPanel extends UiBox {

    private static final int ERROR_COLOR = 0xFFFF6E6E;
    private static final int LOCKED_COLOR = 0xFFFFD54F;
    private static final int FUTURE_TEXT = 0xFF707070;

    private final UiLabel modeLabel = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
    private final UiLabel posX = valueLabel();
    private final UiLabel posZ = valueLabel();
    private final UiLabel posY = valueLabel();
    private final UiLabel speedValue = valueLabel();
    private final UiLabel yawValue = valueLabel();
    private final UiLabel pitchValue = valueLabel();

    private final UiLabel selectionSummary = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_BODY).setWrap(true);
    private final UiLabel selectionCoords = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiLabel selectionHint = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiBox selectionActions = UiBox.column().gap(2.0f);
    private final UiButton lockSelectionButton = new UiButton();
    private final UiButton clearSelectionButton = new UiButton();
    private final UiButton fillSelectionButton = new UiButton();

    private final UiItemSlot blockPreviewIcon = new UiItemSlot();
    private final UiLabel blockPreviewName = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
    private final UiLabel blockPreviewId = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
    private final UiButton searchBlockButton = new UiButton();
    private final UiButton eyedropperButton = new UiButton();
    private final UiBox recentBlocksRow = UiBox.row().align(UiAlign.CENTER).gap(2.0f);

    private final UiLabel historyStats = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiButton undoButton = new UiButton();
    private final UiButton redoButton = new UiButton();
    private final UiScrollView historyList = new UiScrollView();

    private final UiLabel timeValue = valueLabel();
    private final UiLabel weatherValue = valueLabel();
    private final UiButton datumGridToggleButton = new UiButton();
    private final ViewCubeWidget cube = new ViewCubeWidget();

    private UiSection placementSection;
    private final UiLabel placementInfoLabel = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiButton keepExistingButton = new UiButton();
    private final UiButton pasteAirButton = new UiButton();
    private final UiButton smartCopyButton = new UiButton();
    private final UiButton clipboardSmartCopyButton = new UiButton();
    private final UiButton confirmPasteButton = new UiButton();

    private final UiLabel clipboardStatusLabel = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiLabel clipboardBomLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiButton copyButton = new UiButton();
    private final UiButton cutButton = new UiButton();
    private final UiButton moveButton = new UiButton();
    private final UiButton pastePreviewButton = new UiButton();
    private final UiButton saveBlueprintButton = new UiButton();
    private final UiButton loadBlueprintButton = new UiButton();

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
    private int shownIrregularVersion = -1;
    private int ticks;

    public CameraInspectorPanel() {
        setWidthPercent(100);
        setHeightPercent(100);
        setBackgroundColor(AxiomPalette.PANEL_DARK);
        setBorderColor(AxiomPalette.BORDER);

        UiScrollView scroller = new UiScrollView();
        scroller.setWidthPercent(100);
        scroller.setHeightPercent(100);
        scroller.content().setPadding(UiInsets.all(2.0f));
        scroller.content().setGap(2.0f);

        placementSection = new UiSection("放置选项", placementContent());
        scroller.content().addAll(
                placementSection,
                new UiSection("剪贴板 / 蓝图", clipboardContent()),
                new UiSection("视角", viewContent()),
                new UiSection("相机", cameraContent()),
                new UiSection("选择", selectionContent()),
                new UiSection("选择的方块", blockPaletteContent()),
                new UiSection("历史记录", historyContent()),
                new UiSection("世界选项", worldContent()));
        add(scroller);

        syncMode();
        syncSelection(true);
        syncBlockPalette(true);
        syncHistory(true);
        syncBlueprintUi(true);
        updateLiveInfo();
    }

    @Override
    public void onTick() {
        syncMode();
        syncSelection(false);
        syncBlockPalette(false);
        syncHistory(false);
        syncBlueprintUi(false);
        if (++ticks % 5 == 0) {
            updateLiveInfo();
        }
    }

    public void openBlockPicker() {
        BlockPickerWindow.show(findRoot(), -1, () -> syncBlockPalette(true));
    }

    public void openSaveBlueprintDialog() {
        BlueprintModal.showSaveDialog(findRoot(), () -> syncBlueprintUi(true));
    }

    public void openLoadBlueprintDialog() {
        BlueprintModal.showLoadDialog(findRoot(), () -> syncBlueprintUi(true));
    }

    private UiBox placementContent() {
        UiBox content = sectionCol();
        content.setGap(2.0f);
        placementInfoLabel.setWidthPercent(100);

        UiBox toggleRow = twoButtonRow(
                configureActionButton(keepExistingButton, "保留已有:关", ClientBlueprintPreview::toggleKeepExisting),
                configureActionButton(pasteAirButton, "粘贴空气:关", ClientBlueprintPreview::togglePasteAir));
        configureActionButton(smartCopyButton, "智能防刷物:关", ClientBlueprintPreview::toggleSmartCopy);
        smartCopyButton.setWidthPercent(100);

        UiBox rotRow = twoButtonRow(
                smallButton("顺时针90° (R)", ClientBlueprintPreview::rotateCw90),
                smallButton("逆时针 (Shift+R)", ClientBlueprintPreview::rotateCcw90));
        UiBox mirrorRow = twoButtonRow(
                smallButton("X 镜像 (F)", ClientBlueprintPreview::mirrorX),
                smallButton("Z 镜像 (Shift+F)", ClientBlueprintPreview::mirrorZ));
        UiButton snapBtn = smallButton("贴合地面", () -> ClientBlueprintPreview.snapToGround(Minecraft.getInstance()));
        snapBtn.setWidthPercent(100);

        configureActionButton(confirmPasteButton, "确认放置 (Enter)",
                () -> ClientBlueprintPreview.confirm(Minecraft.getInstance(), false, false));
        confirmPasteButton.setWidthPercent(100);
        confirmPasteButton.setColors(AxiomPalette.SUCCESS, AxiomPalette.SUCCESS_HOVER, 0xFF165236);

        UiBox copySelectRow = twoButtonRow(
                smallButton("粘贴副本", () -> ClientBlueprintPreview.confirm(Minecraft.getInstance(), true, false)),
                smallButton("放置并选中", () -> ClientBlueprintPreview.confirm(Minecraft.getInstance(), false, true)));
        UiButton cancelBtn = smallButton("取消预览 (Esc)", ClientBlueprintPreview::cancel);
        cancelBtn.setWidthPercent(100);

        content.addAll(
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

    private UiBox clipboardContent() {
        UiBox content = sectionCol();
        content.setGap(2.0f);

        clipboardStatusLabel.setWidthPercent(100);
        clipboardBomLabel.setWidthPercent(100);

        UiBox row1 = twoButtonRow(
                configureActionButton(copyButton, "复制 (Ctrl+C)",
                        () -> ClientBlueprintPreview.requestCopy(Minecraft.getInstance())),
                configureActionButton(cutButton, "剪切 (Ctrl+X)",
                        () -> ClientBlueprintPreview.requestCut(Minecraft.getInstance())));
        UiBox row2 = twoButtonRow(
                configureActionButton(moveButton, "移动 (Ctrl+M)",
                        () -> ClientBlueprintPreview.requestMove(Minecraft.getInstance())),
                configureActionButton(pastePreviewButton, "粘贴 (Ctrl+V)",
                        () -> ClientBlueprintPreview.enterPastePreview(Minecraft.getInstance())));
        UiBox row3 = twoButtonRow(
                configureActionButton(saveBlueprintButton, "保存 / 导出", this::openSaveBlueprintDialog),
                configureActionButton(loadBlueprintButton, "加载 / 导入", this::openLoadBlueprintDialog));
        configureActionButton(clipboardSmartCopyButton, "智能防刷物:关", ClientBlueprintPreview::toggleSmartCopy);
        clipboardSmartCopyButton.setWidthPercent(100);

        content.addAll(clipboardStatusLabel, clipboardBomLabel, row1, row2, row3, clipboardSmartCopyButton);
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
        clipboardSmartCopyButton.setText(smartCopyText);
        if (placementSection != null) {
            placementSection.setVisible(preview);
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
            placementInfoLabel.setText(String.format("%s (%d,%d,%d) %d×%d×%d · %s%s",
                    modeTag,
                    ClientBlueprintPreview.originX(),
                    ClientBlueprintPreview.originY(),
                    ClientBlueprintPreview.originZ(),
                    ClientBlueprintPreview.currentSizeX(),
                    ClientBlueprintPreview.currentSizeY(),
                    ClientBlueprintPreview.currentSizeZ(),
                    ClientBlueprintPreview.transform().describe(),
                    coarseHint));
            keepExistingButton.setText(ClientBlueprintPreview.isKeepExisting() ? "保留已有:开" : "保留已有:关");
            pasteAirButton.setText(ClientBlueprintPreview.isPasteAir() ? "粘贴空气:开" : "粘贴空气:关");
            smartCopyButton.setText(smartCopyText);
            confirmPasteButton.setEnabled(!coarse);
            confirmPasteButton.setText(coarse
                    ? "左键点击确定粗调位置"
                    : (ClientBlueprintPreview.isMoveMode() ? "确认移动 (Enter)" : "确认放置 (Enter)"));
        }
        undoButton.setEnabled(ClientHistoryManager.canUndo());
        redoButton.setEnabled(ClientHistoryManager.canRedo());

        if (ClientBlueprintPreview.hasClipboard()) {
            BomCalculator.Bom bom = ClientBlueprintPreview.clipboardBom();
            clipboardStatusLabel.setText(String.format("%s · %d×%d×%d (%d 格)",
                    ClientBlueprintPreview.clipboardName(),
                    ClientBlueprintPreview.baseSizeX(),
                    ClientBlueprintPreview.baseSizeY(),
                    ClientBlueprintPreview.baseSizeZ(),
                    bom.totalNonAirBlocks()));
            StringBuilder bomText = new StringBuilder();
            int limit = Math.min(3, bom.entries().size());
            for (int i = 0; i < limit; i++) {
                BomCalculator.Entry e = bom.entries().get(i);
                if (i > 0) {
                    bomText.append(" · ");
                }
                bomText.append(e.blockId().replace("minecraft:", "")).append("×").append(e.count());
            }
            clipboardBomLabel.setText(bomText.length() == 0 ? "（仅空气）" : bomText.toString());
        } else {
            clipboardStatusLabel.setText("剪贴板：空");
            clipboardBomLabel.setText("框选后按 Ctrl+C 复制 / Ctrl+M 移动");
        }
    }

    private static UiBox twoButtonRow(UiButton left, UiButton right) {
        UiBox row = UiBox.row().gap(2.0f);
        row.setWidthPercent(100);
        row.setHeight(13.0f);
        left.setWidthFlex(1.0f);
        left.setHeight(13.0f);
        right.setWidthFlex(1.0f);
        right.setHeight(13.0f);
        row.addAll(left, right);
        return row;
    }

    private static UiButton smallButton(String text, Runnable action) {
        UiButton btn = new UiButton();
        return configureActionButton(btn, text, action);
    }

    private UiBox viewContent() {
        UiBox content = UiBox.column().align(UiAlign.CENTER).gap(3.0f);
        content.setWidthPercent(100);

        cube.setWidthPercent(100);
        cube.setHeight(112.0f);
        content.add(cube);

        modeLabel.setWidthPercent(100);
        modeLabel.setHeight(10.0f);
        modeLabel.setHorizontalAlign(UiAlign.CENTER);
        content.add(modeLabel);

        UiButton reset = new UiButton("回到透视",
                () -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.PERSPECTIVE));
        reset.setWidthPercent(100);
        reset.setHeight(13.0f);
        reset.setTextScale(AxiomPalette.SCALE_SMALL);
        reset.setColors(AxiomPalette.CELL, AxiomPalette.HEADER, AxiomPalette.PANEL);
        content.add(reset);

        content.add(wrappedHint("点击面切换视角"));
        return content;
    }

    private UiBox selectionContent() {
        UiBox content = sectionCol();
        selectionSummary.setWidthPercent(100);
        selectionCoords.setWidthPercent(100);
        selectionHint.setWidthPercent(100);

        selectionActions.setWidthPercent(100);
        UiBox lockClearRow = twoButtonRow(
                configureActionButton(lockSelectionButton, "固定 (Enter)", () -> {
                    EditorTools.BOX_SELECT.toggleSelectionLock();
                    syncSelection(true);
                }),
                configureActionButton(clearSelectionButton, "取消 (Esc)", () -> {
                    EditorTools.BOX_SELECT.clearSelection();
                    ClientIrregularSelection.clear();
                    syncSelection(true);
                }));

        configureActionButton(fillSelectionButton, "填充所选方块 (Ctrl+F)",
                () -> ClientBlockPalette.requestFillSelection(Minecraft.getInstance()));
        fillSelectionButton.setWidthPercent(100);
        fillSelectionButton.setColors(0xFF284664, AxiomPalette.ACCENT, 0xFF1F364E);

        selectionActions.addAll(lockClearRow, fillSelectionButton);
        content.addAll(selectionSummary, selectionCoords, selectionHint, selectionActions);
        return content;
    }

    private UiBox blockPaletteContent() {
        UiBox content = sectionCol();
        content.setGap(3.0f);

        UiButton previewBtn = new UiButton();
        previewBtn.setWidthPercent(100);
        previewBtn.setHeight(26.0f);
        previewBtn.setDirection(UiDirection.ROW);
        previewBtn.setCrossAlign(UiAlign.CENTER);
        previewBtn.setPadding(UiInsets.symmetric(0.0f, 3.0f));
        previewBtn.setGap(4.0f);
        previewBtn.setColors(AxiomPalette.CELL, AxiomPalette.HEADER, AxiomPalette.PANEL);
        previewBtn.setOnClick(this::openBlockPicker);
        previewBtn.setTooltip("点击打开方块搜索窗口");

        blockPreviewIcon.setWidth(20.0f);
        blockPreviewIcon.setHeight(20.0f);
        blockPreviewIcon.setHitTestable(false);

        UiBox labels = UiBox.column().gap(1.0f);
        labels.setWidthFlex(1.0f);
        labels.setHitTestable(false);
        blockPreviewName.setWidthPercent(100);
        blockPreviewName.setHeight(10.0f);
        blockPreviewId.setWidthPercent(100);
        blockPreviewId.setHeight(9.0f);
        labels.addAll(blockPreviewName, blockPreviewId);
        previewBtn.addAll(blockPreviewIcon, labels);

        UiBox buttonsRow = twoButtonRow(
                configureActionButton(searchBlockButton, "搜索方块", this::openBlockPicker),
                configureActionButton(eyedropperButton, "取色器 (Q)", () -> {
                    ClientBlockPalette.toggleEyedropper();
                    syncBlockPalette(true);
                }));

        recentBlocksRow.setWidthPercent(100);
        recentBlocksRow.setHeight(18.0f);

        content.addAll(previewBtn, buttonsRow, recentBlocksRow);
        return content;
    }

    private UiBox historyContent() {
        UiBox content = sectionCol();
        content.setGap(2.0f);
        historyStats.setWidthPercent(100);

        UiBox actionsRow = twoButtonRow(
                configureActionButton(undoButton, "撤销 (Ctrl+Z)",
                        () -> ClientHistoryManager.undo(Minecraft.getInstance())),
                configureActionButton(redoButton, "重做 (Ctrl+Y)",
                        () -> ClientHistoryManager.redo(Minecraft.getInstance())));

        historyList.setWidthPercent(100);
        historyList.setHeight(92.0f);
        historyList.setBackgroundColor(AxiomPalette.PANEL_DARK);

        content.addAll(historyStats, actionsRow, historyList);
        return content;
    }

    private static UiButton configureActionButton(UiButton button, String text, Runnable action) {
        button.setText(text);
        button.setHeight(13.0f);
        button.setTextScale(AxiomPalette.SCALE_SMALL);
        button.setColors(AxiomPalette.CELL, AxiomPalette.HEADER, AxiomPalette.PANEL);
        button.setOnClick(action);
        return button;
    }

    private void syncSelection(boolean force) {
        if (ClientIrregularSelection.isPresent()) {
            int iv = ClientIrregularSelection.version();
            if (!force && iv == shownIrregularVersion) {
                return;
            }
            shownIrregularVersion = iv;
            shownDragBox = null;
            shownSelection = null;
            BlockBox b = ClientIrregularSelection.bounds();
            selectionSummary.setText(String.format("不规则选区 · %d 格", ClientIrregularSelection.size()));
            selectionSummary.setColor(0xFF6CE5FF);
            selectionCoords.setVisible(true);
            selectionCoords.setText(String.format("外接 (%d,%d,%d)→(%d,%d,%d)",
                    b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ()));
            selectionActions.setVisible(true);
            lockSelectionButton.setVisible(false);
            selectionHint.setVisible(true);
            selectionHint.setColor(AxiomPalette.TEXT_MUTED);
            selectionHint.setText(ClientIrregularSelection.sourceLabel() + " · Ctrl+C/X/M/F 或 Del清空");
            return;
        }
        shownIrregularVersion = -1;
        lockSelectionButton.setVisible(true);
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
        selectionActions.setVisible(false);
        if (!current.note().isEmpty()) {
            selectionSummary.setText("选区被拒绝");
            selectionSummary.setColor(ERROR_COLOR);
            selectionCoords.setVisible(false);
            selectionHint.setVisible(true);
            selectionHint.setColor(ERROR_COLOR);
            selectionHint.setText(current.note());
            return;
        }
        selectionSummary.setText("未选择任何方块");
        selectionSummary.setColor(AxiomPalette.TEXT_MUTED);
        selectionCoords.setVisible(false);
        selectionHint.setVisible(false);
    }

    private void showBoxReadout(BlockBox box, boolean singleCornerPending, boolean locked) {
        selectionSummary.setText(String.format("%d × %d × %d (%d 格)",
                box.sizeX(), box.sizeY(), box.sizeZ(), box.volume()));
        selectionSummary.setColor(locked ? LOCKED_COLOR : AxiomPalette.TEXT);
        selectionCoords.setVisible(true);
        selectionCoords.setText(String.format("(%d, %d, %d) → (%d, %d, %d)",
                box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ()));
        selectionActions.setVisible(true);
        lockSelectionButton.setText(locked ? "解锁 (Enter)" : "固定 (Enter)");
        if (locked) {
            selectionHint.setVisible(true);
            selectionHint.setColor(LOCKED_COLOR);
            selectionHint.setText("已固定（Enter 解锁 / Esc 取消）");
        } else if (singleCornerPending) {
            selectionHint.setVisible(true);
            selectionHint.setColor(AxiomPalette.TEXT_MUTED);
            selectionHint.setText("已定首角，再点击对角完成选区");
        } else {
            selectionHint.setVisible(false);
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
        blockPreviewIcon.setItemPayload(EditorItemPayload.iconForEntry(selected));
        blockPreviewName.setText(ModCompatRegistry.formatPaletteLabel(selected.state(), selected.compatTag()).getString());
        blockPreviewId.setText(BuiltInRegistries.BLOCK.getKey(block).toString());

        eyedropperButton.setText(armed ? "点击世界采样..." : "取色器 (Q)");
        eyedropperButton.setColors(
                armed ? AxiomPalette.ACCENT : AxiomPalette.CELL,
                AxiomPalette.HEADER,
                AxiomPalette.PANEL);

        recentBlocksRow.clearChildren();
        List<ClientBlockPalette.PaletteEntry> recent = ClientBlockPalette.recentEntries();
        int count = Math.min(6, recent.size());
        for (int i = 0; i < count; i++) {
            ClientBlockPalette.PaletteEntry entry = recent.get(i);
            UiItemSlot slot = new UiItemSlot();
            slot.setWidth(16.0f);
            slot.setHeight(16.0f);
            slot.setSelected(entry.equals(selected));
            slot.setItemPayload(EditorItemPayload.iconForEntry(entry));
            slot.setTooltip(ModCompatRegistry.formatPaletteLabel(entry.state(), entry.compatTag()).getString());
            slot.setOnLeftClick(() -> {
                ClientBlockPalette.select(entry);
                syncBlockPalette(true);
            });
            recentBlocksRow.add(slot);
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
            historyStats.setText("正在应用世界事务...");
            historyStats.setColor(LOCKED_COLOR);
        } else if (size == 0) {
            historyStats.setText("没有历史记录 (0 bytes)");
            historyStats.setColor(AxiomPalette.TEXT_MUTED);
        } else {
            historyStats.setText(String.format("共 %d 条 · 内存 %s", size, formatBytes(ClientHistoryManager.totalBytes())));
            historyStats.setColor(AxiomPalette.TEXT_MUTED);
        }

        undoButton.setEnabled(ClientHistoryManager.canUndo());
        redoButton.setEnabled(ClientHistoryManager.canRedo());

        historyList.content().clearChildren();
        historyList.content().add(historyRow(-1, cursor == -1, false, "初始状态"));
        List<ClientHistoryEntry> entries = ClientHistoryManager.entries();
        for (int i = 0; i < entries.size(); i++) {
            ClientHistoryEntry entry = entries.get(i);
            String prefix = switch (entry.kind()) {
                case BLOCK -> "[方块] ";
                case SELECTION -> "[选区] ";
                case CAMERA -> "[视角] ";
                case PIPE_ORDER -> "[管线] ";
            };
            historyList.content().add(historyRow(i, i == cursor, i > cursor, prefix + entry.label()));
        }
    }

    private UiButton historyRow(int index, boolean current, boolean future, String label) {
        UiButton btn = new UiButton(label, () -> ClientHistoryManager.jumpTo(Minecraft.getInstance(), index));
        btn.setWidthPercent(100);
        btn.setHeight(13.0f);
        btn.setTextScale(AxiomPalette.SCALE_SMALL);
        btn.setTextColor(current ? 0xFFFFFFFF : future ? FUTURE_TEXT : AxiomPalette.TEXT);
        btn.setColors(current ? AxiomPalette.ACCENT : AxiomPalette.PANEL, AxiomPalette.HEADER, AxiomPalette.CELL);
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

    private UiBox cameraContent() {
        UiBox content = sectionCol();
        content.addAll(
                twoLabelRow(posX, posZ),
                twoLabelRow(posY, speedValue),
                twoLabelRow(yawValue, pitchValue),
                wrappedHint("左键拖动：平移 · 中键：视角 · 右键：旋转"));
        return content;
    }

    private UiBox worldContent() {
        UiBox content = sectionCol();
        content.setGap(2.0f);
        content.add(twoLabelRow(timeValue, weatherValue));
        UiBox buttons = twoButtonRow(
                commandButton("白天", "time set day"),
                commandButton("夜晚", "time set midnight"));
        configureActionButton(datumGridToggleButton, "基准平面：关",
                () -> EditorTools.FOUNDATION.toggleGridVisible(Minecraft.getInstance()));
        datumGridToggleButton.setWidthPercent(100);
        content.addAll(buttons, datumGridToggleButton);
        return content;
    }

    private static UiButton commandButton(String label, String command) {
        return smallButton(label, () -> {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                player.connection.sendCommand(command);
            }
        });
    }

    private static UiBox sectionCol() {
        UiBox col = UiBox.column().gap(1.0f);
        col.setWidthPercent(100);
        return col;
    }

    private static UiBox twoLabelRow(UiLabel left, UiLabel right) {
        UiBox row = UiBox.row().gap(2.0f);
        row.setWidthPercent(100);
        row.setHeight(10.0f);
        left.setWidthFlex(1.0f);
        right.setWidthFlex(1.0f);
        row.addAll(left, right);
        return row;
    }

    private static UiLabel valueLabel() {
        return new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
    }

    private static UiLabel wrappedHint(String text) {
        UiLabel label = new UiLabel(text, AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        label.setWrap(true);
        label.setWidthPercent(100);
        return label;
    }

    private void syncMode() {
        var mode = EditorCameraController.viewMode();
        if (mode == shownMode) {
            return;
        }
        shownMode = mode;
        modeLabel.setText(Component.translatable("view.openworldeditor.camera.current",
                Component.translatable(mode.translationKey())).getString());
    }

    private void updateLiveInfo() {
        boolean gridVisible = EditorTools.FOUNDATION.isGridVisible();
        if (gridVisible != shownDatumVisible) {
            shownDatumVisible = gridVisible;
            datumGridToggleButton.setText(gridVisible ? "基准平面：开" : "基准平面：关");
            datumGridToggleButton.setColors(
                    gridVisible ? AxiomPalette.SUCCESS : AxiomPalette.CELL,
                    gridVisible ? AxiomPalette.SUCCESS_HOVER : AxiomPalette.HEADER,
                    AxiomPalette.PANEL);
        }
        var camera = EditorViewport.camera();
        posX.setText(String.format("X %.1f", camera.x()));
        posZ.setText(String.format("Z %.1f", camera.z()));
        posY.setText(String.format("Y %.1f", camera.y()));
        speedValue.setText(String.format("速度 %.1f", camera.speed()));
        yawValue.setText(String.format("朝向 %.0f", camera.yaw()));
        pitchValue.setText(String.format("俯仰 %.0f", camera.pitch()));

        var level = Minecraft.getInstance().level;
        if (level == null) {
            timeValue.setText("时间 —");
            weatherValue.setText("天气 —");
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
        timeValue.setText("时间 " + phase);
        weatherValue.setText("天气 " + weather);
    }
}
