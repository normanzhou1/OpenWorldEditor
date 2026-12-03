package com.norman.openworldeditor.engine.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Geometry of the Axiom-style editor screen: bars on top/bottom, panels on the sides, viewport in
 * the middle. The cases that matter are the ones a real window hits: tiny windows, panels dragged
 * past the limit, and the seam pixels between docked regions.
 */
class DockLayoutManagerTest {

    private static DockLayoutManager withSizes(int left, int right, int menu, int status) {
        DockLayoutManager manager = new DockLayoutManager();
        manager.setLeftWidth(left);
        manager.setRightWidth(right);
        manager.setMenuBarHeight(menu);
        manager.setStatusBarHeight(status);
        return manager;
    }

    @Test
    void typicalScreenPartitionsIntoBarsPanelsAndViewport() {
        EditorLayout layout = new DockLayoutManager().layout(1920, 1080);

        assertEquals(Rect.of(0, 0, 1920, 24), layout.menuBar());
        assertEquals(Rect.of(0, 1060, 1920, 20), layout.statusBar());
        assertEquals(Rect.of(0, 24, 140, 1036), layout.leftPanel());
        assertEquals(Rect.of(1740, 24, 180, 1036), layout.rightPanel());
        assertEquals(Rect.of(140, 24, 1600, 1036), layout.viewport());
    }

    @Test
    void panelsAreCappedAtAQuarterOfTheScreen() {
        EditorLayout layout = withSizes(400, 400, 24, 20).layout(500, 400);

        // 500 / 4 = 125 per side, so the viewport keeps 250px instead of the 64px minimum.
        assertEquals(125, layout.leftPanel().width());
        assertEquals(125, layout.rightPanel().width());
        assertEquals(250, layout.viewport().width());
    }

    @Test
    void smallGuiStillGetsAnUsableViewport() {
        // 574 GUI pixels is what a 1722px window with GUI scale 3 gives: the first screenshot case.
        EditorLayout layout = withSizes(220, 260, 24, 20).layout(574, 331);

        assertEquals(143, layout.leftPanel().width());
        assertEquals(143, layout.rightPanel().width());
        assertEquals(288, layout.viewport().width());
        assertTrue(layout.viewport().width() * 2 >= 574, "viewport should own at least half the width");
    }

    @Test
    void panelRequestsAboveMaximumAreClamped() {
        EditorLayout layout = withSizes(9999, 9999, 24, 20).layout(1920, 1080);

        assertEquals(DockLayoutManager.MAX_PANEL, layout.leftPanel().width());
        assertEquals(DockLayoutManager.MAX_PANEL, layout.rightPanel().width());
    }

    @Test
    void tinyScreenGivesEverythingToTheViewport() {
        EditorLayout layout = withSizes(220, 260, 24, 20).layout(40, 30);

        assertTrue(layout.menuBar().isEmpty());
        assertTrue(layout.statusBar().isEmpty());
        assertTrue(layout.leftPanel().isEmpty());
        assertTrue(layout.rightPanel().isEmpty());
        assertEquals(Rect.of(0, 0, 40, 30), layout.viewport());
    }

    @Test
    void negativeScreenSizeIsTreatedAsZero() {
        EditorLayout layout = withSizes(220, 260, 24, 20).layout(-100, -50);

        assertEquals(Rect.of(0, 0, 0, 0), layout.viewport());
        assertTrue(layout.menuBar().isEmpty());
    }

    @Test
    void zeroPanelsLeaveTheWholeScreenToTheViewport() {
        EditorLayout layout = withSizes(0, 0, 0, 0).layout(800, 600);

        assertEquals(Rect.of(0, 0, 800, 600), layout.viewport());
        assertTrue(layout.leftPanel().isEmpty());
        assertTrue(layout.rightPanel().isEmpty());
    }

    @Test
    void regionsTileTheScreenWithoutOverlapAtAnySize() {
        int[][] screens = {{1920, 1080}, {800, 600}, {500, 400}, {64, 64}, {63, 63}, {320, 240}, {2560, 1440}};
        int[][] panels = {{220, 260, 24, 20}, {0, 0, 0, 0}, {400, 400, 300, 300}, {1, 399, 1, 399}};

        for (int[] screen : screens) {
            for (int[] panel : panels) {
                EditorLayout layout = withSizes(panel[0], panel[1], panel[2], panel[3])
                        .layout(screen[0], screen[1]);
                assertConsistent(layout, screen[0], screen[1]);
            }
        }
    }

    private static void assertConsistent(EditorLayout layout, int screenWidth, int screenHeight) {
        Rect menu = layout.menuBar();
        Rect status = layout.statusBar();
        Rect left = layout.leftPanel();
        Rect right = layout.rightPanel();
        Rect viewport = layout.viewport();
        String where = screenWidth + "x" + screenHeight + " -> " + layout;

        // Seams: the bars own the first/last rows, the panels hang between them.
        assertEquals(0, menu.y(), where);
        assertEquals(viewport.y(), menu.bottom(), where);
        assertEquals(viewport.bottom(), status.y(), where);
        assertEquals(screenHeight, status.bottom(), where);
        assertEquals(viewport.x(), left.right(), where);
        assertEquals(left.y(), viewport.y(), where);
        assertEquals(left.bottom(), viewport.bottom(), where);
        assertEquals(viewport.right(), right.x(), where);

        // The viewport never collapses, and nothing escapes the screen.
        assertTrue(viewport.width() >= Math.min(DockLayoutManager.MIN_VIEWPORT, Math.max(0, screenWidth)), where);
        assertTrue(viewport.height() >= Math.min(DockLayoutManager.MIN_VIEWPORT, Math.max(0, screenHeight)), where);
        for (Rect rect : new Rect[]{menu, status, left, right, viewport}) {
            assertTrue(rect.right() <= Math.max(0, screenWidth), where);
            assertTrue(rect.bottom() <= Math.max(0, screenHeight), where);
        }

        // Pairwise disjoint, except for the shared edges which half-open rectangles already exclude.
        Rect[] all = {menu, status, left, right, viewport};
        for (int a = 0; a < all.length; a++) {
            for (int b = a + 1; b < all.length; b++) {
                assertNoOverlap(all[a], all[b], where);
            }
        }
    }

    private static void assertNoOverlap(Rect a, Rect b, String where) {
        int overlapX = Math.min(a.right(), b.right()) - Math.max(a.x(), b.x());
        int overlapY = Math.min(a.bottom(), b.bottom()) - Math.max(a.y(), b.y());
        assertTrue(overlapX <= 0 || overlapY <= 0, "overlap " + a + " / " + b + " @ " + where);
    }

    @Test
    void settersRejectNegativeSizes() {
        DockLayoutManager manager = new DockLayoutManager();
        assertThrows(IllegalArgumentException.class, () -> manager.setLeftWidth(-1));
        assertThrows(IllegalArgumentException.class, () -> manager.setRightWidth(-1));
        assertThrows(IllegalArgumentException.class, () -> manager.setMenuBarHeight(-1));
        assertThrows(IllegalArgumentException.class, () -> manager.setStatusBarHeight(-1));
    }
}
