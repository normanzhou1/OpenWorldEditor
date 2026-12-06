package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiRoot;

import java.util.ArrayList;
import java.util.List;

/**
 * Dropdown menu popup rendered as an overlay above workspace & floating windows.
 */
public class UiPopupMenu extends UiNode {

    public record Entry(String label, boolean enabled, boolean separator, Runnable action) {
        public static Entry item(String label, Runnable action) {
            return new Entry(label, true, false, action);
        }

        public static Entry disabled(String label) {
            return new Entry(label, false, false, null);
        }

        public static Entry sep() {
            return new Entry("", false, true, null);
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    public UiPopupMenu() {
        setDirection(UiDirection.COLUMN);
        setPadding(UiInsets.all(2.0f));
        setGap(1.0f);
        setBackgroundColor(AxiomPalette.PANEL);
        setBorderColor(AxiomPalette.BORDER);
    }

    public UiPopupMenu addItem(String label, Runnable action) {
        entries.add(Entry.item(label, action));
        return this;
    }

    public UiPopupMenu addDisabled(String label) {
        entries.add(Entry.disabled(label));
        return this;
    }

    public UiPopupMenu addSeparator() {
        entries.add(Entry.sep());
        return this;
    }

    public void build(UiCanvas canvas) {
        clearChildren();
        float maxW = 120.0f;
        for (Entry entry : entries) {
            if (!entry.separator()) {
                maxW = Math.max(maxW, canvas.measureTextWidthScaled(entry.label(), AxiomPalette.SCALE_BODY) + 18.0f);
            }
        }
        setWidth(maxW);
        for (Entry entry : entries) {
            if (entry.separator()) {
                UiNode line = new UiNode() {
                    @Override
                    protected void renderSelf(UiCanvas c, float mx, float my, float pt) {
                        UiRect b = bounds();
                        c.fillRect(b.x() + 4.0f, b.y() + 1.0f, b.right() - 4.0f, b.y() + 2.0f, AxiomPalette.BORDER);
                    }
                };
                line.setWidthPercent(100);
                line.setHeight(3.0f);
                line.setHitTestable(false);
                add(line);
                continue;
            }
            UiButton itemBtn = new UiButton(entry.label(), () -> {
                UiRoot root = findRoot();
                if (root != null) {
                    root.dismissPopup();
                }
                if (entry.action() != null) {
                    entry.action().run();
                }
            });
            itemBtn.setWidthPercent(100);
            itemBtn.setHeight(15.0f);
            itemBtn.setEnabled(entry.enabled());
            itemBtn.setTextColor(entry.enabled() ? AxiomPalette.TEXT : AxiomPalette.TEXT_MUTED);
            itemBtn.setColors(AxiomPalette.PANEL, AxiomPalette.ACCENT, AxiomPalette.ACCENT);
            add(itemBtn);
        }
    }
}
