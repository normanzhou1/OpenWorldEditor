package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import com.norman.client.tool.EditorTool;
import com.norman.client.tool.EditorTools;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;

/**
 * Axiom-style left tool pane: a 4x4 tool grid on top and a live tool-options section below.
 */
public class ToolBarView extends View {

    private static final int CELL_SIZE = 24;

    private final Button cameraButton = toolButton(Icons.MOVE, "相机移动 (1)", EditorTools.CAMERA_MOVE);
    private final Button boxSelectButton = toolButton(Icons.GRID, "盒选工具 (2)", EditorTools.BOX_SELECT);
    private final Label airModeLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 8.0f);
    private final Button airModeButton = new Button();
    private final UIElement cameraOptions = buildCameraOptions();
    private final UIElement boxSelectOptions = buildBoxSelectOptions();

    private EditorTool shownTool;
    private boolean shownAirMode;
    private long shownAirDistance = -1L;

    public ToolBarView() {
        super("view.openworldeditor.tools");
        setFloatable(false);
        style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        var root = new UIElement();
        root.layout(layout -> layout
                .widthPercent(100)
                .heightPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .paddingAll(2)
                .gapAll(2));
        addChildren(root);

        root.addChildren(new PanelSection(Component.literal("工具面板"), toolGrid()));
        root.addChildren(new PanelSection(Component.literal("工具选项"), toolOptionsContainer()));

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
        container.addChildren(cameraOptions, boxSelectOptions);
        return container;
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

        content.addChildren(name,
                airModeLabel,
                airModeButton,
                hint("左键点击：定角点 1 / 2（第3次重选）"),
                hint("拖动红/绿/蓝角箭头：单轴微调"),
                hint("点击对角白块：切换微调角"),
                hint("Enter 键：固定 / 解锁选区"),
                hint("Del / Backspace：取消选区"),
                hint("Ctrl+滚轮：浮空选点并调距（Shift加速）"),
                hint("X 键：恢复贴合方块"),
                hint("中键视角 / 右键旋转 / 滚轮缩放"));
        return content;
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
            cameraOptions.setDisplay(active == EditorTools.CAMERA_MOVE);
            boxSelectOptions.setDisplay(active == EditorTools.BOX_SELECT);
        }
        if (active == EditorTools.BOX_SELECT) {
            syncAirMode(force);
        }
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
