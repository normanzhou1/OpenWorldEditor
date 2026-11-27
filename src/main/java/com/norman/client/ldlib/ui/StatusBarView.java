package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;

/**
 * Axiom-style bottom status bar: control hints on the left, live editor state on the right.
 *
 * <p>Only controls that actually exist are listed, so the bar stays honest while still giving the
 * editor its full-width footer.
 */
public class StatusBarView extends View {

    private final Label left = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 8.0f);
    private final Label right = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 8.0f);

    private int ticks;

    public StatusBarView() {
        super("view.openworldeditor.status");
        setFloatable(false);
        style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        var root = new UIElement();
        root.layout(layout -> layout
                .widthPercent(100)
                .heightPercent(100)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(6)
                .gapAll(6));
        addChildren(root);

        left.layout(layout -> layout.widthPercent(78));
        left.textStyle(style -> style.textWrap(com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap.HIDE));
        right.layout(layout -> layout.widthPercent(22));
        right.textStyle(style -> style
                .textShadow(false)
                .textAlignHorizontal(com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal.RIGHT));
        root.addChildren(left, right);

        refresh();
        addEventListener(UIEvents.TICK, event -> {
            if (++ticks % 10 == 0) {
                refresh();
            }
        });
    }

    private void refresh() {
        left.setText(Component.literal(
                "右键 - 旋转视角    ·    滚轮 - 缩放    ·    WASD / 空格 / Shift - 移动    ·    右 Shift - 关闭"));
        var mode = EditorCameraController.viewMode();
        right.setText(Component.literal("视角：" + Component.translatable(mode.translationKey()).getString()
                + "    ·    速度 " + String.format("%.2f", EditorViewport.camera().speed())));
    }
}
