package com.norman.openworldeditor.engine.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DockLayoutTest {

    @Test
    void rightDockSitsFlushAgainstTheRightEdge() {
        DockLayout layout = DockLayout.compute(427, 240, 220, 18, PanelSide.RIGHT);

        assertEquals(207, layout.panel().x());
        assertEquals(427, layout.panel().right());
        assertEquals(0, layout.panel().y());
        assertEquals(240, layout.panel().height());
    }

    @Test
    void leftDockSitsFlushAgainstTheLeftEdge() {
        DockLayout layout = DockLayout.compute(427, 240, 220, 18, PanelSide.LEFT);

        assertEquals(0, layout.panel().x());
        assertEquals(220, layout.panel().right());
    }

    @Test
    void headerAndContentTileThePanelWithoutGapsOrOverlap() {
        DockLayout layout = DockLayout.compute(800, 600, 220, 18, PanelSide.RIGHT);

        assertEquals(layout.panel().y(), layout.header().y());
        assertEquals(18, layout.header().height());
        assertEquals(layout.header().bottom(), layout.content().y());
        assertEquals(layout.panel().height(), layout.header().height() + layout.content().height());
        assertEquals(layout.panel().x(), layout.content().x());
        assertEquals(layout.panel().width(), layout.content().width());
    }

    @Test
    void hitTestingUsesHalfOpenEdges() {
        DockLayout layout = DockLayout.compute(400, 300, 100, 20, PanelSide.RIGHT);

        assertTrue(layout.contains(350, 150));
        assertTrue(layout.contains(300, 0), "left edge belongs to the panel");
        assertFalse(layout.contains(299, 150), "one pixel outside must not hit");
        assertFalse(layout.contains(400, 150), "right edge is outside the panel");

        assertTrue(layout.isOverHeader(350, 0));
        assertTrue(layout.isOverHeader(350, 19));
        assertFalse(layout.isOverHeader(350, 20), "content starts where the header ends");
    }

    @Test
    void panelWiderThanTheScreenIsClamped() {
        DockLayout layout = DockLayout.compute(200, 100, 500, 18, PanelSide.RIGHT);

        assertEquals(200, layout.panel().width());
        assertEquals(0, layout.panel().x(), "a full-width panel is flush left whatever the side");
    }

    @Test
    void headerTallerThanTheScreenLeavesEmptyContent() {
        DockLayout layout = DockLayout.compute(200, 100, 100, 500, PanelSide.LEFT);

        assertEquals(100, layout.header().height());
        assertEquals(0, layout.content().height());
        assertTrue(layout.content().isEmpty());
    }

    @Test
    void invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> DockLayout.compute(0, 100, 50, 18, PanelSide.LEFT));
        assertThrows(IllegalArgumentException.class,
                () -> DockLayout.compute(100, -1, 50, 18, PanelSide.LEFT));
        assertThrows(IllegalArgumentException.class,
                () -> DockLayout.compute(100, 100, 0, 18, PanelSide.LEFT));
        assertThrows(IllegalArgumentException.class,
                () -> DockLayout.compute(100, 100, 50, -1, PanelSide.LEFT));
        assertThrows(NullPointerException.class,
                () -> DockLayout.compute(100, 100, 50, 18, null));
    }

    @Test
    void rectRejectsNegativeSizesAndInsetsGracefully() {
        assertThrows(IllegalArgumentException.class, () -> Rect.of(0, 0, -1, 10));

        Rect rect = Rect.of(10, 20, 30, 40);
        Rect inset = rect.inset(5);
        assertEquals(15, inset.x());
        assertEquals(20, inset.width());

        assertTrue(rect.inset(100).isEmpty());
    }
}
