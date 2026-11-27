package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;

/**
 * Axiom-style left tool pane: a "tool panel" section holding the tool grid, and a "tool options"
 * section below it describing the tool currently in hand.
 *
 * <p>The grid is laid out like Axiom's: small square beveled buttons on a dark background. Only the
 * camera-move tool exists yet; the remaining cells are empty slots, so the pane reads as a tool grid
 * without pretending unimplemented tools are clickable.
 */
public class ToolBarView extends View {

    private static final int CELL_SIZE = 24;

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
        root.addChildren(new PanelSection(Component.literal("工具选项"), toolOptions()));
    }

    private static UIElement toolGrid() {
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
                rowElement.addChildren(row == 0 && column == 0 ? cameraTool() : emptyCell());
            }
            grid.addChildren(rowElement);
        }
        return grid;
    }

    private static Button cameraTool() {
        var tool = new Button();
        tool.noText();
        tool.addPreIcon(Icons.MOVE);
        tool.layout(layout -> layout.width(CELL_SIZE).height(CELL_SIZE).paddingAll(2));
        // Selected state uses the lighter bevel; the grid itself stays flat so the icon is the focus.
        tool.buttonStyle(style -> style
                .baseTexture(com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites.RECT_LIGHT)
                .hoverTexture(com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites.RECT)
                .pressedTexture(com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites.RECT_DARK));
        tool.style(style -> style.tooltips(Component.literal("相机移动（当前工具）")));
        return tool;
    }

    private static UIElement emptyCell() {
        var cell = new UIElement();
        cell.layout(layout -> layout.width(CELL_SIZE).height(CELL_SIZE));
        cell.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.CELL)));
        return cell;
    }

    private static UIElement toolOptions() {
        var content = new UIElement();
        content.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(2));

        var name = AxiomTheme.label(Component.literal("相机移动"), AxiomTheme.TEXT, 9.0f);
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

    private static Label hint(String text) {
        var label = AxiomTheme.label(Component.literal(text), AxiomTheme.TEXT_MUTED, 8.0f);
        label.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        label.layout(layout -> layout.widthPercent(100));
        return label;
    }
}
