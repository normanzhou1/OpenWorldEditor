package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.WindowDragHelper;
import com.norman.client.ldlib.EditorSession;
import com.norman.client.tool.ClientTelemetryManager;
import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Non-modal draggable LDLib2 floating telemetry card for inspecting a machine's live energy,
 * fluid tanks, progress/recipe, and inventory slots in the 3D viewport, with a one-click button
 * to temporarily suspend the editor and open the machine's full native GUI.
 */
public final class MachineTelemetryWindow extends UIElement {

    public static final float WIDTH = 208.0f;

    private final BlockPos targetPos;
    private final Label titleLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 8.0f);
    private final Label coordsLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.0f);
    private final Button pinButton = new Button();
    private final Button openGuiButton = new Button();
    private final Button closeButton = new Button();
    private final UIElement body = new UIElement();

    private int shownUiVersion = -1;

    public MachineTelemetryWindow(ClientTelemetryManager.WindowEntry entry) {
        this.targetPos = entry.pos;
        layout(layout -> layout
                .positionType(TaffyPosition.ABSOLUTE)
                .left(entry.left)
                .top(entry.top)
                .width(WIDTH)
                .flexDirection(FlexDirection.COLUMN)
                .paddingAll(4)
                .gapAll(3));
        style(style -> style
                .backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK))
                .zIndex(60));

        addEventListener(UIEvents.MOUSE_DOWN, e -> e.stopPropagation());
        addEventListener(UIEvents.MOUSE_UP, e -> e.stopPropagation());
        addEventListener(UIEvents.MOUSE_WHEEL, e -> e.stopPropagation());

        addChildren(buildTitleBar(), coordsLabel, body, openGuiButton);
        body.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(3));

        configureButton(openGuiButton, "打开完整界面", 100, true, () ->
                EditorSession.openMachineGui(Minecraft.getInstance(), targetPos));

        refresh(entry);
    }

    private UIElement buildTitleBar() {
        var bar = new UIElement();
        bar.layout(layout -> layout
                .widthPercent(100)
                .height(16)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(4)
                .gapAll(3));
        bar.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.HEADER)));

        titleLabel.textStyle(style -> style.textWrap(TextWrap.HIDE));
        titleLabel.layout(layout -> layout.flex(1).height(10));

        configureButton(pinButton, "钉住", 28, false, () -> ClientTelemetryManager.togglePin(targetPos));
        configureButton(closeButton, "×", 14, false, () -> ClientTelemetryManager.close(targetPos));

        bar.addChildren(titleLabel, pinButton, closeButton);
        WindowDragHelper.setDragMove(bar, this, e -> e.button == 0, e ->
                ClientTelemetryManager.setPosition(targetPos, getLayoutX(), getLayoutY()));
        return bar;
    }

    public void refreshIfNeeded(ClientTelemetryManager.WindowEntry entry, int version) {
        if (version == shownUiVersion) {
            return;
        }
        shownUiVersion = version;
        refresh(entry);
    }

    private void refresh(ClientTelemetryManager.WindowEntry entry) {
        pinButton.setText(Component.literal(entry.pinned ? "已钉" : "钉住"));
        pinButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(entry.pinned ? AxiomTheme.ACCENT : AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));

        MachineTelemetry t = entry.latest;
        if (t == null) {
            titleLabel.setText(Component.literal("正在读取机器遥测..."));
            coordsLabel.setText(Component.literal("坐标: " + targetPos.getX() + ", " + targetPos.getY() + ", " + targetPos.getZ()));
            body.clearAllChildren();
            openGuiButton.setDisplay(false);
            return;
        }

        titleLabel.setText(Component.literal(t.displayName()));
        coordsLabel.setText(Component.literal(
                "坐标: " + t.x() + ", " + t.y() + ", " + t.z()
                        + "  ·  状态: " + (t.active() ? "运行中" : "待机")));
        openGuiButton.setDisplay(t.hasGui());

        body.clearAllChildren();

        if (!t.recipeLabel().isEmpty()) {
            Label recipe = AxiomTheme.label(Component.literal("配方: " + t.recipeLabel()), AxiomTheme.TEXT, 7.5f);
            recipe.textStyle(style -> style.textWrap(TextWrap.HIDE));
            recipe.layout(layout -> layout.widthPercent(100).height(10));
            body.addChildren(recipe);
        }

        if (t.maxProgress() > 0) {
            float ratio = Math.max(0.0f, Math.min(1.0f, (float) t.progress() / t.maxProgress()));
            body.addChildren(progressBar(
                    "进度: " + Math.round(ratio * 100.0f) + "% (" + t.progress() + "/" + t.maxProgress() + ")",
                    ratio,
                    0xFF39A96B));
        }

        if (t.energy() != null && t.energy().capacity() > 0) {
            float ratio = Math.max(0.0f, Math.min(1.0f, (float) t.energy().stored() / t.energy().capacity()));
            body.addChildren(progressBar(
                    "电量: " + formatCompact(t.energy().stored()) + " / "
                            + formatCompact(t.energy().capacity()) + " " + t.energy().unit(),
                    ratio,
                    0xFFE5A93B));
        }

        for (var fluid : t.fluids()) {
            float ratio = fluid.capacity() > 0
                    ? Math.max(0.0f, Math.min(1.0f, (float) fluid.amount() / fluid.capacity()))
                    : 0.0f;
            body.addChildren(progressBar(
                    fluid.fluidName() + ": " + fluid.amount() + " / " + fluid.capacity() + " mB",
                    ratio,
                    fluid.colorArgb()));
        }

        if (!t.items().isEmpty()) {
            Label itemHeader = AxiomTheme.label(
                    Component.literal("内部物品 (" + t.items().size() + " 格非空):"),
                    AxiomTheme.TEXT_MUTED,
                    7.0f);
            itemHeader.layout(layout -> layout.widthPercent(100).height(9));
            body.addChildren(itemHeader);

            var grid = new UIElement();
            grid.layout(layout -> layout
                    .widthPercent(100)
                    .flexDirection(FlexDirection.ROW)
                    .flexWrap(dev.vfyjxf.taffy.style.FlexWrap.WRAP)
                    .gapAll(2));
            int shown = 0;
            for (var item : t.items()) {
                if (shown >= 18) {
                    break;
                }
                var cell = new UIElement();
                cell.layout(layout -> layout.width(18).height(18).paddingAll(1));
                Identifier id = Identifier.tryParse(item.itemId());
                var mcItem = id != null ? BuiltInRegistries.ITEM.getOptional(id).orElse(null) : null;
                if (mcItem != null) {
                    cell.style(style -> style
                            .backgroundTexture(new com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture(
                                    new ItemStack(mcItem, Math.min(99, item.count()))))
                            .tooltips(Component.literal(item.displayName() + " ×" + item.count())));
                } else {
                    cell.style(style -> style
                            .backgroundTexture(AxiomTheme.fill(AxiomTheme.CELL))
                            .tooltips(Component.literal(item.displayName() + " ×" + item.count())));
                }
                grid.addChildren(cell);
                shown++;
            }
            body.addChildren(grid);
        }

        if (t.energy() == null && t.fluids().isEmpty() && t.items().isEmpty() && t.maxProgress() <= 0) {
            Label empty = AxiomTheme.label(Component.literal("无能量/流体/物品数据"), AxiomTheme.TEXT_MUTED, 7.5f);
            empty.layout(layout -> layout.widthPercent(100).height(10));
            body.addChildren(empty);
        }
    }

    private static UIElement progressBar(String text, float ratio, int fillColor) {
        var wrapper = new UIElement();
        wrapper.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(1));

        Label lbl = AxiomTheme.label(Component.literal(text), AxiomTheme.TEXT, 7.0f);
        lbl.textStyle(style -> style.textWrap(TextWrap.HIDE));
        lbl.layout(layout -> layout.widthPercent(100).height(9));

        var track = new UIElement();
        track.layout(layout -> layout.widthPercent(100).height(5));
        track.style(style -> style.backgroundTexture(AxiomTheme.fill(0xFF1A1E24)));

        var fill = new UIElement();
        fill.layout(layout -> layout.widthPercent(ratio * 100.0f).heightPercent(100));
        fill.style(style -> style.backgroundTexture(AxiomTheme.fill(fillColor)));
        track.addChildren(fill);

        wrapper.addChildren(lbl, track);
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

    private static void configureButton(Button btn, String text, float width, boolean fullWidth, Runnable onClick) {
        btn.setText(Component.literal(text));
        btn.setFocusable(false);
        btn.layout(layout -> {
            if (fullWidth) {
                layout.widthPercent(100).height(16);
            } else {
                layout.width(width).height(13);
            }
        });
        btn.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.5f));
        btn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        btn.setOnClick(e -> onClick.run());
    }
}
