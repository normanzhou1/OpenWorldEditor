package com.norman.client.ui.editor;

import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiButton;
import com.norman.client.ui.widget.UiLabel;
import com.norman.client.ui.widget.UiModalDialog;
import com.norman.openworldeditor.engine.world.BlockWriteClassifier;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Confirmation modal before large-area operations targeting high-risk blocks.
 */
public final class HighRiskConfirmModal {

    private HighRiskConfirmModal() {
    }

    public static void show(
            UiRoot root,
            String operationName,
            BlockState state,
            Runnable onConfirm) {
        if (root == null) {
            if (onConfirm != null) {
                onConfirm.run();
            }
            return;
        }
        String blockName = ModCompatRegistry.formatPaletteLabel(state, null).getString();
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        String reason = BlockWriteClassifier.describeRiskReason(state);

        UiModalDialog dialog = new UiModalDialog("高危方块填充警告", 340.0f);

        UiLabel warnLabel = new UiLabel(
                "即将执行「" + operationName + "」，目标方块属于非普通高危方块：",
                AxiomPalette.WARNING, AxiomPalette.SCALE_BODY);
        warnLabel.setWrap(true);
        warnLabel.setWidthPercent(100);

        UiLabel targetLabel = new UiLabel(
                "目标方块：" + blockName + " (" + blockId + ")",
                AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
        targetLabel.setWrap(true);
        targetLabel.setWidthPercent(100);

        UiLabel reasonLabel = new UiLabel(
                "风险原因：" + reason,
                0xFFFF8A65, AxiomPalette.SCALE_SMALL);
        reasonLabel.setWrap(true);
        reasonLabel.setWidthPercent(100);

        UiLabel tipLabel = new UiLabel(
                "大范围填充非普通方块无法走极速底层通道，可能造成严重卡顿、实体掉落或结构损坏。确认继续？",
                AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        tipLabel.setWrap(true);
        tipLabel.setWidthPercent(100);

        UiBox actions = UiBox.row().align(UiAlign.CENTER).gap(8.0f);
        actions.setWidthPercent(100);
        actions.setHeight(20.0f);

        UiButton cancelBtn = new UiButton("取消", dialog::close);
        cancelBtn.setWidthFlex(1.0f);
        cancelBtn.setHeight(20.0f);

        UiButton confirmBtn = new UiButton("确认继续执行", () -> {
            dialog.close();
            if (onConfirm != null) {
                onConfirm.run();
            }
        });
        confirmBtn.setWidthFlex(1.0f);
        confirmBtn.setHeight(20.0f);
        confirmBtn.setTextColor(0xFFFFFFFF);
        confirmBtn.setColors(AxiomPalette.DANGER, AxiomPalette.DANGER_HOVER, AxiomPalette.DANGER_PRESSED);

        actions.addAll(cancelBtn, confirmBtn);
        dialog.content().addAll(warnLabel, targetLabel, reasonLabel, tipLabel, actions);
        dialog.show(root);
    }
}
