package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.norman.client.viewport.EditorCameraController;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;

/**
 * The right-hand pane: the view cube plus the camera's current mode and control hints.
 *
 * <p>This is the first real inspector-style pane of the editor. It owns no state — the mode lives in
 * the camera controller, the cube reads and writes it, and this view only mirrors the current name so
 * the text stays in step with clicks on the cube.
 */
public class CameraView extends View {

    private static final int COLOR_MODE = 0xFFE8F2FB;
    private static final int COLOR_HINT = 0xFF97A6B6;
    private static final float HINT_FONT_SIZE = 8.0f;

    private final Label modeLabel = new Label();
    private final ViewCubeElement cube = new ViewCubeElement();

    private EditorCameraController.ViewMode shownMode;

    public CameraView() {
        super("view.openworldeditor.camera");
        // The cube's click mapping is in GUI coordinates and has no meaning in a second window.
        setFloatable(false);

        var root = new UIElement();
        root.layout(layout -> layout
                .widthPercent(100)
                .heightPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .justifyContent(AlignContent.FLEX_START)
                .paddingAll(8)
                .gapAll(3));
        addChildren(root);

        cube.layout(layout -> layout.widthPercent(100).height(170));
        root.addChildren(cube);

        modeLabel.layout(layout -> layout.widthPercent(100));
        modeLabel.textStyle(style -> style
                .textAlignHorizontal(Horizontal.CENTER)
                .textColor(COLOR_MODE)
                .textShadow(false));
        root.addChildren(modeLabel);

        root.addChildren(
                hint("view.openworldeditor.camera.hint.click"),
                hint("view.openworldeditor.camera.hint.toggle"),
                hint("view.openworldeditor.camera.hint.orbit"),
                hint("view.openworldeditor.camera.hint.move"));

        syncMode();
        addEventListener(UIEvents.TICK, event -> syncMode());
    }

    private void syncMode() {
        var mode = EditorCameraController.viewMode();
        if (mode == shownMode) {
            return;
        }
        shownMode = mode;
        modeLabel.setText(Component.translatable("view.openworldeditor.camera.current",
                Component.translatable(mode.translationKey())));
    }

    private static Label hint(String key) {
        var label = new Label();
        label.setText(Component.translatable(key));
        label.textStyle(style -> style
                .textAlignHorizontal(Horizontal.CENTER)
                .textColor(COLOR_HINT)
                .textShadow(false)
                .fontSize(HINT_FONT_SIZE)
                .textWrap(TextWrap.WRAP)
                .adaptiveHeight(true));
        label.layout(layout -> layout.widthPercent(100));
        return label;
    }
}
