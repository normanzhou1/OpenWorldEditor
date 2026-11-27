package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.ColorPattern;
import com.lowdragmc.lowdraglib2.gui.texture.Icons;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.styletemplate.Sprites;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;

/**
 * The left-hand tool strip.
 *
 * <p>First tool: camera move. It is selected permanently for now — it is the only tool — and clicking
 * it is a no-op; the tool concept exists so selection, build and other modes can join it without
 * touching the pane. Its interactions are the ones the free camera already had (right-drag orbit,
 * wheel dolly, WASD / Space / Shift translation) and are described by the tooltip.
 */
public class ToolBarView extends View {

    private static final int TOOL_SIZE = 32;

    public ToolBarView() {
        super("view.openworldeditor.tools");
        setFloatable(false);

        var root = new UIElement();
        root.layout(layout -> layout
                .widthPercent(100)
                .heightPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .alignItems(AlignItems.CENTER)
                .paddingAll(4)
                .gapAll(4));
        addChildren(root);

        root.addChildren(cameraMoveTool());
    }

    private static Button cameraMoveTool() {
        var tool = new Button();
        tool.noText();
        tool.addPreIcon(Icons.MOVE);
        tool.layout(layout -> layout.width(TOOL_SIZE).height(TOOL_SIZE).paddingAll(3));
        // Selected for now; the blue fill is what tells the player which tool is in hand.
        tool.buttonStyle(style -> style
                .baseTexture(ColorPattern.T_BLUE.rectTexture())
                .hoverTexture(ColorPattern.T_BLUE.rectTexture())
                .pressedTexture(Sprites.RECT_RD_DARK));
        tool.style(style -> style.tooltips(Component.translatable("tool.openworldeditor.camera_move")));
        return tool;
    }
}
