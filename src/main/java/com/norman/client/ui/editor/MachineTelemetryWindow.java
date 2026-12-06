package com.norman.client.ui.editor;

import com.norman.client.tool.ClientTelemetryManager;
import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiButton;
import com.norman.client.ui.widget.UiFloatingWindow;
import com.norman.client.ui.widget.UiItemSlot;
import com.norman.client.ui.widget.UiLabel;
import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/**
 * Non-modal draggable floating telemetry card for inspecting a machine's live energy, fluid tanks,
 * progress/recipe, and inventory slots in the 3D viewport.
 */
public final class MachineTelemetryWindow extends UiFloatingWindow {

    public static final float WIDTH = 212.0f;
    private static final float BASE_HEIGHT = 170.0f;

    private final BlockPos targetPos;
    private final UiLabel coordsLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
    private final UiButton pinButton = new UiButton();
    private final UiButton openGuiButton = new UiButton();
    private final UiBox body = UiBox.column().gap(3.0f);

    private int shownUiVersion = -1;

    public MachineTelemetryWindow(ClientTelemetryManager.WindowEntry entry, Consumer<BlockPos> onOpenMachineGui) {
        super("读取中...", entry.left, entry.top, WIDTH, BASE_HEIGHT);
        this.targetPos = entry.pos;
        setHeight(com.norman.client.ui.core.UiSize.auto());
        setOnMoved((x, y) -> ClientTelemetryManager.setPosition(targetPos, x, y));
        setOnCloseRequested(() -> ClientTelemetryManager.close(targetPos));

        pinButton.setText("钉住");
        pinButton.setWidth(28.0f);
        pinButton.setHeight(12.0f);
        pinButton.setTextScale(AxiomPalette.SCALE_SMALL);
        pinButton.setOnClick(() -> ClientTelemetryManager.togglePin(targetPos));
        headerExtras().add(pinButton);

        coordsLabel.setWidthPercent(100);
        coordsLabel.setHeight(10.0f);

        body.setWidthPercent(100);

        openGuiButton.setText("打开完整界面");
        openGuiButton.setWidthPercent(100);
        openGuiButton.setHeight(16.0f);
        openGuiButton.setTextScale(AxiomPalette.SCALE_SMALL);
        openGuiButton.setColors(AxiomPalette.CELL, AxiomPalette.HEADER, AxiomPalette.PANEL);
        openGuiButton.setOnClick(() -> {
            if (onOpenMachineGui != null) {
                onOpenMachineGui.accept(targetPos);
            }
        });

        content().addAll(coordsLabel, body, openGuiButton);
        refresh(entry);
    }

    public void refreshIfNeeded(ClientTelemetryManager.WindowEntry entry, int version) {
        if (version == shownUiVersion) {
            return;
        }
        shownUiVersion = version;
        refresh(entry);
    }

