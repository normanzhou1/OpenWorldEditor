package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiRoot;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Top flat menu bar supporting multiple dropdown menu tabs with hover-switch when one is open.
 */
public class UiMenuBar extends UiBox {

    private final List<MenuTabButton> tabs = new ArrayList<>();
    private MenuTabButton openTab;

    public UiMenuBar() {
        setWidthPercent(100);
        setHeight(16);
        setDirection(UiDirection.ROW);
        setCrossAlign(UiAlign.CENTER);
        setPadding(UiInsets.symmetric(0.0f, 4.0f));
        setGap(2.0f);
        setBackgroundColor(AxiomPalette.BG_TOP);
    }

    public void addMenu(String title, Consumer<UiPopupMenu> builder) {
        MenuTabButton tab = new MenuTabButton(title, builder);
        tabs.add(tab);
        add(tab);
    }

    private void openMenuFor(MenuTabButton tab, UiCanvas canvas) {
        UiRoot root = findRoot();
        if (root == null) {
            return;
        }
        if (openTab == tab && root.activePopup() != null) {
            root.dismissPopup();
            openTab = null;
            return;
        }
        UiPopupMenu menu = new UiPopupMenu();
        tab.builder.accept(menu);
        if (canvas != null) {
            menu.build(canvas);
        }
        UiRect tb = tab.bounds();
        menu.setAbsolutePos(tb.x(), tb.bottom());
        openTab = tab;
        root.showPopup(menu, () -> {
            if (openTab == tab) {
                openTab = null;
            }
        });
    }

    private final class MenuTabButton extends UiButton {
        private final Consumer<UiPopupMenu> builder;
        private UiCanvas lastCanvas;

        private MenuTabButton(String title, Consumer<UiPopupMenu> builder) {
            super(title, null);
            this.builder = builder;
            setHeight(14);
            setTextScale(AxiomPalette.SCALE_BODY);
            setColors(AxiomPalette.BG_TOP, AxiomPalette.HEADER, AxiomPalette.HEADER);
        }

        @Override
        public void measure(UiCanvas canvas, float availW, float availH) {
            this.lastCanvas = canvas;
            float w = canvas.measureTextWidthScaled(text(), AxiomPalette.SCALE_BODY) + 12.0f;
            setMeasuredSize(w, 14.0f);
            setWidth(w);
        }

        @Override
        protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
            this.lastCanvas = canvas;
            if (openTab == this) {
                setColors(AxiomPalette.HEADER, AxiomPalette.HEADER, AxiomPalette.HEADER);
            } else {
                setColors(AxiomPalette.BG_TOP, AxiomPalette.HEADER, AxiomPalette.HEADER);
            }
            super.renderSelf(canvas, mouseX, mouseY, partialTick);
        }

        @Override
        public boolean onMouseDown(UiMouseEvent event) {
            if (event.button() == UiKeyCodes.MOUSE_LEFT) {
                openMenuFor(this, lastCanvas);
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(UiMouseEvent event) {
            return false;
        }

        @Override
        public void onMouseMove(float mouseX, float mouseY) {
            if (openTab != null && openTab != this && bounds().contains(mouseX, mouseY)) {
                openMenuFor(this, lastCanvas);
            }
        }
    }
}
