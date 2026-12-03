package com.norman.openworldeditor.engine.core.ui;

/**
 * The screen rectangles of the editor UI for one frame.
 *
 * <p>Axiom-style layout: a menu bar across the top, a status bar across the bottom, a toolbox on the
 * left, an inspector on the right, and the <strong>viewport</strong> — the only part of the screen
 * where the 3D world is visible — in the middle.
 *
 * <p>All rectangles are in GUI pixels and are pairwise <em>disjoint</em>: the viewport starts where
 * the side panels end, and the bars own their rows completely. Drawing code can therefore hand them
 * to {@code GuiGraphicsExtractor} without any further clipping maths.
 */
public record EditorLayout(
        Rect menuBar,
        Rect statusBar,
        Rect leftPanel,
        Rect rightPanel,
        Rect viewport) {

    public EditorLayout {
        requireNonNull("menuBar", menuBar);
        requireNonNull("statusBar", statusBar);
        requireNonNull("leftPanel", leftPanel);
        requireNonNull("rightPanel", rightPanel);
        requireNonNull("viewport", viewport);
    }

    private static void requireNonNull(String name, Rect rect) {
        if (rect == null) {
            throw new NullPointerException(name + " must not be null");
        }
    }
}
