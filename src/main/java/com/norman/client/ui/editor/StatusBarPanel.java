package com.norman.client.ui.editor;

import com.norman.client.history.ClientHistoryManager;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientIrregularSelection;
import com.norman.client.tool.EditorTools;
import com.norman.client.tool.PlacementTool;
import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiLabel;
import com.norman.client.ui.widget.UiSlider;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;

/**
 * Bottom status bar: live tool hints on the left, camera speed slider on the right.
 */
public class StatusBarPanel extends UiBox {

    private static final float SPEED_MIN = 1.0f;
    private static final float SPEED_MAX = 64.0f;

    private final UiLabel left = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
    private final UiLabel speedValue = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
    private final UiSlider speedSlider = new UiSlider();

    public StatusBarPanel() {
        setWidthPercent(100);
        setHeightPercent(100);
        setDirection(UiDirection.ROW);
        setCrossAlign(UiAlign.CENTER);
        setPadding(UiInsets.symmetric(0.0f, 6.0f));
        setGap(6.0f);
        setBackgroundColor(AxiomPalette.PANEL_DARK);

        left.setWidthFlex(1.0f);
        left.setHeightPercent(100);

        UiBox controls = UiBox.row().align(UiAlign.CENTER).gap(4.0f);
        controls.setHeightPercent(100);

        UiLabel caption = new UiLabel("速度", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        caption.setWidth(24.0f);
        caption.setHeightPercent(100);

        speedSlider.setWidth(130.0f);
        speedSlider.setHeight(10.0f);
        speedSlider.setRange(SPEED_MIN, SPEED_MAX);
        speedSlider.setStep(0.04f);
        speedSlider.setValue((float) EditorCameraController.speed());
        speedSlider.setOnChanged(EditorCameraController::setSpeed);

        speedValue.setWidth(42.0f);
        speedValue.setHeightPercent(100);
        speedValue.setHorizontalAlign(UiAlign.END);

        controls.addAll(caption, speedSlider, speedValue);
        addAll(left, controls);

        refresh();
    }

    @Override
    public void onTick() {
        refresh();
    }

    private void refresh() {
        UiRoot root = findRoot();
        String baseHint = root != null && root.platform() != null
                ? root.platform().translate(EditorTools.active().statusHintKey())
                : EditorTools.active().statusHintKey();
        StringBuilder sb = new StringBuilder();

        if (ClientBlockPalette.isEyedropperArmed()) {
            sb.append("取色器激活：左键点击视口内方块进行采样");
        } else if (ClientHistoryManager.isServerBusy()) {
            sb.append("正在执行世界编辑事务...");
        } else if (ClientBlueprintPreview.isCoarseStage()) {
            String modeName = ClientBlueprintPreview.isMoveMode() ? "[移动·粗调]" : "[放置·粗调]";
            String snap = ClientBlueprintPreview.isCoarseAirMode()
                    ? String.format("浮空 %d 格(X恢复吸附)", Math.round(ClientBlueprintPreview.coarseAirDistance()))
                    : "贴合地面/基准(Ctrl+滚轮浮空)";
            sb.append(modeName).append(" · 移动鼠标定位 · ").append(snap)
                    .append(" · R/F旋转镜像 · 左键确定位置 · Esc取消");
        } else if (ClientBlueprintPreview.isFineTuneStage()) {
            String modeName = ClientBlueprintPreview.isMoveMode() ? "[移动·微调]" : "[放置·微调]";
            sb.append(modeName).append(" · 拖动中心/三色轴/绿环微调 · Ctrl+Z回粗调 · Enter确认 · Esc取消");
        } else {
            sb.append(baseHint);
            if (EditorTools.active() == EditorTools.BOX_SELECT && EditorTools.BOX_SELECT.isAirTargetMode()) {
                long dist = Math.round(EditorTools.BOX_SELECT.airTargetDistance());
                sb.append("    ·    浮空选点: ").append(dist).append(" 格");
            } else if (EditorTools.active() == EditorTools.FOUNDATION) {
                String prefix = EditorTools.FOUNDATION.isPickingDatumY() ? "吸取高度中 · " : "";
                sb.append("    ·    ").append(prefix).append("基准平面 Y=").append(EditorTools.FOUNDATION.datumY());
            } else if (EditorTools.active() == EditorTools.PLACEMENT) {
                var p = EditorTools.PLACEMENT;
                if (p.isEraseModeActive()) {
                    String eraseLabel = p.eraseMode() == PlacementTool.EraseMode.CHAIN_ERASE
                            ? "[连锁擦除 左Shift+Ctrl+右键]"
                            : "[擦除模式 Ctrl+右键]";
                    String countStr = p.totalEraseCount() > 0
                            ? " · 标红 " + p.totalEraseCount() + " 格"
                            : " · 指向待擦除方块";
                    sb.append("    ·    ").append(eraseLabel).append(countStr);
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
                    sb.append("    ·    ").append(modeStr).append(' ').append(snap).append(stroke).append(conflict);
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
                sb.append("    ·    ").append(snap).append(" · ").append(r.bendOrder().displayName()).append(chain);
            } else if (EditorTools.active() == EditorTools.FRUSTUM_SELECT) {
                if (EditorTools.FOUNDATION.isGridVisible()) {
                    sb.append("    ·    基准平面 Y=").append(EditorTools.FOUNDATION.datumY());
                } else {
                    sb.append("    ·    请先开启基准平面");
                }
            } else if (EditorTools.active() == EditorTools.MAGIC_SELECT) {
                var m = EditorTools.MAGIC_SELECT;
                sb.append("    ·    ").append(m.includeDiagonals() ? "26邻接(含对角)" : "6邻接")
                        .append(" · 半径").append(m.maxHorizontalRadius()).append("格");
            }
            if (ClientIrregularSelection.isPresent()) {
                sb.append("    ·    已选 ").append(ClientIrregularSelection.size()).append(" 格(不规则)");
            } else if (EditorTools.BOX_SELECT.isSelectionLocked()) {
                sb.append("    ·    选区已固定 (Enter解锁 / Esc取消)");
            }
        }
        sb.append("    ·    ").append(EditorViewport.frameMode().label());
        left.setText(sb.toString());

        double speed = EditorCameraController.speed();
        speedValue.setText(String.format("%.2f", speed));
        if (!speedSlider.isDragging() && Math.abs(speedSlider.value() - speed) > 0.001) {
            speedSlider.setValue((float) speed);
        }
    }
}
