package com.norman.client.ui.core;

import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiFloatingWindow;
import com.norman.client.ui.widget.UiModalDialog;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiRootAndWindowTest {

    @Test
    void floatingWindowResizeStopsWhenMouseReleasedOrPlatformButtonUp() {
        var platform = new UiTestHarness.StubPlatform();
        var canvas = new UiTestHarness.StubCanvas();
        UiRoot root = new UiRoot(platform);
        root.setWorkspaceRoot(UiBox.column());
        root.resize(960.0f, 540.0f);

        UiFloatingWindow win = new UiFloatingWindow("Picker", 100.0f, 100.0f, 400.0f, 300.0f);
        win.setResizable(true, 340.0f, 760.0f, 260.0f, 560.0f);
        root.addFloatingWindow(win);
        root.ensureLayout(canvas);

        // Press bottom-right grip (500, 400 -> inside 488..500, 388..400)
        platform.leftMouseDown = true;
        assertTrue(root.dispatchMouseDown(new UiMouseEvent(496.0f, 396.0f, UiKeyCodes.MOUSE_LEFT, 0, false)));
        assertSame(win, root.capturedNode());

        // Drag larger
        assertTrue(root.dispatchMouseDrag(new UiMouseEvent(596.0f, 456.0f, UiKeyCodes.MOUSE_LEFT, 0, false), 100.0, 60.0));
        root.ensureLayout(canvas);
        assertEquals(500.0f, win.bounds().width(), 0.5f);
        assertEquals(360.0f, win.bounds().height(), 0.5f);

        // Simulate mouse button released physically even before mouseUp, then move
        platform.leftMouseDown = false;
        root.dispatchMouseMove(700.0f, 500.0f);
        assertEquals(null, root.capturedNode());
        // Width must not keep following pointer
        root.dispatchMouseDrag(new UiMouseEvent(750.0f, 520.0f, UiKeyCodes.MOUSE_LEFT, 0, false), 50.0, 20.0);
        root.ensureLayout(canvas);
        assertEquals(500.0f, win.bounds().width(), 0.5f);
    }

    @Test
    void modalBlocksBackgroundHitsAndClosesOnEsc() {
        var platform = new UiTestHarness.StubPlatform();
        var canvas = new UiTestHarness.StubCanvas();
        UiRoot root = new UiRoot(platform);
        UiBox bg = new UiBox() {
            @Override
            public boolean onMouseDown(UiMouseEvent event) {
                return true;
            }
        };
        root.setWorkspaceRoot(bg);
        root.resize(960.0f, 540.0f);

        UiModalDialog modal = new UiModalDialog("Confirm", 300.0f);
        modal.setCloseOnClickOutside(false);
        modal.show(root);
        root.ensureLayout(canvas);

        assertTrue(root.isModalOpen());
        // Clicking outside modal card is consumed by modal backdrop and does not close when closeOnClickOutside=false
        assertTrue(root.dispatchMouseDown(new UiMouseEvent(10.0f, 10.0f, UiKeyCodes.MOUSE_LEFT, 0, false)));
        assertTrue(root.isModalOpen());

        // Esc closes modal
        assertTrue(root.dispatchKeyPressed(new UiKeyEvent(UiKeyCodes.KEY_ESCAPE, 0, 0)));
        assertFalse(root.isModalOpen());
    }

    @Test
    void floatingWindowTitleBarDragTracksPointerFromNonZeroOrigin() {
        var platform = new UiTestHarness.StubPlatform();
        var canvas = new UiTestHarness.StubCanvas();
        UiRoot root = new UiRoot(platform);
        root.setWorkspaceRoot(UiBox.column());
        root.resize(960.0f, 540.0f);

        UiFloatingWindow win = new UiFloatingWindow("Blocks", 200.0f, 150.0f, 220.0f, 180.0f);
        root.addFloatingWindow(win);
        root.ensureLayout(canvas);

        platform.leftMouseDown = true;
        assertTrue(root.dispatchMouseDown(new UiMouseEvent(230.0f, 158.0f, UiKeyCodes.MOUSE_LEFT, 0, false)));
        assertTrue(root.dispatchMouseDrag(new UiMouseEvent(270.0f, 183.0f, UiKeyCodes.MOUSE_LEFT, 0, false), 40.0, 25.0));
        root.ensureLayout(canvas);

        assertEquals(240.0f, win.absX(), 0.01f);
        assertEquals(175.0f, win.absY(), 0.01f);

        platform.leftMouseDown = false;
        assertTrue(root.dispatchMouseUp(new UiMouseEvent(270.0f, 183.0f, UiKeyCodes.MOUSE_LEFT, 0, false)));
        root.ensureLayout(canvas);
        assertEquals(240.0f, win.absX(), 0.01f);
        assertEquals(175.0f, win.absY(), 0.01f);
    }
}
