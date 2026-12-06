package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.View;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Slider;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTools;
import com.norman.client.tool.PlacementTool;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import dev.vfyjxf.taffy.style.AlignContent;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;

/**
 * Axiom-style bottom status bar: control hints on the left, and the flight-speed slider on the right.
 *
 * <p>The slider is the Axiom position (bottom-right, next to its value). It drives the free camera's
 * blocks-per-second setting through {@link EditorCameraController#setSpeed(double)}.
 */
public class StatusBarView extends View {

    private static final float SPEED_MIN = 1.0f;
    private static final float SPEED_MAX = 64.0f;

    private final Label left = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 8.0f);
    private final Label speedValue = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 8.0f);
    private final Slider speedSlider = new Slider.Horizontal();

    private int ticks;

    public StatusBarView() {
        super("view.openworldeditor.status");
        setFloatable(false);
        style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        var root = new UIElement();
        root.layout(layout -> layout
                .widthPercent(100)
                .heightPercent(100)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(6)
                .gapAll(6));
        addChildren(root);

        left.layout(layout -> layout.widthPercent(55));
        left.textStyle(style -> style.textWrap(com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap.HIDE));

        var controls = new UIElement();
        controls.layout(layout -> layout
                .widthPercent(45)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .justifyContent(AlignContent.FLEX_END)
                .gapAll(4));
        var caption = AxiomTheme.label(Component.literal("速度"), AxiomTheme.TEXT_MUTED, 8.0f);
        speedSlider.layout(layout -> layout.width(130).height(10));
        speedSlider.setRange(SPEED_MIN, SPEED_MAX);
        speedSlider.setValue((float) EditorCameraController.speed());
        speedSlider.sliderStyle(style -> style.trackSize(3).handleSize(7).sliderStep(0.04f));
        speedSlider.track(track -> track.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.BORDER))));
        speedSlider.fill(fill -> fill.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.ACCENT))));
        speedSlider.handle(handle -> handle.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(0xFFD8D8D8))
                .hoverTexture(AxiomTheme.fill(0xFFFFFFFF))
                .pressedTexture(AxiomTheme.fill(0xFFBFBFBF))));
        speedSlider.setOnValueChanged(value -> EditorCameraController.setSpeed(value));
        speedValue.layout(layout -> layout.width(48));
        speedValue.textStyle(style -> style
                .textAlignHorizontal(Horizontal.RIGHT)
                .textShadow(false));
        controls.addChildren(caption, speedSlider, speedValue);

        root.addChildren(left, controls);

        refresh();
        addEventListener(UIEvents.TICK, event -> refresh());
    }

    private void refresh() {
        var text = Component.translatable(EditorTools.active().statusHintKey());
        if (ClientBlockPalette.isEyedropperArmed()) {
            text = Component.literal("取色器激活：左键点击视口内方块进行采样");
        } else if (ClientHistoryManager.isServerBusy()) {
            text = Component.literal("正在执行世界编辑事务...");
        } else if (ClientBlueprintPreview.isCoarseStage()) {
            String modeName = ClientBlueprintPreview.isMoveMode() ? "[移动·粗调]" : "[放置·粗调]";
            String snap = ClientBlueprintPreview.isCoarseAirMode()
                    ? String.format("浮空 %d 格(X恢复吸附)", Math.round(ClientBlueprintPreview.coarseAirDistance()))
                    : "贴合地面/基准(Ctrl+滚轮浮空)";
            text = Component.literal(modeName
                    + " · 移动鼠标定位 · " + snap + " · R/F旋转镜像 · 左键确定位置 · Esc取消");
        } else if (ClientBlueprintPreview.isFineTuneStage()) {
            String modeName = ClientBlueprintPreview.isMoveMode() ? "[移动·微调]" : "[放置·微调]";
            text = Component.literal(modeName
                    + " · 拖动中心/三色轴/绿环微调 · Ctrl+Z回粗调 · Enter确认 · Esc取消");
        } else {
            if (EditorTools.active() == EditorTools.BOX_SELECT && EditorTools.BOX_SELECT.isAirTargetMode()) {
                long dist = Math.round(EditorTools.BOX_SELECT.airTargetDistance());
                text = text.copy().append(Component.literal("    ·    浮空选点: " + dist + " 格"));
            } else if (EditorTools.active() == EditorTools.FOUNDATION) {
                String prefix = EditorTools.FOUNDATION.isPickingDatumY() ? "吸取高度中 · " : "";
                text = text.copy().append(Component.literal(
                        "    ·    " + prefix + "基准平面 Y=" + EditorTools.FOUNDATION.datumY()));
            } else if (EditorTools.active() == EditorTools.PLACEMENT) {
                var p = EditorTools.PLACEMENT;
                if (p.isEraseModeActive()) {
                    String eraseLabel = p.eraseMode() == PlacementTool.EraseMode.CHAIN_ERASE
                            ? "[连锁擦除 左Shift+Ctrl+右键]"
                            : "[擦除模式 Ctrl+右键]";
                    String countStr = p.totalEraseCount() > 0
                            ? " · 标红 " + p.totalEraseCount() + " 格"
                            : " · 指向待擦除方块";
                    text = text.copy().append(Component.literal("    ·    " + eraseLabel + countStr));
                } else {
                    boolean bp = p.mode() == PlacementTool.Mode.BLUEPRINT && p.hasBlueprint();
                    String modeStr = bp ? "[蓝图 间距" + p.tilingSpacing() + "]" : "[单方块]";
                    String snap = p.isAirTargetMode()
                            ? "浮空 " + Math.round(p.airTargetDistance()) + " 格"
                            : (bp ? "地形/绿网贴合" : "邻格/绿网吸附");
                    String stroke = p.isStroking()
                            ? " · 虚影 " + p.previewOrigins().size() + (bp ? " 份" : " 格")
                            : "";
                    String conflict = p.totalConflictCount() > 0 ? " · 冲突 " + p.totalConflictCount() + " 格" : "";
                    text = text.copy().append(Component.literal("    ·    " + modeStr + " " + snap + stroke + conflict));
                }
            } else if (EditorTools.active() == EditorTools.PIPE_ROUTE) {
                var r = EditorTools.PIPE_ROUTE;
                String snap = r.isAirTargetMode()
                        ? "浮空 " + Math.round(r.airTargetDistance()) + " 格"
                        : "邻格/绿网吸附";
                String chain = r.hasActiveChain()
                        ? " · 节点 " + r.nodeCount() + (r.previewPlan() != null
                                ? " · 预览 " + Math.max(0, r.previewPlan().cells().size() - 1) + " 格" : "")
                        : " · 未设起点";
                text = text.copy().append(Component.literal(
                        "    ·    " + snap + " · " + r.bendOrder().displayName() + chain));
            }
            if (EditorTools.BOX_SELECT.isSelectionLocked()) {
                text = text.copy().append(Component.literal("    ·    选区已固定 (Enter解锁 / Esc取消)"));
            }
        }
        left.setText(text.copy().append(Component.literal("    ·    " + EditorViewport.frameMode().label())));
        double speed = EditorCameraController.speed();
        speedValue.setText(Component.literal(String.format("%.2f", speed)));
        if (!speedSlider.isDragging() && Math.abs(speedSlider.getValue() - speed) > 0.001) {
            speedSlider.setValue((float) speed);
        }
    }
}
