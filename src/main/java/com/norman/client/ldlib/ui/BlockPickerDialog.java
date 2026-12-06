package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEventListener;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.WindowDragHelper;
import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.EditorClientNetwork;
import com.norman.client.ldlib.LdlibImeBridge;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.CreativeBlockCatalog;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Non-modal, draggable and resizable LDLib2 floating block/item picker featuring Minecraft
 * creative-mode category tabs, tab-scoped Chinese/ID/{@code @modid} search, an adaptive item
 * grid, right-click pinning to the 54-slot quickbar, and a live 36-slot player backpack panel.
 */
public final class BlockPickerDialog {

    private static final int MAX_RESULTS = 270;
    private static final float MIN_WIDTH = 340.0f;
    private static final float MAX_WIDTH = 760.0f;
    private static final float MIN_HEIGHT = 260.0f;
    private static final float MAX_HEIGHT = 560.0f;
    private static final float DEFAULT_WIDTH = 452.0f;
    private static final float DEFAULT_HEIGHT = 360.0f;

    private static UIElement activeWindow;
    private static Float savedLeft;
    private static Float savedTop;
    private static float savedWidth = DEFAULT_WIDTH;
    private static float savedHeight = DEFAULT_HEIGHT;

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

    /** Texture representation of {@code block}'s item, or a flat badge for air/fluid-only blocks. */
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

    /** Opens the creative-tabbed block selector over {@code modularUI}. */
    public static void show(ModularUI modularUI, Runnable onSelected) {
        showForSlot(modularUI, -1, onSelected);
    }

