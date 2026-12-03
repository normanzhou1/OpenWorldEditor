package com.norman.openworldeditor.engine.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DockPanelStateTest {

    @Test
    void defaultsAreRightSideAndDefaultWidth() {
        DockPanelState state = new DockPanelState();

        assertEquals(PanelSide.RIGHT, state.side());
        assertEquals(DockPanelState.DEFAULT_WIDTH, state.width());
    }

    @Test
    void togglingAlternatesSides() {
        DockPanelState state = new DockPanelState();

        state.toggleSide();
        assertEquals(PanelSide.LEFT, state.side());
        state.toggleSide();
        assertEquals(PanelSide.RIGHT, state.side());
    }

    @Test
    void widthIsClampedOnTheWayIn() {
        DockPanelState state = new DockPanelState();

        state.setWidth(10_000);
        assertEquals(DockPanelState.MAX_WIDTH, state.width());

        state.setWidth(-5);
        assertEquals(DockPanelState.MIN_WIDTH, state.width());

        state.setWidth(240);
        assertEquals(240, state.width());
    }

    @Test
    void layoutReflectsTheStoredSideAndWidth() {
        DockPanelState state = new DockPanelState();
        state.setSide(PanelSide.LEFT);
        state.setWidth(240);

        DockLayout layout = state.layout(800, 600);

        assertEquals(PanelSide.LEFT, layout.side());
        assertEquals(0, layout.panel().x());
        assertEquals(240, layout.panel().width());
        assertEquals(DockPanelState.DEFAULT_HEADER_HEIGHT, layout.header().height());
    }

    @Test
    void nullSideIsRejected() {
        DockPanelState state = new DockPanelState();

        assertThrows(NullPointerException.class, () -> state.setSide(null));
    }
}
