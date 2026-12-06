package com.norman.client.ui.core;

import com.norman.client.ui.widget.UiBox;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkspaceSplitLayoutTest {

    @Test
    void splitLayoutSizesAndClampsDraggedSplitters() {
        var canvas = new UiTestHarness.StubCanvas();
        WorkspaceSplitLayout layout = new WorkspaceSplitLayout();
        UiBox top = UiBox.row();
        UiBox left = UiBox.column();
        UiBox center = UiBox.column();
        UiBox right = UiBox.column();
        UiBox bottom = UiBox.row();
        layout.setSlots(top, left, center, right, bottom);

        AtomicReference<UiRect> centerRect = new AtomicReference<>();
        layout.setOnCenterBoundsChanged(centerRect::set);

        layout.measure(canvas, 1000.0f, 500.0f);
        layout.layout(canvas, 0.0f, 0.0f, 1000.0f, 500.0f);

        assertEquals(16.0f, top.bounds().height(), 0.01f);
        assertEquals(18.0f, bottom.bounds().height(), 0.01f);
        assertEquals(120.0f, left.bounds().width(), 0.01f);
        assertEquals(750.0f, center.bounds().width(), 0.01f);
        assertEquals(130.0f, right.bounds().width(), 0.01f);
        assertNotNull(centerRect.get());
        assertEquals(center.bounds(), centerRect.get());

        // Drag left splitter to x=400 (40%) -> clamped to max 22%
        assertTrue(layout.onMouseDown(new UiMouseEvent(120.0f, 100.0f, UiKeyCodes.MOUSE_LEFT, 0, false)));
        assertTrue(layout.onMouseDrag(new UiMouseEvent(400.0f, 100.0f, UiKeyCodes.MOUSE_LEFT, 0, false), 280.0, 0.0));
        assertTrue(layout.onMouseUp(new UiMouseEvent(400.0f, 100.0f, UiKeyCodes.MOUSE_LEFT, 0, false)));
        assertEquals(0.22f, layout.leftRatio(), 0.001f);
    }
}
