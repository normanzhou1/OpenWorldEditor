package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.norman.client.tool.EditorTools;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Axiom-style right pane: a stack of collapsible sections instead of LDLib2 tabs.
 *
 * <p>The view controls come first (our own view cube, which Axiom does not have), then live camera
 * data, selection/history placeholders and the world readout. Values are laid out as two-column rows
 * so a long coordinate can never clip against the narrow pane.
 */
public class CameraView extends View {

    private static final int ERROR_COLOR = 0xFFFF6E6E;
    private static final int LOCKED_COLOR = 0xFFFFD54F;

    private final Label modeLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 9.0f);
    private final Label posX = valueLabel();
    private final Label posZ = valueLabel();
    private final Label posY = valueLabel();
    private final Label speedValue = valueLabel();
    private final Label yawValue = valueLabel();
    private final Label pitchValue = valueLabel();
    private final Label selectionSummary = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 8.0f);
    private final Label selectionCoords = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.0f);
    private final Label selectionHint = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 8.0f);
    private final UIElement selectionActions = new UIElement();
    private final Button lockSelectionButton = new Button();
    private final Button clearSelectionButton = new Button();
    private final Label timeValue = valueLabel();
    private final Label weatherValue = valueLabel();
    private final ViewCubeElement cube = new ViewCubeElement();

    private EditorCameraController.ViewMode shownMode;
    private SelectionStatePayload shownSelection;
    private BlockBox shownDragBox;
    private boolean shownLocked;
    private int ticks;

    public CameraView() {
        super("view.openworldeditor.camera");
        setFloatable(false);
        style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        var root = new UIElement();
        root.layout(layout -> layout
                .widthPercent(100)
                .heightPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .paddingAll(2)
                .gapAll(2));
        addChildren(root);

        root.addChildren(new PanelSection(Component.literal("视角"), viewContent()));
        root.addChildren(new PanelSection(Component.literal("相机"), cameraContent()));
        root.addChildren(new PanelSection(Component.literal("选择"), selectionContent()));
        root.addChildren(new PanelSection(Component.literal("历史记录"), singleLine("0 条记录")));
        root.addChildren(new PanelSection(Component.literal("世界选项"), worldContent()));

        syncMode();
        syncSelection(true);
        updateLiveInfo();
        addEventListener(UIEvents.TICK, event -> {
            syncMode();
            syncSelection(false);
            if (++ticks % 5 == 0) {
                updateLiveInfo();
            }
        });
    }

    private UIElement viewContent() {
        var content = new UIElement();
        content.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .alignItems(AlignItems.CENTER)
                .gapAll(3));

        cube.layout(layout -> layout.widthPercent(100).height(130));
        content.addChildren(cube);

        modeLabel.layout(layout -> layout.widthPercent(100));
        modeLabel.textStyle(style -> style
                .textAlignHorizontal(Horizontal.CENTER)
                .fontSize(9.0f)
                .textShadow(false));
        content.addChildren(modeLabel);

        var reset = new Button();
        reset.setText(Component.literal("回到透视"));
        reset.layout(layout -> layout.widthPercent(100).height(14));
        reset.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(8.0f));
        reset.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        reset.setOnClick(event -> EditorCameraController.setViewMode(EditorCameraController.ViewMode.PERSPECTIVE));
        content.addChildren(reset);

        content.addChildren(wrappedHint("点击面切换视角"));
        return content;
    }

    private UIElement selectionContent() {
        var content = column();
        selectionSummary.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        selectionSummary.layout(layout -> layout.widthPercent(100));
        selectionCoords.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        selectionCoords.layout(layout -> layout.widthPercent(100));
        selectionHint.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        selectionHint.layout(layout -> layout.widthPercent(100));

        selectionActions.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        configureSelectionActionButton(lockSelectionButton, "固定 (Enter)",
                () -> {
                    EditorTools.BOX_SELECT.toggleSelectionLock();
                    syncSelection(true);
                });
        configureSelectionActionButton(clearSelectionButton, "取消 (Del)",
                () -> {
                    EditorTools.BOX_SELECT.clearSelection();
                    syncSelection(true);
                });
        selectionActions.addChildren(lockSelectionButton, clearSelectionButton);

        content.addChildren(selectionSummary, selectionCoords, selectionHint, selectionActions);
        return content;
    }

    private static void configureSelectionActionButton(Button button, String text, Runnable action) {
        button.setText(Component.literal(text));
        button.setFocusable(false);
        button.layout(layout -> layout.widthPercent(49).height(13));
        button.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.0f));
        button.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        button.setOnClick(event -> action.run());
    }

    private void syncSelection(boolean force) {
        boolean locked = EditorTools.BOX_SELECT.isSelectionLocked();
        if (EditorTools.BOX_SELECT.hasPendingLocalBox()) {
            BlockBox dragBox = EditorTools.BOX_SELECT.liveDisplayBox();
            if (dragBox != null && (force || !dragBox.equals(shownDragBox) || locked != shownLocked)) {
                shownDragBox = dragBox;
                shownSelection = null;
                shownLocked = locked;
                showBoxReadout(dragBox, false, locked);
            }
            return;
        }
        SelectionStatePayload current = ClientSelectionState.current();
        if (!force && current == shownSelection && shownDragBox == null && locked == shownLocked) {
            return;
        }
        shownDragBox = null;
        shownSelection = current;
        shownLocked = locked;
        if (current.present()) {
            BlockBox box = new BlockBox(
                    current.minX(), current.minY(), current.minZ(),
                    current.maxX(), current.maxY(), current.maxZ());
            showBoxReadout(box, current.volume() == 1L, locked);
            return;
        }
        selectionActions.setDisplay(false);
        if (!current.note().isEmpty()) {
            selectionSummary.setText(Component.literal("选区被拒绝"));
            selectionSummary.textStyle(style -> style.textColor(ERROR_COLOR));
            selectionCoords.setDisplay(false);
            selectionHint.setDisplay(true);
            selectionHint.textStyle(style -> style.textColor(ERROR_COLOR));
            selectionHint.setText(Component.literal(current.note()));
            return;
        }
        selectionSummary.setText(Component.literal("未选择任何方块"));
        selectionSummary.textStyle(style -> style.textColor(AxiomTheme.TEXT_MUTED));
        selectionCoords.setDisplay(false);
        selectionHint.setDisplay(false);
    }

    private void showBoxReadout(BlockBox box, boolean singleCornerPending, boolean locked) {
        selectionSummary.setText(Component.literal(String.format(
                "%d × %d × %d (%d 格)",
                box.sizeX(), box.sizeY(), box.sizeZ(), box.volume())));
        selectionSummary.textStyle(style -> style.textColor(locked ? LOCKED_COLOR : AxiomTheme.TEXT));
        selectionCoords.setDisplay(true);
        selectionCoords.setText(Component.literal(String.format(
                "(%d, %d, %d) → (%d, %d, %d)",
                box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ())));
        selectionActions.setDisplay(true);
        lockSelectionButton.setText(Component.literal(locked ? "解锁 (Enter)" : "固定 (Enter)"));
        if (locked) {
            selectionHint.setDisplay(true);
            selectionHint.textStyle(style -> style.textColor(LOCKED_COLOR));
            selectionHint.setText(Component.literal("已固定（Enter 解锁 / Del 取消）"));
        } else if (singleCornerPending) {
            selectionHint.setDisplay(true);
            selectionHint.textStyle(style -> style.textColor(AxiomTheme.TEXT_MUTED));
            selectionHint.setText(Component.literal("已定首角，再点击对角完成选区"));
        } else {
            selectionHint.setDisplay(false);
        }
    }

    private UIElement cameraContent() {
        var content = column();
        content.addChildren(row(posX, posZ), row(posY, speedValue), row(yawValue, pitchValue),
                wrappedHint("左键拖动：平移画布"),
                wrappedHint("中键拖动：自由视角"),
                wrappedHint("右键拖动：旋转"),
                wrappedHint("滚轮：缩放"),
                wrappedHint("WASD / 空格 / Shift：移动"));
        return content;
    }

    private UIElement worldContent() {
        var content = column();
        content.addChildren(row(timeValue, weatherValue));
        var buttons = new UIElement();
        buttons.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        buttons.addChildren(commandButton("白天", "time set day"), commandButton("夜晚", "time set midnight"));
        content.addChildren(buttons);
        return content;
    }

    private static Button commandButton(String label, String command) {
        var button = new Button();
        button.setText(Component.literal(label));
        button.layout(layout -> layout.widthPercent(49).height(13));
        button.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.0f));
        button.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        button.setOnClick(event -> {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                player.connection.sendCommand(command);
            }
        });
        return button;
    }

    private UIElement singleLine(String text) {
        var content = new UIElement();
        content.layout(layout -> layout.widthPercent(100));
        var label = AxiomTheme.label(Component.literal(text), AxiomTheme.TEXT_MUTED, 8.0f);
        label.layout(layout -> layout.widthPercent(100));
        content.addChildren(label);
        return content;
    }

    private static UIElement column() {
        var content = new UIElement();
        content.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(1));
        return content;
    }

    private static UIElement row(Label left, Label right) {
        var row = new UIElement();
        row.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .gapAll(2));
        left.layout(layout -> layout.widthPercent(50));
        right.layout(layout -> layout.widthPercent(50));
        row.addChildren(left, right);
        return row;
    }

    private static Label valueLabel() {
        var label = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.0f);
        label.textStyle(style -> style.textWrap(TextWrap.HIDE));
        return label;
    }

    private static Label wrappedHint(String text) {
        var label = AxiomTheme.label(Component.literal(text), AxiomTheme.TEXT_MUTED, 8.0f);
        label.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        label.layout(layout -> layout.widthPercent(100));
        return label;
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

    private void updateLiveInfo() {
        var camera = EditorViewport.camera();
        posX.setText(Component.literal(String.format("X %.1f", camera.x())));
        posZ.setText(Component.literal(String.format("Z %.1f", camera.z())));
        posY.setText(Component.literal(String.format("Y %.1f", camera.y())));
        speedValue.setText(Component.literal(String.format("速度 %.1f", camera.speed())));
        yawValue.setText(Component.literal(String.format("朝向 %.0f", camera.yaw())));
        pitchValue.setText(Component.literal(String.format("俯仰 %.0f", camera.pitch())));

        var level = Minecraft.getInstance().level;
        if (level == null) {
            timeValue.setText(Component.literal("时间 —"));
            weatherValue.setText(Component.literal("天气 —"));
            return;
        }
        long time = level.getOverworldClockTime() % 24000L;
        String phase;
        if (time < 12000L) {
            phase = "白天";
        } else if (time < 13800L) {
            phase = "黄昏";
        } else if (time < 22200L) {
            phase = "夜晚";
        } else {
            phase = "黎明";
        }
        String weather = level.isThundering() ? "雷雨" : level.isRaining() ? "下雨" : "晴朗";
        timeValue.setText(Component.literal("时间 " + phase));
        weatherValue.setText(Component.literal("天气 " + weather));
    }
}
