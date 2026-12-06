package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;

/**
 * Collapsible Axiom-style panel section with 14px header bar, triangle indicator, and dark body.
 */
public class UiSection extends UiBox {

    private final UiLabel arrow;
    private final UiBox body;
    private boolean expanded = true;

    public UiSection(String title, UiNode content) {
        setWidthPercent(100);
        setDirection(UiDirection.COLUMN);
        setPadding(UiInsets.all(1.0f));
        setBackgroundColor(AxiomPalette.BORDER);

        arrow = new UiLabel("▼", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        arrow.setWidth(10);
        arrow.setHeightPercent(100);
        arrow.setHorizontalAlign(UiAlign.CENTER);

        UiLabel titleLabel = new UiLabel(title, AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
        titleLabel.setWidthFlex(1.0f);
        titleLabel.setHeightPercent(100);

        UiBox header = new UiBox() {
            @Override
            public boolean onMouseDown(UiMouseEvent event) {
                if (event.button() == UiKeyCodes.MOUSE_LEFT) {
                    setExpanded(!expanded);
                    return true;
                }
                return false;
            }
        };
        header.setWidthPercent(100);
        header.setHeight(14);
        header.setDirection(UiDirection.ROW);
        header.setCrossAlign(UiAlign.CENTER);
        header.setPadding(UiInsets.symmetric(0.0f, 3.0f));
        header.setGap(2.0f);
        header.setBackgroundColor(AxiomPalette.HEADER);
        header.addAll(arrow, titleLabel);

        body = UiBox.column().pad(4.0f).gap(2.0f).bg(AxiomPalette.PANEL);
        body.setWidthPercent(100);
        if (content != null) {
            content.setWidthPercent(100);
            body.add(content);
        }

        addAll(header, body);
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
        body.setVisible(expanded);
        arrow.setText(expanded ? "▼" : "▶");
    }

    public UiBox body() {
        return body;
    }
}
