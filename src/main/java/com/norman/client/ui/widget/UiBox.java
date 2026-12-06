package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiNode;

/**
 * Convenience container node with fluent layout helpers.
 */
public class UiBox extends UiNode {

    public static UiBox row() {
        UiBox box = new UiBox();
        box.setDirection(UiDirection.ROW);
        return box;
    }

    public static UiBox column() {
        UiBox box = new UiBox();
        box.setDirection(UiDirection.COLUMN);
        return box;
    }

    public UiBox gap(float gap) {
        setGap(gap);
        return this;
    }

    public UiBox pad(float all) {
        setPadding(UiInsets.all(all));
        return this;
    }

    public UiBox pad(float vertical, float horizontal) {
        setPadding(UiInsets.symmetric(vertical, horizontal));
        return this;
    }

    public UiBox align(UiAlign cross) {
        setCrossAlign(cross);
        return this;
    }

    public UiBox justify(UiAlign main) {
        setMainAlign(main);
        return this;
    }

    public UiBox bg(int color) {
        setBackgroundColor(color);
        return this;
    }

    public UiBox border(int color) {
        setBorderColor(color);
        return this;
    }
}
