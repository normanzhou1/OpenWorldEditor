package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;

/**
 * One collapsible panel section, the way Axiom's side bars are built: a 14 px header strip with a
 * triangle, a title, and a darker body below. Clicking the header collapses or expands the body.
 *
 * <p>The whole thing is flat: a 1 px lighter ring from the border fill, header colour, panel colour.
 * No LDLib2 tab header is involved — each pane's tab header is hidden and this is the pane's chrome.
 */
public class PanelSection extends UIElement {

    private final UIElement body;
    private final Label arrow;

    private boolean expanded = true;

    public PanelSection(Component title, UIElement content) {
        getLayout().widthPercent(100);
        getLayout().flexDirection(FlexDirection.COLUMN);
        getLayout().paddingAll(1);
        style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.BORDER)));

        arrow = AxiomTheme.label(Component.literal("▼"), AxiomTheme.TEXT_MUTED, 8.0f);
        arrow.layout(layout -> layout.width(9).heightPercent(100));
        arrow.textStyle(style -> style
                .textAlignVertical(Vertical.CENTER)
                .textAlignHorizontal(Horizontal.CENTER));

        var titleLabel = AxiomTheme.title(title);

        var header = new UIElement();
        header.layout(layout -> layout
                .widthPercent(100)
                .height(14)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(3)
                .gapAll(2));
        header.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.HEADER)));
        header.addChildren(arrow, titleLabel);
        header.addEventListener(UIEvents.MOUSE_DOWN, this::onHeaderClick);

        content.layout(layout -> layout.widthPercent(100));
        body = AxiomTheme.body();
        body.addChildren(content);

        addChildren(header, body);
    }

    private void onHeaderClick(UIEvent event) {
        if (event.button != 0) {
            return;
        }
        expanded = !expanded;
        body.setDisplay(expanded);
        arrow.setText(Component.literal(expanded ? "▼" : "▶"));
        event.stopPropagation();
    }
}
