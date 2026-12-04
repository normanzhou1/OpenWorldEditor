package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Dialog;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.norman.client.ldlib.LdlibImeBridge;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyDimension;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modal LDLib2 block search dialog matching localized block names or registry IDs across all
 * registered vanilla and modded blocks.
 */
public final class BlockPickerDialog {

    private static final int MAX_RESULTS = 120;

    private BlockPickerDialog() {
    }

    /** Texture representation of {@code entry}, honoring mod compat icons (e.g. stamped pipes). */
    public static IGuiTexture iconForEntry(ClientBlockPalette.PaletteEntry entry) {
        if (entry == null) {
            return AxiomTheme.fill(0xFF1A1E24);
        }
        ItemStack compatStack = ModCompatRegistry.formatPaletteIcon(entry.state(), entry.compatTag());
        if (!compatStack.isEmpty()) {
            return new ItemStackTexture(compatStack);
        }
        return iconForBlock(entry.state().getBlock());
    }

    /** Texture representation of {@code state}'s block item, or a labeled flat badge for air/fluids. */
    public static IGuiTexture iconForBlock(Block block) {
        if (block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR) {
            return AxiomTheme.fill(0xFF1A1E24);
        }
        Item item = block.asItem();
        if (item != Items.AIR) {
            return new ItemStackTexture(new ItemStack(item));
        }
        return AxiomTheme.fill(0xFF2D3C4E);
    }

    /** Opens the searchable block selector over {@code modularUI}. */
    public static void show(ModularUI modularUI, Runnable onSelected) {
        if (modularUI == null) {
            return;
        }
        Dialog dialog = new Dialog();
        dialog.setTitle("选择目标方块");
        dialog.width(TaffyDimension.length(320));
        dialog.darkenBackground();
        dialog.setClickOutsideClose(true);

        var body = new UIElement();
        body.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(4));

        var searchField = new TextField();
        searchField.setAnyString();
        searchField.layout(layout -> layout.widthPercent(100).height(16));

