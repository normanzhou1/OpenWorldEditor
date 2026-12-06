package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.norman.client.tool.BoxSelectTool;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTool;
import com.norman.client.tool.EditorTools;
import com.norman.client.tool.FoundationTool;
import com.norman.client.tool.PipeRouteTool;
import com.norman.client.tool.PlacementTool;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionGizmoMath;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Axiom-style left tool pane: a 4x4 tool grid on top and a scrollable live tool-options section below.
 */
public class ToolBarView extends View {

    private static final int CELL_SIZE = 24;
    private static final int EMERALD_BASE = 0xFF1F6E4A;
    private static final int EMERALD_HOVER = 0xFF288D5F;
    private static final int EMERALD_PRESSED = 0xFF165236;

    private final Button cameraButton = toolButton(Icons.MOVE, "相机移动 (1)", EditorTools.CAMERA_MOVE);
    private final Button boxSelectButton = toolButton(Icons.GRID, "盒选工具 (2)", EditorTools.BOX_SELECT);
    private final Button foundationButton = toolButton(Icons.PAGE_FIT, "基准地基工具 (3)", EditorTools.FOUNDATION);
    private final Button placementButton = toolButton(Icons.WIDGET_BASIC, "放置工具 (4)", EditorTools.PLACEMENT);
    private final Button pipeRouteButton = toolButton(Icons.LINK, "铺线工具 (5)", EditorTools.PIPE_ROUTE);
    private final Button inspectSelectButton = toolButton(Icons.CURSOR, "单方块/机器选择 (6)", EditorTools.INSPECT_SELECT);