    private void refresh(ClientTelemetryManager.WindowEntry entry) {
        pinButton.setText(entry.pinned ? "已钉" : "钉住");
        pinButton.setColors(
                entry.pinned ? AxiomPalette.ACCENT : AxiomPalette.CELL,
                AxiomPalette.HEADER,
                AxiomPalette.PANEL);

        MachineTelemetry t = entry.latest;
        if (t == null) {
            setTitle("正在读取机器遥测...");
            coordsLabel.setText("坐标: " + targetPos.getX() + ", " + targetPos.getY() + ", " + targetPos.getZ());
            body.clearChildren();
            openGuiButton.setVisible(false);
            return;
        }

        setTitle(t.displayName());
        coordsLabel.setText("坐标: " + t.x() + ", " + t.y() + ", " + t.z()
                + "  ·  状态: " + (t.active() ? "运行中" : "待机"));
        openGuiButton.setVisible(t.hasGui());

        body.clearChildren();

        if (!t.recipeLabel().isEmpty()) {
            UiLabel recipe = new UiLabel("配方: " + t.recipeLabel(), AxiomPalette.TEXT, AxiomPalette.SCALE_SMALL);
            recipe.setWidthPercent(100);
            recipe.setHeight(10.0f);
            body.add(recipe);
        }

        if (t.maxProgress() > 0) {
            float ratio = Math.max(0.0f, Math.min(1.0f, (float) t.progress() / t.maxProgress()));
            body.add(progressBar(
                    "进度: " + Math.round(ratio * 100.0f) + "% (" + t.progress() + "/" + t.maxProgress() + ")",
                    ratio,
                    0xFF39A96B));
        }

        if (t.energy() != null && t.energy().capacity() > 0) {
            float ratio = Math.max(0.0f, Math.min(1.0f, (float) t.energy().stored() / t.energy().capacity()));
            body.add(progressBar(
                    "电量: " + formatCompact(t.energy().stored()) + " / "
                            + formatCompact(t.energy().capacity()) + " " + t.energy().unit(),
                    ratio,
                    0xFFE5A93B));
        }

        for (var fluid : t.fluids()) {
            float ratio = fluid.capacity() > 0
                    ? Math.max(0.0f, Math.min(1.0f, (float) fluid.amount() / fluid.capacity()))
                    : 0.0f;
            body.add(progressBar(
                    fluid.fluidName() + ": " + fluid.amount() + " / " + fluid.capacity() + " mB",
                    ratio,
                    fluid.colorArgb()));
        }

        if (!t.items().isEmpty()) {
            UiLabel itemHeader = new UiLabel(
                    "内部物品 (" + t.items().size() + " 格非空):",
                    AxiomPalette.TEXT_MUTED,
                    AxiomPalette.SCALE_SMALL);
            itemHeader.setWidthPercent(100);
            itemHeader.setHeight(9.0f);
            body.add(itemHeader);

            int shown = Math.min(18, t.items().size());
            UiBox currentRow = null;
            for (int i = 0; i < shown; i++) {
                if (i % 9 == 0) {
                    currentRow = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
                    body.add(currentRow);
                }
                var item = t.items().get(i);
                UiItemSlot slot = new UiItemSlot();
                slot.setWidth(18.0f);
                slot.setHeight(18.0f);
                Identifier id = Identifier.tryParse(item.itemId());
                var mcItem = id != null ? BuiltInRegistries.ITEM.getOptional(id).orElse(null) : null;
                if (mcItem != null) {
                    slot.setItemPayload(new ItemStack(mcItem, Math.min(99, item.count())));
                }
                slot.setTooltip(item.displayName() + " ×" + item.count());
                currentRow.add(slot);
            }
        }

        if (t.energy() == null && t.fluids().isEmpty() && t.items().isEmpty() && t.maxProgress() <= 0) {
            UiLabel empty = new UiLabel("无能量/流体/物品数据", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
            empty.setWidthPercent(100);
            empty.setHeight(10.0f);
            body.add(empty);
        }
    }

    private static UiBox progressBar(String text, float ratio, int fillColor) {
        UiBox wrapper = UiBox.column().gap(1.0f);
        wrapper.setWidthPercent(100);

        UiLabel lbl = new UiLabel(text, AxiomPalette.TEXT, AxiomPalette.SCALE_SMALL);
        lbl.setWidthPercent(100);
        lbl.setHeight(9.0f);

        UiBox track = UiBox.row().bg(0xFF1A1E24);
        track.setWidthPercent(100);
        track.setHeight(5.0f);

        UiBox fill = UiBox.row().bg(fillColor);
        fill.setWidthPercent(Math.max(0.0f, Math.min(100.0f, ratio * 100.0f)));
        fill.setHeightPercent(100);
        track.add(fill);

        wrapper.addAll(lbl, track);
        return wrapper;
    }

    private static String formatCompact(long value) {
        if (value >= 1_000_000_000L) {
            return String.format("%.2fG", value / 1_000_000_000.0);
        }
        if (value >= 1_000_000L) {
            return String.format("%.2fM", value / 1_000_000.0);
        }
        if (value >= 1_000L) {
            return String.format("%.1fk", value / 1_000.0);
        }
        return Long.toString(value);
    }
}