    /**
     * Opens the creative-tabbed block selector over {@code modularUI}, optionally targeting quickbar
     * slot {@code targetQuickSlot} ({@code -1} to use active selection).
     */
    public static void showForSlot(ModularUI modularUI, int targetQuickSlot, Runnable onSelected) {
        if (modularUI == null || modularUI.ui == null || modularUI.ui.rootElement == null) {
            return;
        }
        UIElement root = modularUI.ui.rootElement;
        if (activeWindow != null) {
            activeWindow.removeSelf();
            activeWindow = null;
        }

        Minecraft client = Minecraft.getInstance();
        List<CreativeBlockCatalog.CatalogTab> tabs = CreativeBlockCatalog.allItemTabs(client);
        String[] activeTabId = {CreativeBlockCatalog.ALL_TAB_ID};
        boolean[] blocksOnly = {targetQuickSlot >= 0};

        float rootW = Math.max(400.0f, root.getSizeWidth());
        float rootH = Math.max(300.0f, root.getSizeHeight());
        float[] windowW = {Math.max(MIN_WIDTH, Math.min(Math.min(MAX_WIDTH, rootW - 16.0f), savedWidth))};
        float[] windowH = {Math.max(MIN_HEIGHT, Math.min(Math.min(MAX_HEIGHT, rootH - 16.0f), savedHeight))};
        float initLeft = savedLeft != null
                ? Math.max(4.0f, Math.min(rootW - windowW[0] - 4.0f, savedLeft))
                : Math.max(8.0f, (rootW - windowW[0]) * 0.5f);
        float initTop = savedTop != null
                ? Math.max(4.0f, Math.min(rootH - windowH[0] - 4.0f, savedTop))
                : Math.max(8.0f, (rootH - windowH[0]) * 0.5f);
        int[] currentCols = {columnsForWidth(windowW[0])};

        var window = new UIElement();
        activeWindow = window;
        window.layout(layout -> layout
                .positionType(TaffyPosition.ABSOLUTE)
                .left(initLeft)
                .top(initTop)
                .width(windowW[0])
                .height(windowH[0])
                .flexDirection(FlexDirection.COLUMN)
                .paddingAll(4)
                .gapAll(4));
        window.style(style -> style
                .backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK))
                .zIndex(60));
        boolean[] resizing = {false};
        float[] resizeStartMouseX = {0};
        float[] resizeStartMouseY = {0};
        float[] resizeStartW = {windowW[0]};
        float[] resizeStartH = {windowH[0]};
        Runnable[] refreshRef = new Runnable[1];

        window.addEventListener(UIEvents.MOUSE_DOWN, UIEvent::stopPropagation);
        window.addEventListener(UIEvents.MOUSE_UP, ev -> {
            if (resizing[0]) {
                resizing[0] = false;
            }
            ev.stopPropagation();
        });
        window.addEventListener(UIEvents.MOUSE_WHEEL, UIEvent::stopPropagation);

        UIEventListener rootMoveListener = ev -> {
            if (!resizing[0]) {
                return;
            }
            var mcWin = Minecraft.getInstance().getWindow();
            if (mcWin != null && GLFW.glfwGetMouseButton(mcWin.handle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_PRESS) {
                resizing[0] = false;
                return;
            }
            float maxW = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, root.getSizeWidth() - window.getLayoutX() - 4.0f));
            float maxH = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, root.getSizeHeight() - window.getLayoutY() - 4.0f));
            float newW = Math.max(MIN_WIDTH, Math.min(maxW, resizeStartW[0] + (ev.x - resizeStartMouseX[0])));
            float newH = Math.max(MIN_HEIGHT, Math.min(maxH, resizeStartH[0] + (ev.y - resizeStartMouseY[0])));
            windowW[0] = newW;
            windowH[0] = newH;
            savedWidth = newW;
            savedHeight = newH;
            window.layout(layout -> layout.width(newW).height(newH));
            int nextCols = columnsForWidth(newW);
            if (nextCols != currentCols[0]) {
                currentCols[0] = nextCols;
                if (refreshRef[0] != null) {
                    refreshRef[0].run();
                }
            }
            ev.stopPropagation();
        };
        UIEventListener rootUpListener = ev -> {
            if (resizing[0]) {
                resizing[0] = false;
                ev.stopPropagation();
            }
        };
        root.addEventListener(UIEvents.MOUSE_MOVE, rootMoveListener);
        root.addEventListener(UIEvents.MOUSE_UP, rootUpListener);

        Runnable closeWindow = () -> {
            resizing[0] = false;
            root.removeEventListener(UIEvents.MOUSE_MOVE, rootMoveListener);
            root.removeEventListener(UIEvents.MOUSE_UP, rootUpListener);
            modularUI.clearFocus();
            window.removeSelf();
            if (activeWindow == window) {
                activeWindow = null;
            }
            LdlibImeBridge.syncFocus(Minecraft.getInstance());
        };

        var titleBar = new UIElement();
        titleBar.layout(layout -> layout
                .widthPercent(100)
                .height(18)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(4)
                .gapAll(4));
        titleBar.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.HEADER)));

        Label titleLabel = AxiomTheme.label(
                Component.literal(targetQuickSlot >= 0
                        ? "方块选取器 · 绑定槽位 #" + (targetQuickSlot + 1)
                        : "方块选取器 · 大背包与物品库（可拖动/右下角缩放）"),
                AxiomTheme.TEXT,
                8.0f);
        titleLabel.textStyle(style -> style.textWrap(TextWrap.HIDE));
        titleLabel.layout(layout -> layout.flex(1).height(10));

        var closeBtn = new Button();
        closeBtn.setText(Component.literal("×"));
        closeBtn.setFocusable(false);
        closeBtn.layout(layout -> layout.width(18).height(14));
        closeBtn.textStyle(style -> style.textColor(0xFFFFFFFF).fontSize(8.0f));
        closeBtn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(0xFF8C2A1E))
                .hoverTexture(AxiomTheme.fill(0xFFD64535))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        closeBtn.setOnClick(e -> closeWindow.run());
        titleBar.addChildren(titleLabel, closeBtn);
        WindowDragHelper.setDragMove(titleBar, window, e -> e.button == 0, e -> {
            savedLeft = window.getLayoutX();
            savedTop = window.getLayoutY();
        });

        var body = new UIElement();
        body.layout(layout -> layout
                .widthPercent(100)
                .flex(1)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(4));

        var tabScroller = new ScrollerView();
        tabScroller.layout(layout -> layout.widthPercent(100).height(30));
        tabScroller.scrollerStyle(style -> style
                .mode(ScrollerMode.HORIZONTAL)
                .horizontalScrollDisplay(ScrollDisplay.AUTO)
                .verticalScrollDisplay(ScrollDisplay.NEVER)
                .scrollerViewStyle(2));
        tabScroller.viewContainer.layout(layout -> layout
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(2));
        tabScroller.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.BG_TOP)));

        var searchRow = new UIElement();
        searchRow.layout(layout -> layout
                .widthPercent(100)
                .height(16)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(4));

        var searchField = new TextField();
        searchField.setAnyString();
        searchField.layout(layout -> layout.flex(1).height(16));

        var clearBtn = new Button();
        clearBtn.setText(Component.literal("清空"));
        clearBtn.setFocusable(false);
        clearBtn.layout(layout -> layout.width(34).height(16));
        clearBtn.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.5f));
        clearBtn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));

        var modeBtn = new Button();
        modeBtn.setText(Component.literal(blocksOnly[0] ? "仅方块" : "全部物品"));
        modeBtn.setFocusable(false);
        modeBtn.layout(layout -> layout.width(54).height(16));
        modeBtn.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.5f));
        modeBtn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.ACCENT))
                .hoverTexture(AxiomTheme.fill(0xFF3E95EC))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));

        searchRow.addChildren(searchField, modeBtn, clearBtn);

        var countLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.5f);
        countLabel.textStyle(style -> style.textAlignHorizontal(Horizontal.LEFT).textWrap(TextWrap.HIDE));
        countLabel.layout(layout -> layout.widthPercent(100).height(10));

        var gridScroller = new ScrollerView();
        gridScroller.layout(layout -> layout.widthPercent(100).flex(1));
        gridScroller.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.AUTO)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .scrollerViewStyle(2));
        gridScroller.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        var recentBar = new UIElement();
        recentBar.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(2));
        recentBar.addChildren(AxiomTheme.label(Component.literal("常用:"), AxiomTheme.TEXT_MUTED, 7.5f));
        List<ClientBlockPalette.PaletteEntry> quickEntries = new ArrayList<>();
        quickEntries.add(new ClientBlockPalette.PaletteEntry(Blocks.AIR.defaultBlockState(), null));
        for (ClientBlockPalette.PaletteEntry recent : ClientBlockPalette.recentEntries()) {
            if (!recent.state().isAir() && quickEntries.size() < 12) {
                quickEntries.add(recent);
            }
        }
        for (ClientBlockPalette.PaletteEntry qe : quickEntries) {
            recentBar.addChildren(quickSlot(qe, targetQuickSlot, closeWindow, onSelected));
        }

        List<Button> tabButtons = new ArrayList<>(tabs.size());
        Runnable updateTabStyles = () -> {
            for (int i = 0; i < tabs.size(); i++) {
                boolean active = tabs.get(i).id().equals(activeTabId[0]);
                int bg = active ? AxiomTheme.ACCENT : AxiomTheme.CELL;
                int hover = active ? 0xFF3E95EC : AxiomTheme.HEADER;
                tabButtons.get(i).buttonStyle(style -> style
                        .baseTexture(AxiomTheme.fill(bg))
                        .hoverTexture(AxiomTheme.fill(hover))
                        .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
            }
        };

        for (CreativeBlockCatalog.CatalogTab tab : tabs) {
            var tabBtn = new Button();
            tabBtn.noText();
            tabBtn.setFocusable(false);
            tabBtn.layout(layout -> layout
                    .height(20)
                    .flexShrink(0)
                    .paddingHorizontal(4)
                    .flexDirection(FlexDirection.ROW)
                    .alignItems(AlignItems.CENTER)
                    .gapAll(3));
            var tabIcon = new UIElement();
            tabIcon.layout(layout -> layout.width(14).height(14));
            tabIcon.style(style -> style.backgroundTexture(new ItemStackTexture(tab.iconStack())));
            String shortTitle = shorten(tab.title().getString(), 8);
            var tabLabel = AxiomTheme.label(Component.literal(shortTitle), AxiomTheme.TEXT, 7.5f);
            tabLabel.textStyle(style -> style.textWrap(TextWrap.HIDE));
            tabBtn.addChildren(tabIcon, tabLabel);
            tabBtn.style(style -> style.tooltips(
                    tab.title().copy().append(" (" + tab.items().size() + " 项)")));
            tabBtn.setOnClick(e -> {
                activeTabId[0] = tab.id();
                updateTabStyles.run();
                refreshRef[0].run();
            });
            tabButtons.add(tabBtn);
            tabScroller.addScrollViewChild(tabBtn);
        }
        updateTabStyles.run();

        refreshRef[0] = () -> populateGrid(
                client, activeTabId[0], searchField.getValue(), blocksOnly[0],
                currentCols[0], gridScroller, countLabel, targetQuickSlot, closeWindow, onSelected);

        modeBtn.setOnClick(e -> {
            blocksOnly[0] = !blocksOnly[0];
            modeBtn.setText(Component.literal(blocksOnly[0] ? "仅方块" : "全部物品"));
            refreshRef[0].run();
        });
        searchField.setTextResponder(ignored -> refreshRef[0].run());
        clearBtn.setOnClick(e -> {
            searchField.setText("");
            refreshRef[0].run();
        });
        refreshRef[0].run();

        var backpackPanel = buildPlayerBackpackPanel(client, countLabel);
        body.addChildren(tabScroller, searchRow, countLabel, gridScroller, recentBar, backpackPanel);

        var resizeGrip = AxiomTheme.label(Component.literal("◢"), AxiomTheme.TEXT_MUTED, 8.5f);
        resizeGrip.layout(layout -> layout
                .positionType(TaffyPosition.ABSOLUTE)
                .right(2)
                .bottom(1)
                .width(12)
                .height(12));
        resizeGrip.addEventListener(UIEvents.MOUSE_DOWN, ev -> {
            if (ev.button == 0) {
                resizing[0] = true;
                resizeStartMouseX[0] = ev.x;
                resizeStartMouseY[0] = ev.y;
                resizeStartW[0] = windowW[0];
                resizeStartH[0] = windowH[0];
                ev.stopPropagation();
            }
        });

        window.addChildren(titleBar, body, resizeGrip);
        root.addChildren(window);
        modularUI.requestFocus(searchField);
        LdlibImeBridge.syncFocus(Minecraft.getInstance());
    }

    private static int columnsForWidth(float width) {
        return Math.max(5, (int) ((width - 28.0f) / 46.0f));
    }

    private static UIElement quickSlot(
            ClientBlockPalette.PaletteEntry entry,
            int targetQuickSlot,
            Runnable closeWindow,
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
            applySelection(entry, targetQuickSlot, onSelected);
            closeWindow.run();
        });
        return btn;
    }

    private static void populateGrid(
            Minecraft client,
            String tabId,
            String rawQuery,
            boolean blocksOnly,
            int gridColumns,
            ScrollerView grid,
            Label countLabel,
            int targetQuickSlot,
            Runnable closeWindow,
            Runnable onSelected) {
        grid.clearAllScrollViewChildren();
        CreativeBlockCatalog.CatalogTab tab = CreativeBlockCatalog.allItemTab(client, tabId);
        String tabName = tab == null ? "全部" : tab.title().getString();
        List<CreativeBlockCatalog.CatalogItem> matches =
                CreativeBlockCatalog.searchItems(client, tabId, rawQuery, blocksOnly);
        int shown = Math.min(matches.size(), MAX_RESULTS);

        UIElement currentRow = null;
        for (int i = 0; i < shown; i++) {
            if (i % gridColumns == 0) {
                currentRow = new UIElement();
                currentRow.layout(layout -> layout
                        .widthPercent(100)
                        .height(36)
                        .flexDirection(FlexDirection.ROW)
                        .alignItems(AlignItems.CENTER)
                        .gapAll(2));
                grid.addScrollViewChild(currentRow);
            }
            currentRow.addChildren(itemTile(
                    matches.get(i), targetQuickSlot, countLabel, closeWindow, onSelected));
        }

        String suffix = matches.size() > MAX_RESULTS
                ? "（显示前 " + MAX_RESULTS + " 条）"
                : "";
        countLabel.setText(Component.literal(
                "[" + tabName + "] 找到 " + matches.size() + " 项" + suffix
                        + " · 左键选方块 / Shift+左键或非方块放入背包 · 右键固定"));
    }

    private static UIElement itemTile(
            CreativeBlockCatalog.CatalogItem entry,
            int targetQuickSlot,
            Label countLabel,
            Runnable closeWindow,
            Runnable onSelected) {
        var tile = new Button();
        tile.noText();
        tile.setFocusable(false);
        tile.layout(layout -> layout
                .width(44)
                .height(34)
                .flexDirection(FlexDirection.COLUMN)
                .alignItems(AlignItems.CENTER)
                .paddingAll(2)
                .gapAll(1));
        tile.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.PANEL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.ACCENT)));

        var icon = new UIElement();
        icon.layout(layout -> layout.width(18).height(18));
        IGuiTexture tex = entry.iconStack().isEmpty() && entry.blockOrNull() != null
                ? iconForBlock(entry.blockOrNull())
                : new ItemStackTexture(entry.iconStack());
        icon.style(style -> style.backgroundTexture(tex));

        var nameLabel = AxiomTheme.label(
                Component.literal(shorten(entry.displayName(), 6)), AxiomTheme.TEXT, 6.5f);
        nameLabel.textStyle(style -> style
                .textAlignHorizontal(Horizontal.CENTER)
                .textWrap(TextWrap.HIDE));
        nameLabel.layout(layout -> layout.widthPercent(100).height(8));

        tile.addChildren(icon, nameLabel);
        tile.style(style -> style.tooltips(
                Component.literal(entry.displayName() + "\n" + entry.registryId()
                        + (entry.blockOrNull() == null ? "\n[物品 · 点击放入玩家背包]" : "\n[方块 · 左键选用 / Shift+左键入背包]"))));

        tile.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            Minecraft client = Minecraft.getInstance();
            boolean shiftDown = client.getWindow() != null
                    && (InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_LEFT_SHIFT)
                    || InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT));
            if (event.button == 0) {
                if ((shiftDown || entry.blockOrNull() == null) && !entry.iconStack().isEmpty()) {
                    if (client.player != null && client.player.isCreative()) {
                        ItemStack give = entry.iconStack().copyWithCount(entry.iconStack().getMaxStackSize());
                        EditorClientNetwork.sendGiveItem(give);
                        countLabel.setText(Component.literal("已放入玩家背包: " + entry.displayName() + " ×" + give.getCount()));
                    } else {
                        countLabel.setText(Component.literal("仅创造模式可直接领取物品进背包"));
                    }
                    event.stopPropagation();
                    return;
                }
                if (entry.blockOrNull() != null) {
                    var paletteEntry = new ClientBlockPalette.PaletteEntry(entry.blockOrNull().defaultBlockState(), null);
                    applySelection(paletteEntry, targetQuickSlot, onSelected);
                    closeWindow.run();
                }
                event.stopPropagation();
            } else if (event.button == 1 && entry.blockOrNull() != null) {
                var paletteEntry = new ClientBlockPalette.PaletteEntry(entry.blockOrNull().defaultBlockState(), null);
                int pinnedSlot = ClientBlockPalette.pinToNextSlot(paletteEntry);
                if (onSelected != null) {
                    onSelected.run();
                }
                if (pinnedSlot >= 0) {
                    countLabel.setText(Component.literal(
                            "已将 " + entry.displayName() + " 固定到快捷栏 #" + (pinnedSlot + 1)));
                }
                event.stopPropagation();
            }
        });
        return tile;
    }

    private static UIElement buildPlayerBackpackPanel(Minecraft client, Label statusLabel) {
        var panel = new UIElement();
        panel.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .paddingAll(4)
                .gapAll(2));
        panel.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.BG_TOP)));

        var header = new UIElement();
        header.layout(layout -> layout
                .widthPercent(100)
                .height(14)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(4));
        Label title = AxiomTheme.label(
                Component.literal("玩家背包 (36格 · 左键交换 / 右键清空 · 打开机器GUI立即可用)"),
                AxiomTheme.TEXT, 7.5f);
        title.layout(layout -> layout.flex(1).height(10));

        Button clearAllBtn = new Button();
        clearAllBtn.setText(Component.literal("清空背包"));
        clearAllBtn.setFocusable(false);
        clearAllBtn.layout(layout -> layout.width(46).height(13));
        clearAllBtn.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.0f));
        clearAllBtn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        clearAllBtn.setOnClick(e -> {
            if (client.player != null && client.player.isCreative()) {
                EditorClientNetwork.sendClearBackpack();
                statusLabel.setText(Component.literal("已清空玩家背包"));
            }
        });
        header.addChildren(title, clearAllBtn);
        panel.addChildren(header);

        Button[] slotBtns = new Button[36];
        UIElement[] slotIcons = new UIElement[36];
        Label[] slotCounts = new Label[36];
        int[] selectedSlot = {-1};

        int[][] rowOrder = {{9, 18}, {18, 27}, {27, 36}, {0, 9}};
        for (int[] range : rowOrder) {
            var row = new UIElement();
            row.layout(layout -> layout
                    .widthPercent(100)
                    .height(20)
                    .flexDirection(FlexDirection.ROW)
                    .alignItems(AlignItems.CENTER)
                    .gapAll(2));
            for (int slot = range[0]; slot < range[1]; slot++) {
                final int idx = slot;
                var btn = new Button();
                btn.noText();
                btn.setFocusable(false);
                btn.layout(layout -> layout.width(18).height(18).paddingAll(1));
                var icon = new UIElement();
                icon.layout(layout -> layout.widthPercent(100).heightPercent(100));
                var cnt = AxiomTheme.label(Component.empty(), 0xFFFFFFFF, 6.5f);
                cnt.layout(layout -> layout
                        .positionType(dev.vfyjxf.taffy.style.TaffyPosition.ABSOLUTE)
                        .right(1)
                        .bottom(0));
                btn.addChildren(icon, cnt);
                btn.addEventListener(UIEvents.MOUSE_DOWN, ev -> {
                    if (client.player == null || !client.player.isCreative()) {
                        return;
                    }
                    if (ev.button == 0) {
                        if (selectedSlot[0] < 0) {
                            selectedSlot[0] = idx;
                        } else if (selectedSlot[0] == idx) {
                            selectedSlot[0] = -1;
                        } else {
                            EditorClientNetwork.sendSwapInventorySlots(selectedSlot[0], idx);
                            selectedSlot[0] = -1;
                        }
                        ev.stopPropagation();
                    } else if (ev.button == 1) {
                        EditorClientNetwork.sendClearInventorySlot(idx);
                        if (selectedSlot[0] == idx) {
                            selectedSlot[0] = -1;
                        }
                        ev.stopPropagation();
                    }
                });
                slotBtns[idx] = btn;
                slotIcons[idx] = icon;
                slotCounts[idx] = cnt;
                row.addChildren(btn);
            }
            panel.addChildren(row);
        }

        Runnable refreshBackpack = () -> {
            if (client.player == null) {
                return;
            }
            var inv = client.player.getInventory();
            for (int i = 0; i < 36; i++) {
                final int slotNum = i + 1;
                ItemStack stack = inv.getItem(i);
                boolean sel = i == selectedSlot[0];
                slotBtns[i].buttonStyle(style -> style
                        .baseTexture(AxiomTheme.fill(sel ? AxiomTheme.ACCENT : AxiomTheme.CELL))
                        .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                        .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
                if (stack.isEmpty()) {
                    slotIcons[i].style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));
                    slotCounts[i].setText(Component.empty());
                    slotBtns[i].style(style -> style.tooltips(Component.literal("空槽位 #" + slotNum)));
                } else {
                    slotIcons[i].style(style -> style.backgroundTexture(new ItemStackTexture(stack)));
                    slotCounts[i].setText(stack.getCount() > 1
                            ? Component.literal(Integer.toString(stack.getCount()))
                            : Component.empty());
                    slotBtns[i].style(style -> style.tooltips(
                            stack.getHoverName().copy().append(" ×" + stack.getCount() + " (右键清空)")));
                }
            }
        };
        refreshBackpack.run();
        panel.addEventListener(UIEvents.TICK, e -> refreshBackpack.run());
        return panel;
    }

    private static void applySelection(
            ClientBlockPalette.PaletteEntry entry,
            int targetQuickSlot,
            Runnable onSelected) {
        if (targetQuickSlot >= 0) {
            ClientBlockPalette.assignQuickSlot(targetQuickSlot, entry);
        } else {
            ClientBlockPalette.select(entry);
        }
        if (onSelected != null) {
            onSelected.run();
        }
    }

    private static String shorten(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) {
            return text == null ? "" : text;
        }
        return text.substring(0, maxChars - 1) + "…";
    }
}