    private final Label airModeLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 8.0f);
    private final Button airModeButton = new Button();
    private final UIElement selectionCoordsBox = optionsColumn();
    private final TextField selCenterX = new TextField();
    private final TextField selCenterY = new TextField();
    private final TextField selCenterZ = new TextField();
    private final TextField selSizeX = new TextField();
    private final TextField selSizeY = new TextField();
    private final TextField selSizeZ = new TextField();

    private final TextField datumYField = new TextField();
    private final Button pickDatumButton = smallActionButton("吸取基准高度");
    private final Button clearAboveButton = smallActionButton("清上方：开");
    private final Button clearHeightButton = smallActionButton("高 32");
    private final Button fillBelowButton = smallActionButton("填下方：开");
    private final Button fillDepthButton = smallActionButton("深 16");
    private final Button protectStructuresButton = smallActionButton("保护建筑：开");
    private final Button gridVisibleButton = smallActionButton("基准平面显示：关");
    private final Label materialLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.5f);
    private final Button executeVisibleButton = new Button();
    private final Button executeSelectionButton = smallActionButton("平整当前选区");

    private final Label placementCarrierLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 8.0f);
    private final Label placementAirLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.5f);
    private final Button placementImportButton = smallActionButton("导入蓝图");
    private final Button placementClipboardButton = smallActionButton("载入剪贴板");
    private final Button placementSwitchBlockButton = smallActionButton("切回单方块模式");
    private final UIElement placementBlueprintControls = optionsColumn();
    private final TextField placementSpacingField = new TextField();
    private final Button placementProtectAirButton = smallActionButton("保护蓝图内空气：关");
    private final Button placementSmartCopyButton = smallActionButton("智能防刷物：关");
    private final Button placementAirButton = smallActionButton("切换浮空选点 (X)");
    private final Button placementForceButton = smallActionButton("强制放置：关");
    private final Label placementConflictLabel = AxiomTheme.label(Component.empty(), 0xFFFF6E6E, 7.5f);

    private final Label pipeMaterialLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 8.0f);
    private final Label pipeAirLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.5f);
    private final Button pipeAirButton = smallActionButton("切换浮空选点 (X)");
    private final Button pipeBendButton = smallActionButton("拐向：先X后Z再Y (R)");
    private final Button pipeSwapFirstButton = smallActionButton("交换第一优先 (G)");
    private final Button pipeSwapSecondButton = smallActionButton("交换第二优先 (Ctrl+G)");
    private final Button pipeForceButton = smallActionButton("强制覆盖：关");
    private final Button pipeEndChainButton = smallActionButton("结束当前管线 (Esc)");
    private final Label pipeChainLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.5f);

    private final UIElement cameraOptions = buildCameraOptions();
    private final UIElement boxSelectOptions = buildBoxSelectOptions();
    private final UIElement foundationOptions = buildFoundationOptions();
    private final UIElement placementOptions = buildPlacementOptions();
    private final UIElement pipeRouteOptions = buildPipeRouteOptions();
    private final UIElement inspectSelectOptions = buildInspectSelectOptions();

    private EditorTool shownTool;
    private boolean shownAirMode;
    private long shownAirDistance = -1L;
    private BlockBox shownSelectionBox;

    private int shownDatumY = Integer.MIN_VALUE;
    private boolean shownPickingDatum;
    private boolean shownClearAbove;
    private int shownClearHeight = -1;
    private boolean shownFillBelow;
    private int shownFillDepth = -1;
    private boolean shownProtect;
    private boolean shownGridVisible;
    private String shownMaterial = "";
    private int shownPlacementVersion = -1;
    private String shownPlacementPalette = "";
    private int shownPipeVersion = -1;
    private String shownPipePalette = "";

    public ToolBarView() {
        super("view.openworldeditor.tools");
        setFloatable(false);
        style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        var scroller = new ScrollerView();
        scroller.layout(layout -> layout.widthPercent(100).heightPercent(100));
        scroller.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.AUTO)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .scrollerViewStyle(2));

        scroller.addScrollViewChild(new PanelSection(Component.literal("工具面板"), toolGrid()));
        scroller.addScrollViewChild(new PanelSection(Component.literal("工具选项"), toolOptionsContainer()));
        addChildren(scroller);

        syncActiveTool(true);
        addEventListener(UIEvents.TICK, event -> syncActiveTool(false));
    }

    private UIElement toolGrid() {
        var grid = new UIElement();
        grid.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(2));

        for (int row = 0; row < 4; row++) {
            var rowElement = new UIElement();
            rowElement.layout(layout -> layout
                    .widthPercent(100)
                    .height(CELL_SIZE)
                    .flexDirection(FlexDirection.ROW)
                    .alignItems(AlignItems.CENTER)
                    .gapAll(2));
            for (int column = 0; column < 4; column++) {
                if (row == 0 && column == 0) {
                    rowElement.addChildren(cameraButton);
                } else if (row == 0 && column == 1) {
                    rowElement.addChildren(boxSelectButton);
                } else if (row == 0 && column == 2) {
                    rowElement.addChildren(foundationButton);
                } else if (row == 0 && column == 3) {
                    rowElement.addChildren(placementButton);
                } else if (row == 1 && column == 0) {
                    rowElement.addChildren(pipeRouteButton);
                } else if (row == 1 && column == 1) {
                    rowElement.addChildren(inspectSelectButton);
                } else {
                    rowElement.addChildren(emptyCell());
                }
            }
            grid.addChildren(rowElement);
        }
        return grid;
    }

    private Button toolButton(SpriteTexture icon, String tooltip, EditorTool tool) {
        var button = new Button();
        button.noText();
        button.addPreIcon(icon);
        button.layout(layout -> layout.width(CELL_SIZE).height(CELL_SIZE).paddingAll(2));
        button.style(style -> style.tooltips(Component.literal(tooltip)));
        button.setOnClick(event -> {
            EditorTools.select(tool);
            syncActiveTool(true);
        });
        return button;
    }

    private static UIElement emptyCell() {
        var cell = new UIElement();
        cell.layout(layout -> layout.width(CELL_SIZE).height(CELL_SIZE));
        cell.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.CELL)));
        return cell;
    }

    private UIElement toolOptionsContainer() {
        var container = new UIElement();
        container.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN));
        container.addChildren(cameraOptions, boxSelectOptions, foundationOptions, placementOptions, pipeRouteOptions, inspectSelectOptions);
        return container;
    }

    private static UIElement buildInspectSelectOptions() {
        var content = optionsColumn();
        var name = AxiomTheme.label(Component.literal("单方块 / 机器选择 (6)"), 0xFFFFFFFF, 9.0f);
        name.layout(layout -> layout.widthPercent(100));
        Button modeBtn = smallActionButton(
                EditorTools.INSPECT_SELECT.isDirectEmbeddedGuiMode()
                        ? "左键：直接弹操作浮窗 (方案A)"
                        : "左键：先弹遥测小窗 (方案B)");
        modeBtn.setOnClick(e -> {
            EditorTools.INSPECT_SELECT.toggleDirectEmbeddedGuiMode();
            modeBtn.setText(Component.literal(
                    EditorTools.INSPECT_SELECT.isDirectEmbeddedGuiMode()
                            ? "左键：直接弹操作浮窗 (方案A)"
                            : "左键：先弹遥测小窗 (方案B)"));
        });
        content.addChildren(
                name,
                modeBtn,
                hint("左键点击：视口内直接打开机器悬浮操作窗（窗口外可继续旋转/缩放/飞行）"),
                hint("Alt + 左键：自动识别单方块或整台多方块机器并框选为当前选区"),
                hint("框选后可直接 Ctrl+C / Ctrl+X / Ctrl+M / R / F 复制、移动或旋转"));
        return content;
    }

    private static UIElement buildCameraOptions() {
        var content = optionsColumn();
        var name = AxiomTheme.label(Component.literal("相机移动 (1)"), AxiomTheme.TEXT, 9.0f);
        name.layout(layout -> layout.widthPercent(100));
        content.addChildren(name,
                hint("左键拖动：平移画布"),
                hint("中键拖动：自由视角"),
                hint("右键拖动：旋转"),
                hint("滚轮：缩放"),
                hint("WASD / 空格 / Shift：移动"),
                hint("右 Shift：关闭编辑器"));
        return content;
    }

    private UIElement buildBoxSelectOptions() {
        var content = optionsColumn();
        var name = AxiomTheme.label(Component.literal("盒选工具 (2)"), AxiomTheme.TEXT, 9.0f);
        name.layout(layout -> layout.widthPercent(100));

        airModeLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        airModeLabel.layout(layout -> layout.widthPercent(100));

        airModeButton.layout(layout -> layout.widthPercent(100).height(14));
        airModeButton.setFocusable(false);
        airModeButton.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(8.0f));
        airModeButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        airModeButton.setOnClick(event -> {
            EditorTools.BOX_SELECT.toggleAirTargetMode();
            syncAirMode(true);
        });

        configureCoordFields();

        content.addChildren(name,
                airModeLabel,
                airModeButton,
                selectionCoordsBox,
                hint("左键点击：定角点 1 / 2"),
                hint("选区存在时左键拖动：平移视角"),
                hint("直接拖动任意 8 角白块或三色箭头调整大小"),
                hint("点击选区中心点：拖动粗移 / 箭头平移 / 绿环旋转"),
                hint("选区中心模式：R 旋转框 · F / Shift+F 镜像建筑"),
                hint("Enter 键：固定 / 解锁选区"),
                hint("Esc / Del：取消选区"),
                hint("Ctrl+滚轮：浮空选点并调距（Shift加速）"),
                hint("X 键：恢复贴合方块"),
                hint("中键视角 / 右键旋转 / 滚轮缩放"));
        return content;
    }

    private void configureCoordFields() {
        TextField[] all = {selCenterX, selCenterY, selCenterZ, selSizeX, selSizeY, selSizeZ};
        for (TextField field : all) {
            field.setAnyString();
            field.layout(layout -> layout.flex(1).height(13));
            field.addEventListener(UIEvents.KEY_DOWN, event -> {
                if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    commitSelectionFields();
                    if (getModularUI() != null) {
                        getModularUI().clearFocus();
                    }
                    event.stopPropagation();
                }
            });
            field.addEventListener(UIEvents.BLUR, event -> commitSelectionFields());
        }

        var centerTitle = AxiomTheme.label(Component.literal("中心坐标 (X / Y / Z)"), AxiomTheme.TEXT_MUTED, 7.5f);
        centerTitle.layout(layout -> layout.widthPercent(100));
        var centerRow = threeFieldRow(selCenterX, selCenterY, selCenterZ);

        var sizeTitle = AxiomTheme.label(Component.literal("选区尺寸 (X / Y / Z)"), AxiomTheme.TEXT_MUTED, 7.5f);
        sizeTitle.layout(layout -> layout.widthPercent(100));
        var sizeRow = threeFieldRow(selSizeX, selSizeY, selSizeZ);

        var applyBtn = smallActionButton("应用坐标与尺寸");
        applyBtn.setOnClick(e -> commitSelectionFields());

        var rotMoveRow = twoButtonsRow(
                smallActionButton("旋转框体 90°"),
                smallActionButton("移动建筑 (Ctrl+M)"));
        ((Button) rotMoveRow.getChildren().get(0)).setOnClick(
                e -> EditorTools.BOX_SELECT.rotateSelectionBox90(Minecraft.getInstance()));
        ((Button) rotMoveRow.getChildren().get(1)).setOnClick(
                e -> ClientBlueprintPreview.requestMove(Minecraft.getInstance()));

        var mirrorRow = twoButtonsRow(
                smallActionButton("X 镜像建筑"),
                smallActionButton("Z 镜像建筑"));
        ((Button) mirrorRow.getChildren().get(0)).setOnClick(e -> ClientBlueprintPreview.requestMoveWithTransform(
                Minecraft.getInstance(), ClientBlueprintPreview.PostCaptureAction.MIRROR_X));
        ((Button) mirrorRow.getChildren().get(1)).setOnClick(e -> ClientBlueprintPreview.requestMoveWithTransform(
                Minecraft.getInstance(), ClientBlueprintPreview.PostCaptureAction.MIRROR_Z));

        selectionCoordsBox.addChildren(
                centerTitle, centerRow,
                sizeTitle, sizeRow,
                applyBtn, rotMoveRow, mirrorRow);
    }

    private static UIElement threeFieldRow(TextField a, TextField b, TextField c) {
        var row = new UIElement();
        row.layout(layout -> layout
                .widthPercent(100)
                .height(14)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        row.addChildren(a, b, c);
        return row;
    }

    private static UIElement twoButtonsRow(Button left, Button right) {
        var row = new UIElement();
        row.layout(layout -> layout
                .widthPercent(100)
                .height(14)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        left.layout(layout -> layout.flex(1).height(14));
        right.layout(layout -> layout.flex(1).height(14));
        row.addChildren(left, right);
        return row;
    }

    private void commitSelectionFields() {
        BlockBox current = EditorTools.BOX_SELECT.liveDisplayBox();
        if (current == null) {
            return;
        }
        try {
            int cx = Integer.parseInt(selCenterX.getValue().trim());
            int cy = Integer.parseInt(selCenterY.getValue().trim());
            int cz = Integer.parseInt(selCenterZ.getValue().trim());
            int sx = Integer.parseInt(selSizeX.getValue().trim());
            int sy = Integer.parseInt(selSizeY.getValue().trim());
            int sz = Integer.parseInt(selSizeZ.getValue().trim());
            if (sx < 1 || sy < 1 || sz < 1) {
                if (Minecraft.getInstance().player != null) {
                    Minecraft.getInstance().player.sendOverlayMessage(Component.literal("选区尺寸必须 >= 1"));
                }
                syncSelectionCoords(true);
                return;
            }
            BlockBox next = SelectionGizmoMath.fromCenterAndSize(cx, cy, cz, sx, sy, sz);
            if (!next.equals(current)) {
                EditorTools.BOX_SELECT.applyBoxFromUi(Minecraft.getInstance(), next);
            }
            shownSelectionBox = next;
        } catch (NumberFormatException ex) {
            syncSelectionCoords(true);
        }
    }

    private UIElement buildFoundationOptions() {
        var content = optionsColumn();
        var name = AxiomTheme.label(Component.literal("基准地基工具 (3)"), 0xFF5CFFAE, 9.0f);
        name.layout(layout -> layout.widthPercent(100));

        var yRow = new UIElement();
        yRow.layout(layout -> layout
                .widthPercent(100)
                .height(15)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(2));
        var yCaption = AxiomTheme.label(Component.literal("Y"), 0xFF7CFFB2, 8.0f);
        yCaption.layout(layout -> layout.width(8));
        var minusBtn = smallActionButton("-1");
        minusBtn.layout(layout -> layout.width(18).height(14));
        minusBtn.setOnClick(e -> {
            EditorTools.FOUNDATION.nudgeDatumY(Minecraft.getInstance(), -1);
            syncFoundationOptions(true);
        });
        datumYField.setAnyString();
        datumYField.layout(layout -> layout.flex(1).height(14));
        datumYField.setTextResponder(text -> {
            try {
                int parsed = Integer.parseInt(text.trim());
                EditorTools.FOUNDATION.setDatumY(Minecraft.getInstance(), parsed);
            } catch (NumberFormatException ignored) {
            }
        });
        var plusBtn = smallActionButton("+1");
        plusBtn.layout(layout -> layout.width(18).height(14));
        plusBtn.setOnClick(e -> {
            EditorTools.FOUNDATION.nudgeDatumY(Minecraft.getInstance(), 1);
            syncFoundationOptions(true);
        });
        yRow.addChildren(yCaption, minusBtn, datumYField, plusBtn);

        pickDatumButton.setOnClick(e -> {
            EditorTools.FOUNDATION.togglePickingDatumY();
            syncFoundationOptions(true);
        });

        var clearRow = new UIElement();
        clearRow.layout(layout -> layout.widthPercent(100).height(14).flexDirection(FlexDirection.ROW).gapAll(2));
        clearAboveButton.layout(layout -> layout.flex(1).height(14));
        clearAboveButton.setOnClick(e -> {
            EditorTools.FOUNDATION.toggleClearAbove();
            syncFoundationOptions(true);
        });
        clearHeightButton.layout(layout -> layout.width(34).height(14));
        clearHeightButton.setOnClick(e -> {
            EditorTools.FOUNDATION.cycleClearAboveHeight();
            syncFoundationOptions(true);
        });
        clearRow.addChildren(clearAboveButton, clearHeightButton);

        var fillRow = new UIElement();
        fillRow.layout(layout -> layout.widthPercent(100).height(14).flexDirection(FlexDirection.ROW).gapAll(2));
        fillBelowButton.layout(layout -> layout.flex(1).height(14));
        fillBelowButton.setOnClick(e -> {
            EditorTools.FOUNDATION.toggleFillBelow();
            syncFoundationOptions(true);
        });
        fillDepthButton.layout(layout -> layout.width(34).height(14));
        fillDepthButton.setOnClick(e -> {
            EditorTools.FOUNDATION.cycleFillBelowDepth();
            syncFoundationOptions(true);
        });
        fillRow.addChildren(fillBelowButton, fillDepthButton);

        protectStructuresButton.setOnClick(e -> {
            EditorTools.FOUNDATION.toggleProtectStructures();
            syncFoundationOptions(true);
        });
        gridVisibleButton.setOnClick(e -> {
            EditorTools.FOUNDATION.toggleGridVisible(Minecraft.getInstance());
            syncFoundationOptions(true);
        });

        materialLabel.textStyle(style -> style.textWrap(TextWrap.HIDE));
        materialLabel.layout(layout -> layout.widthPercent(100));

        executeVisibleButton.setText(Component.literal("一键平整视野绿网"));
        executeVisibleButton.setFocusable(false);
        executeVisibleButton.layout(layout -> layout.widthPercent(100).height(16));
        executeVisibleButton.textStyle(style -> style.textColor(0xFFFFFFFF).fontSize(8.5f));
        executeVisibleButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(EMERALD_BASE))
                .hoverTexture(AxiomTheme.fill(EMERALD_HOVER))
                .pressedTexture(AxiomTheme.fill(EMERALD_PRESSED)));
        executeVisibleButton.setOnClick(e -> EditorTools.FOUNDATION.executePlanarizeVisibleGrid(Minecraft.getInstance()));

        executeSelectionButton.setOnClick(e -> EditorTools.FOUNDATION.executePlanarize(Minecraft.getInstance()));

        content.addChildren(name,
                yRow,
                pickDatumButton,
                clearRow,
                fillRow,
                protectStructuresButton,
                gridVisibleButton,
                materialLabel,
                executeVisibleButton,
                executeSelectionButton,
                hint("左键绿网：定选区角点 1 / 2"),
                hint("Ctrl+滚轮 / Alt+滚轮：调 Y（Ctrl+Alt ±4）"),
                hint("PgUp / PgDn：Y ±1 微调"),
                hint("材质来自右侧「选择的方块」"),
                hint("Ctrl+Z / Ctrl+Y：撤销 / 重做"));
        return content;
    }

    private UIElement buildPlacementOptions() {
        var content = optionsColumn();
        var name = AxiomTheme.label(Component.literal("放置工具 (4)"), 0xFF7CC8FF, 9.0f);
        name.layout(layout -> layout.widthPercent(100));

        placementCarrierLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        placementCarrierLabel.layout(layout -> layout.widthPercent(100));
        placementAirLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        placementAirLabel.layout(layout -> layout.widthPercent(100));
        placementConflictLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        placementConflictLabel.layout(layout -> layout.widthPercent(100));

        placementAirButton.setOnClick(e -> {
            EditorTools.PLACEMENT.toggleAirTargetMode();
            syncPlacementOptions(true);
        });
        placementForceButton.setOnClick(e -> {
            EditorTools.PLACEMENT.toggleForcePlace();
            syncPlacementOptions(true);
        });

        var importRow = twoButtonsRow(placementImportButton, placementClipboardButton);
        placementImportButton.setOnClick(e -> BlueprintDialog.showLoadDialog(
                getModularUI(), () -> syncPlacementOptions(true)));
        placementClipboardButton.setOnClick(e -> {
            EditorTools.PLACEMENT.loadFromClipboard(Minecraft.getInstance());
            syncPlacementOptions(true);
        });
        placementSwitchBlockButton.setOnClick(e -> {
            EditorTools.PLACEMENT.switchToBlockMode();
            syncPlacementOptions(true);
        });

        var spacingRow = new UIElement();
        spacingRow.layout(layout -> layout
                .widthPercent(100)
                .height(15)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(2));
        var spacingCaption = AxiomTheme.label(Component.literal("密铺间距"), AxiomTheme.TEXT_MUTED, 7.5f);
        spacingCaption.layout(layout -> layout.width(34));
        var spMinus = smallActionButton("-1");
        spMinus.layout(layout -> layout.width(18).height(14));
        spMinus.setOnClick(e -> {
            EditorTools.PLACEMENT.setTilingSpacing(EditorTools.PLACEMENT.tilingSpacing() - 1);
            syncPlacementOptions(true);
        });
        placementSpacingField.setAnyString();
        placementSpacingField.layout(layout -> layout.flex(1).height(14));
        placementSpacingField.addEventListener(UIEvents.KEY_DOWN, event -> {
            if (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                commitPlacementSpacingField();
                if (getModularUI() != null) {
                    getModularUI().clearFocus();
                }
                event.stopPropagation();
            }
        });
        placementSpacingField.addEventListener(UIEvents.BLUR, event -> commitPlacementSpacingField());
        var spPlus = smallActionButton("+1");
        spPlus.layout(layout -> layout.width(18).height(14));
        spPlus.setOnClick(e -> {
            EditorTools.PLACEMENT.setTilingSpacing(EditorTools.PLACEMENT.tilingSpacing() + 1);
            syncPlacementOptions(true);
        });
        spacingRow.addChildren(spacingCaption, spMinus, placementSpacingField, spPlus);

        placementProtectAirButton.setOnClick(e -> {
            EditorTools.PLACEMENT.toggleProtectBlueprintAir();
            syncPlacementOptions(true);
        });
        placementSmartCopyButton.setOnClick(e -> {
            EditorTools.PLACEMENT.toggleSmartCopy();
            syncPlacementOptions(true);
        });

        placementBlueprintControls.addChildren(
                placementSwitchBlockButton,
                spacingRow,
                placementProtectAirButton,
                placementSmartCopyButton);

        var rotRow = twoButtonsRow(
                smallActionButton("旋转 90° (R)"),
                smallActionButton("X 镜像 (F)"));
        ((Button) rotRow.getChildren().get(0)).setOnClick(e -> EditorTools.PLACEMENT.rotateCw90());
        ((Button) rotRow.getChildren().get(1)).setOnClick(e -> EditorTools.PLACEMENT.mirrorX());

        var rotRow2 = twoButtonsRow(
                smallActionButton("逆时针 (Shift+R)"),
                smallActionButton("Z 镜像 (Shift+F)"));
        ((Button) rotRow2.getChildren().get(0)).setOnClick(e -> EditorTools.PLACEMENT.rotateCcw90());
        ((Button) rotRow2.getChildren().get(1)).setOnClick(e -> EditorTools.PLACEMENT.mirrorZ());

        content.addChildren(name,
                placementCarrierLabel,
                importRow,
                placementBlueprintControls,
                placementAirLabel,
                placementAirButton,
                placementForceButton,
                rotRow,
                rotRow2,
                placementConflictLabel,
                hint("左键按住拖拽：沿轨迹密集排布虚影"),
                hint("Ctrl+右键：擦除模式（多方块整机标红擦除）"),
                hint("左Shift+Ctrl+右键：连锁擦除整条管道/同种方块"),
                hint("往回拖拽：擦除接触到的虚影"),
                hint("松开左键/右键：一次确认（1 条历史）"),
                hint("蓝图自动贴合地形 · Esc取消本次拖拽"),
                hint("Ctrl+滚轮浮空 · X恢复吸附 · R/F旋转镜像"));
        return content;
    }

    private void commitPlacementSpacingField() {
        try {
            int val = Integer.parseInt(placementSpacingField.getValue().trim());
            EditorTools.PLACEMENT.setTilingSpacing(val);
        } catch (NumberFormatException ignored) {
        }
        syncPlacementOptions(true);
    }

    private UIElement buildPipeRouteOptions() {
        var content = optionsColumn();
        var name = AxiomTheme.label(Component.literal("铺线工具 (5)"), 0xFFFFFFFF, 9.0f);
        name.layout(layout -> layout.widthPercent(100));

        pipeMaterialLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        pipeMaterialLabel.layout(layout -> layout.widthPercent(100));
        pipeAirLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        pipeAirLabel.layout(layout -> layout.widthPercent(100));
        pipeChainLabel.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        pipeChainLabel.layout(layout -> layout.widthPercent(100));

        pipeAirButton.setOnClick(e -> {
            EditorTools.PIPE_ROUTE.toggleAirTargetMode();
            syncPipeRouteOptions(true);
        });
        pipeBendButton.setOnClick(e -> {
            EditorTools.PIPE_ROUTE.cycleBendOrder();
            syncPipeRouteOptions(true);
        });
        pipeSwapFirstButton.setOnClick(e -> {
            EditorTools.PIPE_ROUTE.swapFirstPriority();
            syncPipeRouteOptions(true);
        });
        pipeSwapSecondButton.setOnClick(e -> {
            EditorTools.PIPE_ROUTE.swapSecondPriority();
            syncPipeRouteOptions(true);
        });
        pipeForceButton.setOnClick(e -> {
            EditorTools.PIPE_ROUTE.toggleForcePlace();
            syncPipeRouteOptions(true);
        });
        pipeEndChainButton.setOnClick(e -> {
            EditorTools.PIPE_ROUTE.endChain();
            syncPipeRouteOptions(true);
        });

        content.addChildren(name,
                pipeMaterialLabel,
                pipeAirLabel,
                pipeAirButton,
                pipeBendButton,
                pipeSwapFirstButton,
                pipeSwapSecondButton,
                pipeForceButton,
                pipeChainLabel,
                pipeEndChainButton,
                hint("左键点击：设立管线节点并自动连接"),
                hint("移动鼠标：白色点+线实时预览路径"),
                hint("每设一个节点记为 1 条独立历史（Ctrl+Z退回上节点）"),
                hint("R 切换拐向 · G 切换X/Z优先 · Esc 结束当前管线"),
                hint("Ctrl+滚轮浮空 · X恢复吸附 · Q取色采样带流体管道"));
        return content;
    }

    private static Button smallActionButton(String initialText) {
        var btn = new Button();
        btn.setText(Component.literal(initialText));
        btn.setFocusable(false);
        btn.layout(layout -> layout.widthPercent(100).height(14));
        btn.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.5f));
        btn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        return btn;
    }

    private static UIElement optionsColumn() {
        var content = new UIElement();
        content.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(2));
        return content;
    }

    private static Label hint(String text) {
        var label = AxiomTheme.label(Component.literal(text), AxiomTheme.TEXT_MUTED, 8.0f);
        label.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        label.layout(layout -> layout.widthPercent(100));
        return label;
    }

    private void syncActiveTool(boolean force) {
        EditorTool active = EditorTools.active();
        if (force || active != shownTool) {
            shownTool = active;
            styleToolButton(cameraButton, active == EditorTools.CAMERA_MOVE);
            styleToolButton(boxSelectButton, active == EditorTools.BOX_SELECT);
            styleToolButton(foundationButton, active == EditorTools.FOUNDATION);
            styleToolButton(placementButton, active == EditorTools.PLACEMENT);
            styleToolButton(pipeRouteButton, active == EditorTools.PIPE_ROUTE);
            styleToolButton(inspectSelectButton, active == EditorTools.INSPECT_SELECT);
            cameraOptions.setDisplay(active == EditorTools.CAMERA_MOVE);
            boxSelectOptions.setDisplay(active == EditorTools.BOX_SELECT);
            foundationOptions.setDisplay(active == EditorTools.FOUNDATION);
            placementOptions.setDisplay(active == EditorTools.PLACEMENT);
            pipeRouteOptions.setDisplay(active == EditorTools.PIPE_ROUTE);
            inspectSelectOptions.setDisplay(active == EditorTools.INSPECT_SELECT);
        }
        if (active == EditorTools.BOX_SELECT) {
            syncAirMode(force);
            syncSelectionCoords(force);
        } else if (active == EditorTools.FOUNDATION) {
            syncFoundationOptions(force);
        } else if (active == EditorTools.PLACEMENT) {
            syncPlacementOptions(force);
        } else if (active == EditorTools.PIPE_ROUTE) {
            syncPipeRouteOptions(force);
        }
    }

    private void syncSelectionCoords(boolean force) {
        BlockBox box = EditorTools.BOX_SELECT.liveDisplayBox();
        selectionCoordsBox.setDisplay(box != null);
        if (box == null) {
            shownSelectionBox = null;
            return;
        }
        if (anySelectionFieldFocused()) {
            return;
        }
        if (!force && box.equals(shownSelectionBox)) {
            return;
        }
        shownSelectionBox = box;
        int[] c = SelectionGizmoMath.centerBlock(box);
        selCenterX.setText(String.valueOf(c[0]));
        selCenterY.setText(String.valueOf(c[1]));
        selCenterZ.setText(String.valueOf(c[2]));
        selSizeX.setText(String.valueOf(box.sizeX()));
        selSizeY.setText(String.valueOf(box.sizeY()));
        selSizeZ.setText(String.valueOf(box.sizeZ()));
    }

    private boolean anySelectionFieldFocused() {
        return selCenterX.isFocused()
                || selCenterY.isFocused()
                || selCenterZ.isFocused()
                || selSizeX.isFocused()
                || selSizeY.isFocused()
                || selSizeZ.isFocused();
    }

    private void syncFoundationOptions(boolean force) {
        FoundationTool f = EditorTools.FOUNDATION;
        int datumY = f.datumY();
        boolean picking = f.isPickingDatumY();
        boolean clearAbove = f.isClearAbove();
        int clearH = f.clearAboveHeight();
        boolean fillBelow = f.isFillBelow();
        int fillD = f.fillBelowDepth();
        boolean protect = f.isProtectStructures();
        boolean gridVisible = f.isGridVisible();
        String matName = ClientBlockPalette.selected().getBlock().getName().getString();

        if (!force
                && datumY == shownDatumY
                && picking == shownPickingDatum
                && clearAbove == shownClearAbove
                && clearH == shownClearHeight
                && fillBelow == shownFillBelow
                && fillD == shownFillDepth
                && protect == shownProtect
                && gridVisible == shownGridVisible
                && matName.equals(shownMaterial)) {
            return;
        }
        shownDatumY = datumY;
        shownPickingDatum = picking;
        shownClearAbove = clearAbove;
        shownClearHeight = clearH;
        shownFillBelow = fillBelow;
        shownFillDepth = fillD;
        shownProtect = protect;
        shownGridVisible = gridVisible;
        shownMaterial = matName;

        if (!datumYField.isFocused()) {
            datumYField.setText(String.valueOf(datumY));
        }
        pickDatumButton.setText(Component.literal(picking ? "请点击世界方块... (取消)" : "吸取基准高度 Y"));
        pickDatumButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(picking ? EMERALD_BASE : AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(picking ? EMERALD_HOVER : AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        clearAboveButton.setText(Component.literal(clearAbove ? "清上方：开" : "清上方：关"));
        clearHeightButton.setText(Component.literal("高" + clearH));
        fillBelowButton.setText(Component.literal(fillBelow ? "填下方：开" : "填下方：关"));
        fillDepthButton.setText(Component.literal("深" + fillD));
        protectStructuresButton.setText(Component.literal(protect ? "保护建筑：开" : "保护建筑：关"));
        gridVisibleButton.setText(Component.literal(gridVisible ? "基准平面显示：开" : "基准平面显示：关"));
        gridVisibleButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(gridVisible ? EMERALD_BASE : AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(gridVisible ? EMERALD_HOVER : AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        materialLabel.setText(Component.literal("地基材质：" + matName));
    }

    private void syncPlacementOptions(boolean force) {
        PlacementTool p = EditorTools.PLACEMENT;
        int v = p.uiVersion();
        String paletteKey = ClientBlockPalette.selectedEntry().state().toString()
                + "|" + ClientBlockPalette.selectedEntry().compatTag();
        if (!force && v == shownPlacementVersion && paletteKey.equals(shownPlacementPalette)) {
            return;
        }
        shownPlacementVersion = v;
        shownPlacementPalette = paletteKey;

        boolean isBlueprint = p.mode() == PlacementTool.Mode.BLUEPRINT && p.hasBlueprint();
        boolean isMachineBlueprint =
                isBlueprint && p.blueprintSource() == PlacementTool.BlueprintSource.PALETTE_MULTIBLOCK;
        placementBlueprintControls.setDisplay(isBlueprint);
        if (isBlueprint) {
            placementCarrierLabel.setText(Component.literal(String.format(
                    isMachineBlueprint ? "机器蓝图：%s · %d×%d×%d (%d 格) · %s" : "蓝图：%s · %d×%d×%d (%d 格) · %s",
                    p.blueprintName(),
                    p.currentSizeX(), p.currentSizeY(), p.currentSizeZ(),
                    p.blueprintBom().totalNonAirBlocks(),
                    p.transform().describe())));
            placementSwitchBlockButton.setDisplay(!isMachineBlueprint);
            placementSmartCopyButton.setDisplay(!isMachineBlueprint);
            if (!placementSpacingField.isFocused()) {
                placementSpacingField.setText(String.valueOf(p.tilingSpacing()));
            }
            boolean protectAir = p.isProtectBlueprintAir();
            placementProtectAirButton.setText(Component.literal(protectAir ? "保护蓝图内空气：开" : "保护蓝图内空气：关"));
            placementProtectAirButton.buttonStyle(style -> style
                    .baseTexture(AxiomTheme.fill(protectAir ? EMERALD_BASE : AxiomTheme.CELL))
                    .hoverTexture(AxiomTheme.fill(protectAir ? EMERALD_HOVER : AxiomTheme.HEADER))
                    .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
            if (!isMachineBlueprint) {
                placementSmartCopyButton.setText(Component.literal(p.isSmartCopy() ? "智能防刷物：开" : "智能防刷物：关"));
            }
        } else {
            String blockName = com.norman.openworldeditor.engine.world.compat.ModCompatRegistry
                    .formatPaletteLabel(p.effectiveBlockState(), ClientBlockPalette.selectedEntry().compatTag())
                    .getString();
            placementCarrierLabel.setText(Component.literal("模式：单方块 · " + blockName));
        }

        if (p.isAirTargetMode()) {
            long dist = Math.round(p.airTargetDistance());
            placementAirLabel.setText(Component.literal("吸附：浮空 (" + dist + " 格)"));
            placementAirLabel.textStyle(style -> style.textColor(0xFF7CC8FF));
            placementAirButton.setText(Component.literal(isBlueprint ? "恢复地形/绿网贴合 (X)" : "恢复吸附邻格/绿网 (X)"));
        } else {
            placementAirLabel.setText(Component.literal(isBlueprint ? "吸附：地形贴合 / 绿网" : "吸附：方块 6 邻格 / 绿网"));
            placementAirLabel.textStyle(style -> style.textColor(AxiomTheme.TEXT_MUTED));
            placementAirButton.setText(Component.literal("切换浮空选点 (X)"));
        }

        boolean forcePlace = p.isForcePlace();
        placementForceButton.setText(Component.literal(forcePlace ? "强制放置：开" : "强制放置：关"));
        placementForceButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(forcePlace ? 0xFF7D2E2E : AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(forcePlace ? 0xFF9E3A3A : AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));

        int conflicts = p.totalConflictCount();
        placementConflictLabel.setDisplay(conflicts > 0);
        if (conflicts > 0) {
            if (isBlueprint) {
                placementConflictLabel.setText(Component.literal(forcePlace
                        ? "冲突 " + conflicts + " 格 / " + p.conflictingStampCount() + " 份（强制覆盖）"
                        : "冲突 " + conflicts + " 格 / " + p.conflictingStampCount() + " 份（整份跳过）"));
            } else {
                placementConflictLabel.setText(Component.literal(forcePlace
                        ? "冲突 " + conflicts + " 格（强制放置将覆盖）"
                        : "冲突 " + conflicts + " 格（非强制将跳过）"));
            }
        }
    }

    private void syncPipeRouteOptions(boolean force) {
        PipeRouteTool r = EditorTools.PIPE_ROUTE;
        int v = r.uiVersion();
        String paletteKey = ClientBlockPalette.selectedEntry().state().toString()
                + "|" + ClientBlockPalette.selectedEntry().compatTag();
        if (!force && v == shownPipeVersion && paletteKey.equals(shownPipePalette)) {
            return;
        }
        shownPipeVersion = v;
        shownPipePalette = paletteKey;

        String blockName = com.norman.openworldeditor.engine.world.compat.ModCompatRegistry
                .formatPaletteLabel(ClientBlockPalette.selected(), ClientBlockPalette.selectedEntry().compatTag())
                .getString();
        pipeMaterialLabel.setText(Component.literal("管线材质：" + blockName));

        if (r.isAirTargetMode()) {
            long dist = Math.round(r.airTargetDistance());
            pipeAirLabel.setText(Component.literal("吸附：浮空 (" + dist + " 格)"));
            pipeAirLabel.textStyle(style -> style.textColor(0xFF7CC8FF));
            pipeAirButton.setText(Component.literal("恢复吸附邻格/绿网 (X)"));
        } else {
            pipeAirLabel.setText(Component.literal("吸附：方块 6 邻格 / 绿网"));
            pipeAirLabel.textStyle(style -> style.textColor(AxiomTheme.TEXT_MUTED));
            pipeAirButton.setText(Component.literal("切换浮空选点 (X)"));
        }

        pipeBendButton.setText(Component.literal("拐向：" + r.bendOrder().displayName() + " (R)"));
        boolean forcePlace = r.isForcePlace();
        pipeForceButton.setText(Component.literal(forcePlace ? "强制覆盖：开" : "强制覆盖：关"));
        pipeForceButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(forcePlace ? 0xFF7D2E2E : AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(forcePlace ? 0xFF9E3A3A : AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));

        int nodes = r.nodeCount();
        int segLen = r.previewPlan() != null ? Math.max(0, r.previewPlan().cells().size() - 1) : 0;
        int conflicts = r.previewConflicts().size();
        if (nodes == 0) {
            pipeChainLabel.setText(Component.literal("当前链：未设起点（左键设首节点）"));
        } else {
            pipeChainLabel.setText(Component.literal("已设 " + nodes + " 节点 · 预览 " + segLen + " 格"
                    + (conflicts > 0 ? " · 冲突 " + conflicts + " 格" : "")));
        }
        pipeEndChainButton.setActive(r.hasActiveChain());
    }

    private void syncAirMode(boolean force) {
        boolean air = EditorTools.BOX_SELECT.isAirTargetMode();
        long dist = Math.round(EditorTools.BOX_SELECT.airTargetDistance());
        if (!force && air == shownAirMode && dist == shownAirDistance) {
            return;
        }
        shownAirMode = air;
        shownAirDistance = dist;
        if (air) {
            airModeLabel.setText(Component.literal("选点：浮空 (" + dist + " 格)"));
            airModeLabel.textStyle(style -> style.textColor(0xFF7CC8FF));
            airModeButton.setText(Component.literal("恢复贴合方块 (X)"));
        } else {
            airModeLabel.setText(Component.literal("选点：贴合方块"));
            airModeLabel.textStyle(style -> style.textColor(AxiomTheme.TEXT));
            airModeButton.setText(Component.literal("切换浮空选点 (X)"));
        }
    }

    private static void styleToolButton(Button button, boolean selected) {
        button.buttonStyle(style -> style
                .baseTexture(selected ? Sprites.RECT_LIGHT : AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(Sprites.RECT)
                .pressedTexture(Sprites.RECT_DARK));
    }
}
