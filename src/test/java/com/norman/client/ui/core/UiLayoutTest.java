package com.norman.client.ui.core;

import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiLabel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiLayoutTest {

    @Test
    void rowLayoutDistributesFixedPercentAndFlexChildren() {
        var canvas = new UiTestHarness.StubCanvas();
        UiBox row = UiBox.row().pad(4.0f).gap(6.0f);
        row.setWidth(200.0f);
        row.setHeight(40.0f);

        UiBox fixed = UiBox.column();
        fixed.setWidth(40.0f);
        fixed.setHeightPercent(100.0f);

        UiBox flex1 = UiBox.column();
        flex1.setWidthFlex(1.0f);

        UiBox flex2 = UiBox.column();
        flex2.setWidthFlex(2.0f);

        row.addAll(fixed, flex1, flex2);
        row.measure(canvas, 200.0f, 40.0f);
        row.layout(canvas, 10.0f, 20.0f, 200.0f, 40.0f);

        // innerW = 200 - 8 = 192; gaps = 12; fixed = 40 -> free = 140
        assertEquals(14.0f, fixed.bounds().x(), 0.01f);
        assertEquals(40.0f, fixed.bounds().width(), 0.01f);
        assertEquals(32.0f, fixed.bounds().height(), 0.01f);

        assertEquals(60.0f, flex1.bounds().x(), 0.01f);
        assertEquals(140.0f / 3.0f, flex1.bounds().width(), 0.05f);

        assertEquals(140.0f * 2.0f / 3.0f, flex2.bounds().width(), 0.05f);
    }

    @Test
    void invisibleChildTakesZeroSpaceInColumn() {
        var canvas = new UiTestHarness.StubCanvas();
        UiBox col = UiBox.column().gap(5.0f);
        col.setWidth(100.0f);

        UiBox a = UiBox.column();
        a.setHeight(20.0f);
        UiBox hidden = UiBox.column();
        hidden.setHeight(50.0f);
        hidden.setVisible(false);
        UiBox b = UiBox.column();
        b.setHeight(30.0f);

        col.addAll(a, hidden, b);
        col.measure(canvas, 100.0f, 200.0f);
        assertEquals(55.0f, col.measuredHeight(), 0.01f);

        col.layout(canvas, 0.0f, 0.0f, 100.0f, col.measuredHeight());
        assertEquals(0.0f, a.bounds().y(), 0.01f);
        assertEquals(25.0f, b.bounds().y(), 0.01f);
    }

    @Test
    void wrappedLabelMeasuresMultipleLines() {
        var canvas = new UiTestHarness.StubCanvas();
        UiLabel label = new UiLabel("12345678901234567890").setWrap(true).setScale(1.0f);
        label.setWidth(60.0f); // 10 chars per line -> 2 lines
        label.measure(canvas, 60.0f, 200.0f);
        assertEquals(20.0f, label.measuredHeight(), 0.01f);
    }

    @Test
    void autoHeightParentWithFlexChildMeasuresContentHeightNotAvailableHeight() {
        var canvas = new UiTestHarness.StubCanvas();
        UiBox autoParent = UiBox.column().pad(2.0f);
        autoParent.setWidth(200.0f);

        UiBox flexChild = UiBox.column();
        flexChild.setWidthPercent(100);
        flexChild.setHeightFlex(1.0f);
        UiBox inner = UiBox.column();
        inner.setHeight(30.0f);
        flexChild.add(inner);

        autoParent.add(flexChild);
        autoParent.measure(canvas, 200.0f, 500.0f);
        assertEquals(34.0f, autoParent.measuredHeight(), 0.01f);
    }
}
