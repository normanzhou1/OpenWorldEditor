package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.norman.openworldeditor.engine.world.BlockWriteClassifier;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Confirmation dialog shown before large-area fill or planarize operations that target a
 * non-ordinary (high-risk) block such as a BlockEntity, fluid, fragile physics block, or modded
 * lifecycle block.
 */
public final class HighRiskConfirmDialog {

    private HighRiskConfirmDialog() {
    }

    public static void show(
            ModularUI modularUI,
            String operationName,
            BlockState state,
            Runnable onConfirm) {
        if (modularUI == null) {
            if (onConfirm != null) {
                onConfirm.run();
            }
            return;
        }
        String blockName = ModCompatRegistry.formatPaletteLabel(state, null).getString();
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        String reason = BlockWriteClassifier.describeRiskReason(state);

        Dialog dialog = new Dialog();
        dialog.setTitle("高危方块填充警告");
        dialog.layout(layout -> layout.width(340));

        var body = new UIElement();
        body.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(6));

        Label warnLabel = AxiomTheme.label(
                Component.literal("即将执行「" + operationName + "」，目标方块属于非普通高危方块："),
                0xFFFFB74D,
                8.5f);
        warnLabel.textStyle(style -> style.textWrap(TextWrap.WRAP));
        warnLabel.layout(layout -> layout.widthPercent(100));

        Label targetLabel = AxiomTheme.label(
                Component.literal("目标方块：" + blockName + " (" + blockId + ")"),
                AxiomTheme.TEXT,
                8.5f);
        targetLabel.textStyle(style -> style.textWrap(TextWrap.WRAP));
        targetLabel.layout(layout -> layout.widthPercent(100));

        Label reasonLabel = AxiomTheme.label(
                Component.literal("风险原因：" + reason),
                0xFFFF8A65,
                8.0f);
        reasonLabel.textStyle(style -> style.textWrap(TextWrap.WRAP));
        reasonLabel.layout(layout -> layout.widthPercent(100));

        Label tipLabel = AxiomTheme.label(
                Component.literal("大范围填充非普通方块无法走极速底层通道，可能造成严重卡顿、实体掉落或结构损坏。确认继续？"),
                AxiomTheme.TEXT_MUTED,
                7.5f);
        tipLabel.textStyle(style -> style.textWrap(TextWrap.WRAP));
        tipLabel.layout(layout -> layout.widthPercent(100));

        var actions = new UIElement();
        actions.layout(layout -> layout
                .widthPercent(100)
                .height(22)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(8));

        Button cancelBtn = new Button();
        cancelBtn.setText(Component.literal("取消"));
        cancelBtn.layout(layout -> layout.flex(1).height(20));
        cancelBtn.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(8.5f));
        cancelBtn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        cancelBtn.setOnClick(e -> dialog.close());

        Button confirmBtn = new Button();
        confirmBtn.setText(Component.literal("确认继续执行"));
        confirmBtn.layout(layout -> layout.flex(1).height(20));
        confirmBtn.textStyle(style -> style.textColor(0xFFFFFFFF).fontSize(8.5f));
        confirmBtn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(0xFFB73A2B))
                .hoverTexture(AxiomTheme.fill(0xFFD64535))
                .pressedTexture(AxiomTheme.fill(0xFF8C2A1E)));
        confirmBtn.setOnClick(e -> {
            dialog.close();
            if (onConfirm != null) {
                onConfirm.run();
            }
        });

        actions.addChildren(cancelBtn, confirmBtn);
        body.addChildren(warnLabel, targetLabel, reasonLabel, tipLabel, actions);
        dialog.addContent(body);
        dialog.show(modularUI);
    }
}
