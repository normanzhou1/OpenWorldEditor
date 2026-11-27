package com.norman.client.ldlib;

import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.editor.ui.EditorWindow;
import com.lowdragmc.lowdraglib2.editor.ui.SplittableWindow;
import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.norman.client.ldlib.ui.CameraView;
import com.norman.client.ldlib.ui.ToolBarView;
import net.minecraft.network.chat.Component;

import java.util.HashMap;

/**
 * The OpenWorldEditor workspace, built on LDLib2's editor framework.
 *
 * <p>Three panes, Axiom-style: a narrow tool strip on the left, the world viewport in the middle and
 * the camera/inspector side bar on the right. The docking, tabs, splitters, menus and window chrome
 * all come from LDLib2; this class only decides what lives in each pane.
 *
 * <p>The default LDLib2 layout (left / right / bottom / center) is reshaped once, in the constructor:
 * the bottom resource pane is not used yet, and the left pane has to be narrow enough to read as a
 * toolbar. Bottom is not in the rebuilt tree at all rather than collapsed to zero, so nothing reserves
 * a strip of the screen for it.
 *
 * <p>The inspector, history and resource views LDLib2 creates by default are deliberately not placed
 * while there is no selection or project to show in them; they arrive with those features.
 */
public class ViewportEditor extends Editor {

    /** Share of the window width taken by the right (camera) pane. */
    private static final float RIGHT_PANE_PERCENT = 22.0f;
    /** Share of the left+center subtree taken by the tool strip. */
    private static final float TOOL_PANE_PERCENT = 8.5f;

    public ViewportEditor() {
        super();
        rebuildDockLayout();

        var viewportView = new View("view.openworldeditor.viewport");
        // The viewport is rendered against the game window's own dimensions; tearing it out into a
        // second window would make its mouse mapping wrong (see View#isFloatable).
        viewportView.setFloatable(false);
        viewportView.addChildren(new ViewportElement());
        centerWindow.getLeftTop().addView(viewportView);

        // The tool strip is an icon rail, not a document pane: no tab header (it would only show a
        // clipped title and a collapse button in a 40-pixel column), so the rail is full height.
        var toolContainer = leftWindow.getLeftTop();
        toolContainer.addView(new ToolBarView());
        toolContainer.tabView.tabHeaderContainer.setDisplay(false);

        var cameraView = new CameraView();
        rightWindow.getRightTop().addView(cameraView);
        rightWindow.getRightTop().selectView(cameraView);
    }

    /**
     * Reshapes the LDLib2 default dock tree into the editor's three panes.
     *
     * <p>Widths are percentages of the pane's own parent, which is why the tool strip asks for a
     * larger number than its final share of the window suggests (it is a slice of the 78% left group).
     * The limits keep the splitters from being dragged into unusable sizes.
     */
    private void rebuildDockLayout() {
        var anchors = new HashMap<String, SplittableWindow>();
        anchors.put(ANCHOR_LEFT, leftWindow);
        anchors.put(ANCHOR_CENTER, centerWindow);
        anchors.put(ANCHOR_RIGHT, rightWindow);

        var leftAndCenter = new SplittableWindow.LayoutConfig(null, false, TOOL_PANE_PERCENT,
                new SplittableWindow.LayoutConfig(ANCHOR_LEFT, false, 50.0f, null, null),
                new SplittableWindow.LayoutConfig(ANCHOR_CENTER, false, 50.0f, null, null));
        var root = new SplittableWindow.LayoutConfig(ANCHOR_ROOT, false,
                100.0f - RIGHT_PANE_PERCENT,
                leftAndCenter,
                new SplittableWindow.LayoutConfig(ANCHOR_RIGHT, false, 50.0f, null, null));

        rootWindow.rebuildFromLayoutConfig(root, anchors);
        rootWindow.splitStyle(style -> style
                .percentage(100.0f - RIGHT_PANE_PERCENT)
                .minPercentage(100.0f - RIGHT_PANE_PERCENT - 8.0f)
                .maxPercentage(100.0f - RIGHT_PANE_PERCENT + 8.0f));
        leftWindow.getParentWindow().splitStyle(style -> style
                .percentage(TOOL_PANE_PERCENT)
                .minPercentage(6.0f)
                .maxPercentage(13.0f));
    }

    /** The left/right panes are tool UI, not documents; the default dropdown menus are not wired yet. */
    @Override
    protected void initMenus() {
        var title = new Label();
        title.setText(Component.literal("OpenWorldEditor"));
        title.textStyle(style -> style
                .fontSize(12.0f)
                .textAlignVertical(Vertical.CENTER)
                .textColor(0xFFDDE7F2)
                .textShadow(false));
        title.layout(layout -> layout.heightPercent(100));
        menuContainer.addChildren(title);
    }

    // The base editor creates these views and parks them in the default panes. There is nothing to
    // inspect or browse yet, and the rebuilt layout drops the bottom pane entirely, so they stay
    // unplaced until selection/project support arrives.
    @Override
    protected void onPrepareInspectorView() {
    }

    @Override
    protected void onPrepareHistoryView() {
    }

    @Override
    protected void onPrepareResourceView() {
    }

    @Override
    protected Editor createNewEditorInstance() {
        return new ViewportEditor();
    }

    /**
     * Hides the "move editor into an OS window" button: the viewport element reports screen-space
     * coordinates and the renderer renders against the game window, so that host is not supported yet
     * and offering the button would only produce a broken editor.
     */
    @Override
    protected void onAdded() {
        super.onAdded();
        for (var child : buttonContainer.getChildren()) {
            if (EditorWindow.HOST_TOGGLE_ID.equals(child.getId())) {
                child.setDisplay(false);
            }
        }
    }
}
