package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiKeyEvent;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiRoot;

/**
 * Centered modal dialog with dimmed backdrop, title bar, close button, and Esc/outside-click handling.
 */
public class UiModalDialog extends UiBox {

    private final UiBox card;
    private final UiLabel titleLabel;
    private final UiBox contentBox;
    private boolean closeOnClickOutside = true;
    private boolean closeOnEsc = true;

    public UiModalDialog(String title, float cardWidth) {
        setWidthPercent(100);
        setHeightPercent(100);
        setDirection(UiDirection.COLUMN);
        setMainAlign(UiAlign.CENTER);
        setCrossAlign(UiAlign.CENTER);
        setBackgroundColor(0x88000000);

        card = new UiBox() {
            @Override
            public boolean onMouseDown(UiMouseEvent event) {
                return true; // prevent click-outside close when clicking inside card
            }
        };
        card.setWidth(cardWidth);
        card.setDirection(UiDirection.COLUMN);
        card.setPadding(UiInsets.all(1.0f));
        card.setBackgroundColor(AxiomPalette.BORDER);

        titleLabel = new UiLabel(title, AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
        titleLabel.setWidthFlex(1.0f);
        titleLabel.setHeightPercent(100);

        UiButton closeBtn = new UiButton("×", this::close);
        closeBtn.setWidth(14.0f);
        closeBtn.setHeight(12.0f);
        closeBtn.setColors(AxiomPalette.HEADER, AxiomPalette.DANGER, AxiomPalette.DANGER_PRESSED);

        UiBox header = UiBox.row().align(UiAlign.CENTER).pad(0.0f, 5.0f).gap(4.0f).bg(AxiomPalette.HEADER);
        header.setWidthPercent(100);
        header.setHeight(16.0f);
        header.addAll(titleLabel, closeBtn);

        contentBox = UiBox.column().pad(6.0f).gap(4.0f).bg(AxiomPalette.PANEL);
        contentBox.setWidthPercent(100);

        card.addAll(header, contentBox);
        add(card);
    }

    public UiBox content() {
        return contentBox;
    }

    public UiBox card() {
        return card;
    }

    public UiModalDialog setCloseOnClickOutside(boolean closeOnClickOutside) {
        this.closeOnClickOutside = closeOnClickOutside;
        return this;
    }

    public UiModalDialog setCloseOnEsc(boolean closeOnEsc) {
        this.closeOnEsc = closeOnEsc;
        return this;
    }

    public void show(UiRoot root) {
        if (root != null) {
            root.showModal(this);
        }
    }

    public void close() {
        UiRoot root = findRoot();
        if (root != null) {
            root.closeModal();
        }
    }

    @Override
    protected void layoutChildren(UiCanvas canvas) {
        UiRect b = bounds();
        card.measure(canvas, b.width() - 24.0f, b.height() - 24.0f);
        float cw = Math.min(card.measuredWidth(), Math.max(120.0f, b.width() - 24.0f));
        float ch = Math.min(card.measuredHeight(), Math.max(80.0f, b.height() - 24.0f));
        float cx = b.x() + (b.width() - cw) * 0.5f;
        float cy = b.y() + (b.height() - ch) * 0.5f;
        card.layout(canvas, cx, cy, cw, ch);
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (closeOnClickOutside && !card.bounds().contains(event.x(), event.y())) {
            close();
        }
        return true;
    }

    @Override
    public boolean onKeyPressed(UiKeyEvent event) {
        if (closeOnEsc && event.keyCode() == UiKeyCodes.KEY_ESCAPE) {
            close();
            return true;
        }
        return true;
    }
}
