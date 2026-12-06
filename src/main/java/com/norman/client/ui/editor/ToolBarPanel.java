package com.norman.client.ui.editor;

import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTool;
import com.norman.client.tool.EditorTools;
import com.norman.client.tool.FoundationTool;
import com.norman.client.tool.PipeRouteTool;
import com.norman.client.tool.PlacementTool;
import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiButton;
import com.norman.client.ui.widget.UiLabel;
import com.norman.client.ui.widget.UiScrollView;
import com.norman.client.ui.widget.UiSection;
import com.norman.client.ui.widget.UiTextInput;
import com.norman.client.ui.widget.UiToolIcons;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionGizmoMath;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.function.BiConsumer;

/**
 * Left tool pane: 4x4 tool grid on top and scrollable live tool-options section below.
 */
public class ToolBarPanel extends UiBox {

    private static final float CELL_SIZE = 24.0f;
    private static final int EMERALD_BASE = 0xFF1F6E4A;
    private static final int EMERALD_HOVER = 0xFF288D5F;
    private static final int EMERALD_PRESSED = 0xFF165236;

    private final UiButton cameraButton = toolButton(UiToolIcons::drawCameraMove, "相机移动 (1)", EditorTools.CAMERA_MOVE);
    private final UiButton boxSelectButton = toolButton(UiToolIcons::drawBoxSelect, "盒选工具 (2)", EditorTools.BOX_SELECT);
    private final UiButton foundationButton = toolButton(UiToolIcons::drawFoundation, "基准地基工具 (3)", EditorTools.FOUNDATION);
    private final UiButton placementButton = toolButton(UiToolIcons::drawPlacement, "放置工具 (4)", EditorTools.PLACEMENT);
    private final UiButton pipeRouteButton = toolButton(UiToolIcons::drawPipeRoute, "铺线工具 (5)", EditorTools.PIPE_ROUTE);
    private final UiButton inspectSelectButton = toolButton(UiToolIcons::drawInspectSelect, "单方块/机器选择 (6)", EditorTools.INSPECT_SELECT);
    private final UiButton frustumSelectButton = toolButton(UiToolIcons::drawFrustumSelect, "框选工具 (7)", EditorTools.FRUSTUM_SELECT);
    private final UiButton magicSelectButton = toolButton(UiToolIcons::drawMagicSelect, "魔法选择 (8)", EditorTools.MAGIC_SELECT);