        var countLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.5f);
        countLabel.layout(layout -> layout.widthPercent(100));

        var quickBar = new UIElement();
        quickBar.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(2));
        quickBar.addChildren(AxiomTheme.label(Component.literal("常用:"), AxiomTheme.TEXT_MUTED, 8.0f));
        List<ClientBlockPalette.PaletteEntry> quickEntries = new ArrayList<>();
        quickEntries.add(new ClientBlockPalette.PaletteEntry(Blocks.AIR.defaultBlockState(), null));
        for (ClientBlockPalette.PaletteEntry recent : ClientBlockPalette.recentEntries()) {
            if (!recent.state().isAir() && quickEntries.size() < 7) {
                quickEntries.add(recent);
            }
        }
        for (ClientBlockPalette.PaletteEntry qe : quickEntries) {
            quickBar.addChildren(quickSlot(qe, dialog, modularUI, onSelected));
        }

        var list = new ScrollerView();
        list.layout(layout -> layout.widthPercent(100).height(200));
        list.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.AUTO)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .scrollerViewStyle(2));
        list.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        Runnable[] refreshRef = new Runnable[1];
        refreshRef[0] = () -> populateResults(
                searchField.getValue(), list, countLabel, dialog, modularUI, onSelected);

        searchField.setTextResponder(ignored -> refreshRef[0].run());
        refreshRef[0].run();

        body.addChildren(searchField, quickBar, countLabel, list);
        dialog.addContent(body);

        var closeBtn = new Button();
        closeBtn.setText(Component.literal("关闭"));
        closeBtn.setFocusable(false);
        closeBtn.setOnClick(e -> {
            modularUI.clearFocus();
            dialog.close();
            LdlibImeBridge.syncFocus(Minecraft.getInstance());
        });
        dialog.addButton(closeBtn);

        dialog.show(modularUI);
        modularUI.requestFocus(searchField);
        LdlibImeBridge.syncFocus(Minecraft.getInstance());
    }

    private static UIElement quickSlot(
            ClientBlockPalette.PaletteEntry entry,
            Dialog dialog,
            ModularUI modularUI,
            Runnable onSelected) {
        var btn = new Button();
        btn.noText();
        btn.setFocusable(false);
        btn.layout(layout -> layout.width(18).height(18).paddingAll(1));
        btn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        var icon = new UIElement();
        icon.layout(layout -> layout.widthPercent(100).heightPercent(100));
        icon.style(style -> style.backgroundTexture(iconForEntry(entry)));
        btn.addChildren(icon);
        btn.style(style -> style.tooltips(
                ModCompatRegistry.formatPaletteLabel(entry.state(), entry.compatTag())));
        btn.setOnClick(e -> {
            ClientBlockPalette.select(entry);
            if (onSelected != null) {
                onSelected.run();
            }
            modularUI.clearFocus();
            dialog.close();
            LdlibImeBridge.syncFocus(Minecraft.getInstance());
        });
        return btn;
    }

    private static void populateResults(
            String rawQuery,
            ScrollerView list,
            Label countLabel,
            Dialog dialog,
            ModularUI modularUI,
            Runnable onSelected) {
        list.clearAllScrollViewChildren();
        String query = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        int matches = 0;
        int shown = 0;

        for (Block block : BuiltInRegistries.BLOCK) {
            Identifier key = BuiltInRegistries.BLOCK.getKey(block);
            String id = key.toString();
            String name = block.getName().getString();
            if (!query.isEmpty()
                    && !id.toLowerCase(Locale.ROOT).contains(query)
                    && !name.toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            matches++;
            if (shown < MAX_RESULTS) {
                list.addScrollViewChild(blockRow(block, name, id, dialog, modularUI, onSelected));
                shown++;
            }
        }
        if (matches > MAX_RESULTS) {
            countLabel.setText(Component.literal("找到 " + matches + " 个方块（显示前 " + MAX_RESULTS + " 条，请继续输入关键词）"));
        } else {
            countLabel.setText(Component.literal("找到 " + matches + " 个方块"));
        }
    }

    private static UIElement blockRow(
            Block block,
            String name,
            String id,
            Dialog dialog,
            ModularUI modularUI,
            Runnable onSelected) {
        var row = new Button();
        row.noText();
        row.setFocusable(false);
        row.layout(layout -> layout
                .widthPercent(100)
                .height(22)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(4)
                .gapAll(5));
        row.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.PANEL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.ACCENT)));

        var icon = new UIElement();
        icon.layout(layout -> layout.width(16).height(16));
        icon.style(style -> style.backgroundTexture(iconForBlock(block)));

        var labels = new UIElement();
        labels.layout(layout -> layout
                .flex(1)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(1));

        var nameLabel = AxiomTheme.label(Component.literal(name), AxiomTheme.TEXT, 8.5f);
        nameLabel.textStyle(style -> style
                .textAlignHorizontal(Horizontal.LEFT)
                .textAlignVertical(Vertical.CENTER)
                .textWrap(TextWrap.HIDE));
        nameLabel.layout(layout -> layout.widthPercent(100).height(9));

        var idLabel = AxiomTheme.label(Component.literal(id), AxiomTheme.TEXT_MUTED, 7.0f);
        idLabel.textStyle(style -> style
                .textAlignHorizontal(Horizontal.LEFT)
                .textWrap(TextWrap.HIDE));
        idLabel.layout(layout -> layout.widthPercent(100).height(8));

        labels.addChildren(nameLabel, idLabel);
        row.addChildren(icon, labels);
        row.setOnClick(e -> {
            ClientBlockPalette.select(block.defaultBlockState());
            if (onSelected != null) {
                onSelected.run();
            }
            modularUI.clearFocus();
            dialog.close();
            LdlibImeBridge.syncFocus(Minecraft.getInstance());
        });
        return row;
    }
}