    private final UiLabel airModeLabel = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_BODY).setWrap(true);
    private final UiButton airModeButton = smallActionButton("切换浮空选点 (X)");
    private final UiBox selectionCoordsBox = optionsColumn();
    private final UiTextInput selCenterX = new UiTextInput();
    private final UiTextInput selCenterY = new UiTextInput();
    private final UiTextInput selCenterZ = new UiTextInput();
    private final UiTextInput selSizeX = new UiTextInput();
    private final UiTextInput selSizeY = new UiTextInput();
    private final UiTextInput selSizeZ = new UiTextInput();

    private final UiTextInput datumYField = new UiTextInput();
    private final UiButton pickDatumButton = smallActionButton("吸取基准高度");
    private final UiButton clearAboveButton = smallActionButton("清上方：开");
    private final UiButton clearHeightButton = smallActionButton("高 32");
    private final UiButton fillBelowButton = smallActionButton("填下方：开");
    private final UiButton fillDepthButton = smallActionButton("深 16");
    private final UiButton protectStructuresButton = smallActionButton("保护建筑：开");
    private final UiButton gridVisibleButton = smallActionButton("基准平面显示：关");
    private final UiLabel materialLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
    private final UiButton executeVisibleButton = new UiButton("一键平整视野绿网", null);
    private final UiButton executeSelectionButton = smallActionButton("平整当前选区");

    private final UiLabel placementCarrierLabel = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_BODY).setWrap(true);
    private final UiLabel placementAirLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiButton placementImportButton = smallActionButton("导入蓝图");
    private final UiButton placementClipboardButton = smallActionButton("载入剪贴板");
    private final UiButton placementSwitchBlockButton = smallActionButton("切回单方块模式");
    private final UiBox placementBlueprintControls = optionsColumn();
    private final UiTextInput placementSpacingField = new UiTextInput();
    private final UiButton placementProtectAirButton = smallActionButton("保护蓝图内空气：关");
    private final UiButton placementSmartCopyButton = smallActionButton("智能防刷物：关");
    private final UiButton placementAirButton = smallActionButton("切换浮空选点 (X)");
    private final UiButton placementForceButton = smallActionButton("强制放置：关");
    private final UiLabel placementConflictLabel = new UiLabel("", 0xFFFF6E6E, AxiomPalette.SCALE_SMALL).setWrap(true);

    private final UiLabel pipeMaterialLabel = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_BODY).setWrap(true);
    private final UiLabel pipeAirLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiButton pipeAirButton = smallActionButton("切换浮空选点 (X)");
    private final UiButton pipeBendButton = smallActionButton("拐向：先X后Z再Y (R)");
    private final UiButton pipeSwapFirstButton = smallActionButton("交换第一优先 (G)");
    private final UiButton pipeSwapSecondButton = smallActionButton("交换第二优先 (Ctrl+G)");
    private final UiButton pipeForceButton = smallActionButton("强制覆盖：关");
    private final UiButton pipeEndChainButton = smallActionButton("结束当前管线 (Esc)");
    private final UiLabel pipeChainLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL).setWrap(true);

    private final UiBox cameraOptions;
    private final UiBox boxSelectOptions;
    private final UiBox foundationOptions;
    private final UiBox placementOptions;
    private final UiBox pipeRouteOptions;
    private final UiBox inspectSelectOptions;
    private final UiBox frustumSelectOptions;
    private final UiBox magicSelectOptions;
    private final UiButton frustumGridToggleBtn = smallActionButton("开启基准平面");
    private final UiLabel frustumGridStatusLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL).setWrap(true);
    private final UiButton magicDiagonalsBtn = smallActionButton("对角相邻：关 (6邻接)");
    private final UiButton magicRadiusBtn = smallActionButton("范围半径：32 格");
    private final UiButton magicLimitBtn = smallActionButton("最大格数：4096");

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

    public ToolBarPanel() {
        setWidthPercent(100);
        setHeightPercent(100);
        setBackgroundColor(AxiomPalette.PANEL_DARK);
        setBorderColor(AxiomPalette.BORDER);

        this.cameraOptions = buildCameraOptions();
        this.boxSelectOptions = buildBoxSelectOptions();
        this.foundationOptions = buildFoundationOptions();
        this.placementOptions = buildPlacementOptions();
        this.pipeRouteOptions = buildPipeRouteOptions();
        this.inspectSelectOptions = buildInspectSelectOptions();
        this.frustumSelectOptions = buildFrustumSelectOptions();
        this.magicSelectOptions = buildMagicSelectOptions();

        UiScrollView scroller = new UiScrollView();
        scroller.setWidthPercent(100);
        scroller.setHeightPercent(100);
        scroller.content().setGap(2.0f);
        scroller.content().addAll(
                new UiSection("工具面板", toolGrid()),
                new UiSection("工具选项", toolOptionsContainer()));
        add(scroller);

        syncActiveTool(true);
    }

    @Override
    public void onTick() {
        syncActiveTool(false);
    }

    private UiBox toolGrid() {
        UiBox grid = UiBox.column().gap(2.0f);
        grid.setWidthPercent(100);
        for (int row = 0; row < 4; row++) {
            UiBox rowBox = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
            rowBox.setWidthPercent(100);
            rowBox.setHeight(CELL_SIZE);
            for (int col = 0; col < 4; col++) {
                if (row == 0 && col == 0) {
                    rowBox.add(cameraButton);
                } else if (row == 0 && col == 1) {
                    rowBox.add(boxSelectButton);
                } else if (row == 0 && col == 2) {
                    rowBox.add(foundationButton);
                } else if (row == 0 && col == 3) {
                    rowBox.add(placementButton);
                } else if (row == 1 && col == 0) {
                    rowBox.add(pipeRouteButton);
                } else if (row == 1 && col == 1) {
                    rowBox.add(inspectSelectButton);
                } else if (row == 1 && col == 2) {
                    rowBox.add(frustumSelectButton);
                } else if (row == 1 && col == 3) {
                    rowBox.add(magicSelectButton);
                } else {
                    rowBox.add(emptyCell());
                }
            }
            grid.add(rowBox);
        }
        return grid;
    }

    private UiButton toolButton(BiConsumer<UiCanvas, UiRect> painter, String tooltip, EditorTool tool) {
        UiButton btn = new UiButton();
        btn.setWidth(CELL_SIZE);
        btn.setHeight(CELL_SIZE);
        btn.setCustomPainter(painter);
        btn.setTooltip(tooltip);
        btn.setOnClick(() -> {
            EditorTools.select(tool);
            syncActiveTool(true);
        });
        return btn;
    }

    private static UiBox emptyCell() {
        UiBox cell = UiBox.column().bg(AxiomPalette.CELL);
        cell.setWidth(CELL_SIZE);
        cell.setHeight(CELL_SIZE);
        return cell;
    }

    private UiBox toolOptionsContainer() {
        UiBox container = UiBox.column();
        container.setWidthPercent(100);
        container.addAll(cameraOptions, boxSelectOptions, foundationOptions, placementOptions,
                pipeRouteOptions, inspectSelectOptions, frustumSelectOptions, magicSelectOptions);
        return container;
    }

    private UiBox buildFrustumSelectOptions() {
        UiBox content = optionsColumn();
        UiLabel name = new UiLabel("框选工具 (7)", 0xFF7CC8FF, AxiomPalette.SCALE_BODY);
        name.setWidthPercent(100);
        frustumGridStatusLabel.setWidthPercent(100);
        frustumGridToggleBtn.setOnClick(() -> {
            EditorTools.FOUNDATION.toggleGridVisible(Minecraft.getInstance());
            syncFrustumOptions();
        });
        content.addAll(
                name,
                frustumGridStatusLabel,
                frustumGridToggleBtn,
                hint("左键拖动：在视口拉出 2D 框，沿视角生成 3D 视锥并截止在基准平面"),
                hint("穿墙选中视锥内的机器 / 方块实体 / 管道 / 电线（自动识别多方块整机）"),
                hint("自动忽略空气、地基与普通建筑方块"),
                hint("Shift+拖动：加选 · Alt+拖动：减选 · Esc：取消选区"));
        return content;
    }

    private UiBox buildMagicSelectOptions() {
        UiBox content = optionsColumn();
        UiLabel name = new UiLabel("魔法选择 (8)", 0xFF7CC8FF, AxiomPalette.SCALE_BODY);
        name.setWidthPercent(100);
        magicDiagonalsBtn.setOnClick(() -> {
            EditorTools.MAGIC_SELECT.toggleIncludeDiagonals();
            syncMagicOptions();
        });
        magicRadiusBtn.setOnClick(() -> {
            EditorTools.MAGIC_SELECT.cycleRadius();
            syncMagicOptions();
        });
        magicLimitBtn.setOnClick(() -> {
            EditorTools.MAGIC_SELECT.cycleMaxBlocks();
            syncMagicOptions();
        });
        content.addAll(
                name,
                magicDiagonalsBtn,
                magicRadiusBtn,
                magicLimitBtn,
                hint("左键点击：选中互相相邻的同种方块（自动忽略空气）"),
                hint("支持开关控制是否将对角线也视为相邻（6邻接 / 26邻接）"),
                hint("受水平/垂直范围半径与最大格数限制，防止大范围地形误选"),
                hint("Shift+点击：加选 · Alt+点击：减选 · Esc：取消选区"));
        return content;
    }

    private static UiBox buildInspectSelectOptions() {
        UiBox content = optionsColumn();
        UiLabel name = new UiLabel("单方块 / 机器选择 (6)", 0xFFFFFFFF, AxiomPalette.SCALE_BODY);
        name.setWidthPercent(100);

        UiButton modeBtn = smallActionButton(
                EditorTools.INSPECT_SELECT.isDirectEmbeddedGuiMode()
                        ? "左键：直接弹操作浮窗 (方案A)"
                        : "左键：先弹遥测小窗 (方案B)");
        modeBtn.setOnClick(() -> {
            EditorTools.INSPECT_SELECT.toggleDirectEmbeddedGuiMode();
            modeBtn.setText(EditorTools.INSPECT_SELECT.isDirectEmbeddedGuiMode()
                    ? "左键：直接弹操作浮窗 (方案A)"
                    : "左键：先弹遥测小窗 (方案B)");
        });
        content.addAll(
                name,
                modeBtn,
                hint("左键点击：视口内直接打开机器悬浮操作窗（窗口外可继续旋转/缩放/飞行）"),
                hint("Alt + 左键：自动识别单方块或整台多方块机器并框选为当前选区"),
                hint("框选后可直接 Ctrl+C / Ctrl+X / Ctrl+M / R / F 复制、移动或旋转"));
        return content;
    }

    private static UiBox buildCameraOptions() {
        UiBox content = optionsColumn();
        UiLabel name = new UiLabel("相机移动 (1)", AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
        name.setWidthPercent(100);
        content.addAll(name,
                hint("左键拖动：平移画布"),
                hint("中键拖动：自由视角"),
                hint("右键拖动：旋转"),
                hint("滚轮：缩放"),
                hint("WASD / 空格 / Shift：移动"),
                hint("右 Shift：关闭编辑器"));
        return content;
    }

    private UiBox buildBoxSelectOptions() {
        UiBox content = optionsColumn();
        UiLabel name = new UiLabel("盒选工具 (2)", AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
        name.setWidthPercent(100);

        airModeLabel.setWidthPercent(100);
        airModeButton.setOnClick(() -> {
            EditorTools.BOX_SELECT.toggleAirTargetMode();
            syncAirMode(true);
        });

        configureCoordFields();

        content.addAll(name,
                airModeLabel,
                airModeButton,
                selectionCoordsBox,
                hint("左键点击：定角点 1 / 2"),
                hint("选区存在时左键拖动：平移视角"),
                hint("直接拖动任意 8 角白块或三色箭头调整大小"),
                hint("点击选区中心点：拖动粗移 / 箭头平移 / 绿环旋转"),
                hint("选区中心模式：R 旋转框 · F / Shift+F 镜像建筑"),
                hint("Enter 键：固定 / 解锁选区"),
                hint("Esc 取消选区 · Del 清空选区方块"),
                hint("Ctrl+滚轮：浮空选点并调距（Shift加速）"),
                hint("X 键：恢复贴合方块"),
                hint("中键视角 / 右键旋转 / 滚轮缩放"));
        return content;
    }

    private void configureCoordFields() {
        UiTextInput[] all = {selCenterX, selCenterY, selCenterZ, selSizeX, selSizeY, selSizeZ};
        for (UiTextInput field : all) {
            field.setWidthFlex(1.0f);
            field.setHeight(13.0f);
            field.setOnSubmit(ignored -> {
                commitSelectionFields();
                UiRoot root = findRoot();
                if (root != null) {
                    root.setFocusedNode(null);
                }
            });
            field.setOnFocusLost(this::commitSelectionFields);
        }

        UiLabel centerTitle = new UiLabel("中心坐标 (X / Y / Z)", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        centerTitle.setWidthPercent(100);
        UiBox centerRow = threeFieldRow(selCenterX, selCenterY, selCenterZ);

        UiLabel sizeTitle = new UiLabel("选区尺寸 (X / Y / Z)", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        sizeTitle.setWidthPercent(100);
        UiBox sizeRow = threeFieldRow(selSizeX, selSizeY, selSizeZ);

        UiButton applyBtn = smallActionButton("应用坐标与尺寸");
        applyBtn.setOnClick(this::commitSelectionFields);

        UiButton rotBtn = smallActionButton("旋转框体 90°");
        rotBtn.setOnClick(() -> EditorTools.BOX_SELECT.rotateSelectionBox90(Minecraft.getInstance()));
        UiButton moveBtn = smallActionButton("移动建筑 (Ctrl+M)");
        moveBtn.setOnClick(() -> ClientBlueprintPreview.requestMove(Minecraft.getInstance()));
        UiBox rotMoveRow = twoButtonsRow(rotBtn, moveBtn);

        UiButton mirrorXBtn = smallActionButton("X 镜像建筑");
        mirrorXBtn.setOnClick(() -> ClientBlueprintPreview.requestMoveWithTransform(
                Minecraft.getInstance(), ClientBlueprintPreview.PostCaptureAction.MIRROR_X));
        UiButton mirrorZBtn = smallActionButton("Z 镜像建筑");
        mirrorZBtn.setOnClick(() -> ClientBlueprintPreview.requestMoveWithTransform(
                Minecraft.getInstance(), ClientBlueprintPreview.PostCaptureAction.MIRROR_Z));
        UiBox mirrorRow = twoButtonsRow(mirrorXBtn, mirrorZBtn);

        selectionCoordsBox.addAll(
                centerTitle, centerRow,
                sizeTitle, sizeRow,
                applyBtn, rotMoveRow, mirrorRow);
    }

    private static UiBox threeFieldRow(UiTextInput a, UiTextInput b, UiTextInput c) {
        UiBox row = UiBox.row().gap(2.0f);
        row.setWidthPercent(100);
        row.setHeight(14.0f);
        row.addAll(a, b, c);
        return row;
    }

    private static UiBox twoButtonsRow(UiButton left, UiButton right) {
        UiBox row = UiBox.row().gap(2.0f);
        row.setWidthPercent(100);
        row.setHeight(14.0f);
        left.setWidthFlex(1.0f);
        left.setHeight(14.0f);
        right.setWidthFlex(1.0f);
        right.setHeight(14.0f);
        row.addAll(left, right);
        return row;
    }

    private void commitSelectionFields() {
        BlockBox current = EditorTools.BOX_SELECT.liveDisplayBox();
        if (current == null) {
            return;
        }
        try {
            int cx = Integer.parseInt(selCenterX.text().trim());
            int cy = Integer.parseInt(selCenterY.text().trim());
            int cz = Integer.parseInt(selCenterZ.text().trim());
            int sx = Integer.parseInt(selSizeX.text().trim());
            int sy = Integer.parseInt(selSizeY.text().trim());
            int sz = Integer.parseInt(selSizeZ.text().trim());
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

    private UiBox buildFoundationOptions() {
        UiBox content = optionsColumn();
        UiLabel name = new UiLabel("基准地基工具 (3)", 0xFF5CFFAE, AxiomPalette.SCALE_BODY);
        name.setWidthPercent(100);

        UiBox yRow = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
        yRow.setWidthPercent(100);
        yRow.setHeight(15.0f);
        UiLabel yCaption = new UiLabel("Y", 0xFF7CFFB2, AxiomPalette.SCALE_BODY);
        yCaption.setWidth(10.0f);
        UiButton minusBtn = smallActionButton("-1");
        minusBtn.setWidth(18.0f);
        minusBtn.setOnClick(() -> {
            EditorTools.FOUNDATION.nudgeDatumY(Minecraft.getInstance(), -1);
            syncFoundationOptions(true);
        });
        datumYField.setWidthFlex(1.0f);
        datumYField.setHeight(14.0f);
        datumYField.setOnChanged(text -> {
            try {
                int parsed = Integer.parseInt(text.trim());
                EditorTools.FOUNDATION.setDatumY(Minecraft.getInstance(), parsed);
            } catch (NumberFormatException ignored) {
            }
        });
        UiButton plusBtn = smallActionButton("+1");
        plusBtn.setWidth(18.0f);
        plusBtn.setOnClick(() -> {
            EditorTools.FOUNDATION.nudgeDatumY(Minecraft.getInstance(), 1);
            syncFoundationOptions(true);
        });
        yRow.addAll(yCaption, minusBtn, datumYField, plusBtn);

        pickDatumButton.setOnClick(() -> {
            EditorTools.FOUNDATION.togglePickingDatumY();
            syncFoundationOptions(true);
        });

        UiBox clearRow = UiBox.row().gap(2.0f);
        clearRow.setWidthPercent(100);
        clearRow.setHeight(14.0f);
        clearAboveButton.setWidthFlex(1.0f);
        clearAboveButton.setOnClick(() -> {
            EditorTools.FOUNDATION.toggleClearAbove();
            syncFoundationOptions(true);
        });
        clearHeightButton.setWidth(36.0f);
        clearHeightButton.setOnClick(() -> {
            EditorTools.FOUNDATION.cycleClearAboveHeight();
            syncFoundationOptions(true);
        });
        clearRow.addAll(clearAboveButton, clearHeightButton);

        UiBox fillRow = UiBox.row().gap(2.0f);
        fillRow.setWidthPercent(100);
        fillRow.setHeight(14.0f);
        fillBelowButton.setWidthFlex(1.0f);
        fillBelowButton.setOnClick(() -> {
            EditorTools.FOUNDATION.toggleFillBelow();
            syncFoundationOptions(true);
        });
        fillDepthButton.setWidth(36.0f);
        fillDepthButton.setOnClick(() -> {
            EditorTools.FOUNDATION.cycleFillBelowDepth();
            syncFoundationOptions(true);
        });
        fillRow.addAll(fillBelowButton, fillDepthButton);

        protectStructuresButton.setOnClick(() -> {
            EditorTools.FOUNDATION.toggleProtectStructures();
            syncFoundationOptions(true);
        });
        gridVisibleButton.setOnClick(() -> {
            EditorTools.FOUNDATION.toggleGridVisible(Minecraft.getInstance());
            syncFoundationOptions(true);
        });

        materialLabel.setWidthPercent(100);

        executeVisibleButton.setWidthPercent(100);
        executeVisibleButton.setHeight(16.0f);
        executeVisibleButton.setTextColor(0xFFFFFFFF);
        executeVisibleButton.setTextScale(AxiomPalette.SCALE_BODY);
        executeVisibleButton.setColors(EMERALD_BASE, EMERALD_HOVER, EMERALD_PRESSED);
        executeVisibleButton.setOnClick(() -> EditorTools.FOUNDATION.executePlanarizeVisibleGrid(Minecraft.getInstance()));

        executeSelectionButton.setOnClick(() -> EditorTools.FOUNDATION.executePlanarize(Minecraft.getInstance()));

        content.addAll(name,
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

    private UiBox buildPlacementOptions() {
        UiBox content = optionsColumn();
        UiLabel name = new UiLabel("放置工具 (4)", 0xFF7CC8FF, AxiomPalette.SCALE_BODY);
        name.setWidthPercent(100);

        placementCarrierLabel.setWidthPercent(100);
        placementAirLabel.setWidthPercent(100);
        placementConflictLabel.setWidthPercent(100);

        placementAirButton.setOnClick(() -> {
            EditorTools.PLACEMENT.toggleAirTargetMode();
            syncPlacementOptions(true);
        });
        placementForceButton.setOnClick(() -> {
            EditorTools.PLACEMENT.toggleForcePlace();
            syncPlacementOptions(true);
        });

        UiBox importRow = twoButtonsRow(placementImportButton, placementClipboardButton);
        placementImportButton.setOnClick(() -> BlueprintModal.showLoadDialog(
                findRoot(), () -> syncPlacementOptions(true)));
        placementClipboardButton.setOnClick(() -> {
            EditorTools.PLACEMENT.loadFromClipboard(Minecraft.getInstance());
            syncPlacementOptions(true);
        });
        placementSwitchBlockButton.setOnClick(() -> {
            EditorTools.PLACEMENT.switchToBlockMode();
            syncPlacementOptions(true);
        });

        UiBox spacingRow = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
        spacingRow.setWidthPercent(100);
        spacingRow.setHeight(15.0f);
        UiLabel spacingCaption = new UiLabel("密铺间距", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        spacingCaption.setWidth(36.0f);
        UiButton spMinus = smallActionButton("-1");
        spMinus.setWidth(18.0f);
        spMinus.setOnClick(() -> {
            EditorTools.PLACEMENT.setTilingSpacing(EditorTools.PLACEMENT.tilingSpacing() - 1);
            syncPlacementOptions(true);
        });
        placementSpacingField.setWidthFlex(1.0f);
        placementSpacingField.setHeight(14.0f);
        placementSpacingField.setOnSubmit(ignored -> {
            commitPlacementSpacingField();
            UiRoot root = findRoot();
            if (root != null) {
                root.setFocusedNode(null);
            }
        });
        placementSpacingField.setOnFocusLost(this::commitPlacementSpacingField);
        UiButton spPlus = smallActionButton("+1");
        spPlus.setWidth(18.0f);
        spPlus.setOnClick(() -> {
            EditorTools.PLACEMENT.setTilingSpacing(EditorTools.PLACEMENT.tilingSpacing() + 1);
            syncPlacementOptions(true);
        });
        spacingRow.addAll(spacingCaption, spMinus, placementSpacingField, spPlus);

        placementProtectAirButton.setOnClick(() -> {
            EditorTools.PLACEMENT.toggleProtectBlueprintAir();
            syncPlacementOptions(true);
        });
        placementSmartCopyButton.setOnClick(() -> {
            EditorTools.PLACEMENT.toggleSmartCopy();
            syncPlacementOptions(true);
        });

        placementBlueprintControls.addAll(
                placementSwitchBlockButton,
                spacingRow,
                placementProtectAirButton,
                placementSmartCopyButton);

        UiButton cwBtn = smallActionButton("旋转 90° (R)");
        cwBtn.setOnClick(EditorTools.PLACEMENT::rotateCw90);
        UiButton mxBtn = smallActionButton("X 镜像 (F)");
        mxBtn.setOnClick(EditorTools.PLACEMENT::mirrorX);
        UiBox rotRow = twoButtonsRow(cwBtn, mxBtn);

        UiButton ccwBtn = smallActionButton("逆时针 (Shift+R)");
        ccwBtn.setOnClick(EditorTools.PLACEMENT::rotateCcw90);
        UiButton mzBtn = smallActionButton("Z 镜像 (Shift+F)");
        mzBtn.setOnClick(EditorTools.PLACEMENT::mirrorZ);
        UiBox rotRow2 = twoButtonsRow(ccwBtn, mzBtn);

        content.addAll(name,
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
            int val = Integer.parseInt(placementSpacingField.text().trim());
            EditorTools.PLACEMENT.setTilingSpacing(val);
        } catch (NumberFormatException ignored) {
        }
        syncPlacementOptions(true);
    }

    private UiBox buildPipeRouteOptions() {
        UiBox content = optionsColumn();
        UiLabel name = new UiLabel("铺线工具 (5)", 0xFFFFFFFF, AxiomPalette.SCALE_BODY);
        name.setWidthPercent(100);

        pipeMaterialLabel.setWidthPercent(100);
        pipeAirLabel.setWidthPercent(100);
        pipeChainLabel.setWidthPercent(100);

        pipeAirButton.setOnClick(() -> {
            EditorTools.PIPE_ROUTE.toggleAirTargetMode();
            syncPipeRouteOptions(true);
        });
        pipeBendButton.setOnClick(() -> {
            EditorTools.PIPE_ROUTE.cycleBendOrder();
            syncPipeRouteOptions(true);
        });
        pipeSwapFirstButton.setOnClick(() -> {
            EditorTools.PIPE_ROUTE.swapFirstPriority();
            syncPipeRouteOptions(true);
        });
        pipeSwapSecondButton.setOnClick(() -> {
            EditorTools.PIPE_ROUTE.swapSecondPriority();
            syncPipeRouteOptions(true);
        });
        pipeForceButton.setOnClick(() -> {
            EditorTools.PIPE_ROUTE.toggleForcePlace();
            syncPipeRouteOptions(true);
        });
        pipeEndChainButton.setOnClick(() -> {
            EditorTools.PIPE_ROUTE.endChain();
            syncPipeRouteOptions(true);
        });

        content.addAll(name,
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
                hint("R 切换拐向 · G 交换第1/2优先 · Ctrl+G 交换第2/3优先 · Esc 结束当前管线"),
                hint("Ctrl+滚轮浮空 · X恢复吸附 · Q取色采样带流体管道"));
        return content;
    }

    private static UiButton smallActionButton(String initialText) {
        UiButton btn = new UiButton(initialText, null);
        btn.setWidthPercent(100);
        btn.setHeight(14.0f);
        btn.setTextScale(AxiomPalette.SCALE_SMALL);
        btn.setColors(AxiomPalette.CELL, AxiomPalette.HEADER, AxiomPalette.PANEL);
        return btn;
    }

    private static UiBox optionsColumn() {
        UiBox col = UiBox.column().gap(2.0f);
        col.setWidthPercent(100);
        return col;
    }

    private static UiLabel hint(String text) {
        UiLabel label = new UiLabel(text, AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        label.setWrap(true);
        label.setWidthPercent(100);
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
            styleToolButton(frustumSelectButton, active == EditorTools.FRUSTUM_SELECT);
            styleToolButton(magicSelectButton, active == EditorTools.MAGIC_SELECT);
            cameraOptions.setVisible(active == EditorTools.CAMERA_MOVE);
            boxSelectOptions.setVisible(active == EditorTools.BOX_SELECT);
            foundationOptions.setVisible(active == EditorTools.FOUNDATION);
            placementOptions.setVisible(active == EditorTools.PLACEMENT);
            pipeRouteOptions.setVisible(active == EditorTools.PIPE_ROUTE);
            inspectSelectOptions.setVisible(active == EditorTools.INSPECT_SELECT);
            frustumSelectOptions.setVisible(active == EditorTools.FRUSTUM_SELECT);
            magicSelectOptions.setVisible(active == EditorTools.MAGIC_SELECT);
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
        } else if (active == EditorTools.FRUSTUM_SELECT) {
            syncFrustumOptions();
        } else if (active == EditorTools.MAGIC_SELECT) {
            syncMagicOptions();
        }
    }

    private void syncFrustumOptions() {
        boolean gridOn = EditorTools.FOUNDATION.isGridVisible();
        frustumGridStatusLabel.setText(gridOn
                ? "基准平面：已开启 (Y=" + EditorTools.FOUNDATION.datumY() + ") · 可直接框选"
                : "基准平面：未开启（必须先开启基准平面才能截断视锥）");
        frustumGridStatusLabel.setColor(gridOn ? 0xFF5CFFAE : AxiomPalette.WARNING);
        frustumGridToggleBtn.setText(gridOn ? "关闭基准平面" : "开启基准平面");
        frustumGridToggleBtn.setColors(
                gridOn ? EMERALD_BASE : AxiomPalette.CELL,
                gridOn ? EMERALD_HOVER : AxiomPalette.HEADER,
                AxiomPalette.PANEL);
    }

    private void syncMagicOptions() {
        boolean diag = EditorTools.MAGIC_SELECT.includeDiagonals();
        magicDiagonalsBtn.setText(diag ? "对角相邻：开 (26邻接)" : "对角相邻：关 (6邻接)");
        magicDiagonalsBtn.setColors(
                diag ? EMERALD_BASE : AxiomPalette.CELL,
                diag ? EMERALD_HOVER : AxiomPalette.HEADER,
                AxiomPalette.PANEL);
        magicRadiusBtn.setText("范围半径：" + EditorTools.MAGIC_SELECT.maxHorizontalRadius() + " 格");
        magicLimitBtn.setText("最大格数：" + EditorTools.MAGIC_SELECT.maxBlocks());
    }

    private void syncSelectionCoords(boolean force) {
        BlockBox box = EditorTools.BOX_SELECT.liveDisplayBox();
        selectionCoordsBox.setVisible(box != null);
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
        pickDatumButton.setText(picking ? "请点击世界方块... (取消)" : "吸取基准高度 Y");
        pickDatumButton.setColors(
                picking ? EMERALD_BASE : AxiomPalette.CELL,
                picking ? EMERALD_HOVER : AxiomPalette.HEADER,
                AxiomPalette.PANEL);
        clearAboveButton.setText(clearAbove ? "清上方：开" : "清上方：关");
        clearHeightButton.setText("高" + clearH);
        fillBelowButton.setText(fillBelow ? "填下方：开" : "填下方：关");
        fillDepthButton.setText("深" + fillD);
        protectStructuresButton.setText(protect ? "保护建筑：开" : "保护建筑：关");
        gridVisibleButton.setText(gridVisible ? "基准平面显示：开" : "基准平面显示：关");
        gridVisibleButton.setColors(
                gridVisible ? EMERALD_BASE : AxiomPalette.CELL,
                gridVisible ? EMERALD_HOVER : AxiomPalette.HEADER,
                AxiomPalette.PANEL);
        materialLabel.setText("地基材质：" + matName);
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
        placementBlueprintControls.setVisible(isBlueprint);
        if (isBlueprint) {
            placementCarrierLabel.setText(String.format(
                    isMachineBlueprint ? "机器蓝图：%s · %d×%d×%d (%d 格) · %s" : "蓝图：%s · %d×%d×%d (%d 格) · %s",
                    p.blueprintName(),
                    p.currentSizeX(), p.currentSizeY(), p.currentSizeZ(),
                    p.blueprintBom().totalNonAirBlocks(),
                    p.transform().describe()));
            placementSwitchBlockButton.setVisible(!isMachineBlueprint);
            placementSmartCopyButton.setVisible(!isMachineBlueprint);
            if (!placementSpacingField.isFocused()) {
                placementSpacingField.setText(String.valueOf(p.tilingSpacing()));
            }
            boolean protectAir = p.isProtectBlueprintAir();
            placementProtectAirButton.setText(protectAir ? "保护蓝图内空气：开" : "保护蓝图内空气：关");
            placementProtectAirButton.setColors(
                    protectAir ? EMERALD_BASE : AxiomPalette.CELL,
                    protectAir ? EMERALD_HOVER : AxiomPalette.HEADER,
                    AxiomPalette.PANEL);
            if (!isMachineBlueprint) {
                placementSmartCopyButton.setText(p.isSmartCopy() ? "智能防刷物：开" : "智能防刷物：关");
            }
        } else {
            String blockName = ModCompatRegistry
                    .formatPaletteLabel(p.effectiveBlockState(), ClientBlockPalette.selectedEntry().compatTag())
                    .getString();
            placementCarrierLabel.setText("模式：单方块 · " + blockName);
        }

        if (p.isAirTargetMode()) {
            long dist = Math.round(p.airTargetDistance());
            placementAirLabel.setText("吸附：浮空 (" + dist + " 格)");
            placementAirLabel.setColor(0xFF7CC8FF);
            placementAirButton.setText(isBlueprint ? "恢复地形/绿网贴合 (X)" : "恢复吸附邻格/绿网 (X)");
        } else {
            placementAirLabel.setText(isBlueprint ? "吸附：地形贴合 / 绿网" : "吸附：方块 6 邻格 / 绿网");
            placementAirLabel.setColor(AxiomPalette.TEXT_MUTED);
            placementAirButton.setText("切换浮空选点 (X)");
        }

        boolean forcePlace = p.isForcePlace();
        placementForceButton.setText(forcePlace ? "强制放置：开" : "强制放置：关");
        placementForceButton.setColors(
                forcePlace ? 0xFF7D2E2E : AxiomPalette.CELL,
                forcePlace ? 0xFF9E3A3A : AxiomPalette.HEADER,
                AxiomPalette.PANEL);

        int conflicts = p.totalConflictCount();
        placementConflictLabel.setVisible(conflicts > 0);
        if (conflicts > 0) {
            if (isBlueprint) {
                placementConflictLabel.setText(forcePlace
                        ? "冲突 " + conflicts + " 格 / " + p.conflictingStampCount() + " 份（强制覆盖）"
                        : "冲突 " + conflicts + " 格 / " + p.conflictingStampCount() + " 份（整份跳过）");
            } else {
                placementConflictLabel.setText(forcePlace
                        ? "冲突 " + conflicts + " 格（强制放置将覆盖）"
                        : "冲突 " + conflicts + " 格（非强制将跳过）");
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

        String blockName = ModCompatRegistry
                .formatPaletteLabel(ClientBlockPalette.selected(), ClientBlockPalette.selectedEntry().compatTag())
                .getString();
        pipeMaterialLabel.setText("管线材质：" + blockName);

        if (r.isAirTargetMode()) {
            long dist = Math.round(r.airTargetDistance());
            pipeAirLabel.setText("吸附：浮空 (" + dist + " 格)");
            pipeAirLabel.setColor(0xFF7CC8FF);
            pipeAirButton.setText("恢复吸附邻格/绿网 (X)");
        } else {
            pipeAirLabel.setText("吸附：方块 6 邻格 / 绿网");
            pipeAirLabel.setColor(AxiomPalette.TEXT_MUTED);
            pipeAirButton.setText("切换浮空选点 (X)");
        }

        pipeBendButton.setText("拐向：" + r.bendOrder().displayName() + " (R)");
        boolean forcePlace = r.isForcePlace();
        pipeForceButton.setText(forcePlace ? "强制覆盖：开" : "强制覆盖：关");
        pipeForceButton.setColors(
                forcePlace ? 0xFF7D2E2E : AxiomPalette.CELL,
                forcePlace ? 0xFF9E3A3A : AxiomPalette.HEADER,
                AxiomPalette.PANEL);

        int nodes = r.nodeCount();
        int segLen = r.previewPlan() != null ? Math.max(0, r.previewPlan().cells().size() - 1) : 0;
        int conflicts = r.previewConflicts().size();
        if (nodes == 0) {
            pipeChainLabel.setText("当前链：未设起点（左键设首节点）");
        } else {
            pipeChainLabel.setText("已设 " + nodes + " 节点 · 预览 " + segLen + " 格"
                    + (conflicts > 0 ? " · 冲突 " + conflicts + " 格" : ""));
        }
        pipeEndChainButton.setEnabled(r.hasActiveChain());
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
            airModeLabel.setText("选点：浮空 (" + dist + " 格)");
            airModeLabel.setColor(0xFF7CC8FF);
            airModeButton.setText("恢复贴合方块 (X)");
        } else {
            airModeLabel.setText("选点：贴合方块");
            airModeLabel.setColor(AxiomPalette.TEXT);
            airModeButton.setText("切换浮空选点 (X)");
        }
    }

    private static void styleToolButton(UiButton button, boolean selected) {
        button.setColors(
                selected ? AxiomPalette.ACCENT : AxiomPalette.CELL,
                selected ? AxiomPalette.ACCENT_HOVER : AxiomPalette.HEADER,
                AxiomPalette.PANEL);
        button.setActiveBorderColor(selected ? 0xFFFFFFFF : AxiomPalette.BORDER);
    }
}
