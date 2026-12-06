package com.norman.client.ui.editor;

import com.norman.client.EditorClientNetwork;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.CreativeBlockCatalog;
import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiButton;
import com.norman.client.ui.widget.UiFloatingWindow;
import com.norman.client.ui.widget.UiItemSlot;
import com.norman.client.ui.widget.UiLabel;
import com.norman.client.ui.widget.UiScrollView;
import com.norman.client.ui.widget.UiTextInput;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

/**
 * Non-modal, draggable & resizable floating block & item library window with category tabs,
 * live search, adaptive grid columns, quickbar binding, and 36-slot player backpack management.
 */
public final class BlockPickerWindow extends UiFloatingWindow {

    private static final int MAX_RESULTS = 240;
    private static final float MIN_WIDTH = 340.0f;
    private static final float MAX_WIDTH = 760.0f;
    private static final float MIN_HEIGHT = 260.0f;
    private static final float MAX_HEIGHT = 560.0f;

    private static Float savedLeft;
    private static Float savedTop;
    private static float savedWidth = 440.0f;
    private static float savedHeight = 360.0f;

    private static BlockPickerWindow activeWindow;

    private final int targetQuickSlot;
    private final Runnable onSelected;
    private final UiLabel countLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
    private final UiScrollView gridScroller = new UiScrollView();
    private final UiTextInput searchField = new UiTextInput();

    private String activeTabId = CreativeBlockCatalog.ALL_TAB_ID;
    private boolean blocksOnly;
    private int currentCols;

    private final UiItemSlot[] bpSlots = new UiItemSlot[36];
    private final UiLabel[] bpCounts = new UiLabel[36];
    private int selectedBackpackSlot = -1;

    private BlockPickerWindow(UiRoot root, int targetQuickSlot, Runnable onSelected) {
        super(targetQuickSlot >= 0
                        ? "方块选取器 · 绑定槽位 #" + (targetQuickSlot + 1)
                        : "方块选取器 · 大背包与物品库（可拖动/右下角缩放）",
                initialLeft(root),
                initialTop(root),
                clampedWidth(root),
                clampedHeight(root));
        this.targetQuickSlot = targetQuickSlot;
        this.onSelected = onSelected;
        this.blocksOnly = targetQuickSlot >= 0;
        this.currentCols = columnsForWidth(clampedWidth(root));

        setResizable(true, MIN_WIDTH, MAX_WIDTH, MIN_HEIGHT, MAX_HEIGHT);
        setOnMoved((x, y) -> {
            savedLeft = x;
            savedTop = y;
        });
        setOnResized((w, h) -> {
            savedWidth = w;
            savedHeight = h;
            int nextCols = columnsForWidth(w);
            if (nextCols != currentCols) {
                currentCols = nextCols;
                populateGrid();
            }
        });
        setOnCloseRequested(() -> closeWindow(root));

        buildBody();
    }

    public static void show(UiRoot root, int targetQuickSlot, Runnable onSelected) {
        if (root == null) {
            return;
        }
        if (activeWindow != null) {
            root.removeFloatingWindow(activeWindow);
            activeWindow = null;
        }
        BlockPickerWindow win = new BlockPickerWindow(root, targetQuickSlot, onSelected);
        activeWindow = win;
        root.addFloatingWindow(win);
        root.setFocusedNode(win.searchField);
    }

    private static void closeWindow(UiRoot root) {
        if (activeWindow != null) {
            root.removeFloatingWindow(activeWindow);
            activeWindow = null;
        }
    }

    private static float clampedWidth(UiRoot root) {
        float rw = Math.max(400.0f, root.screenWidth());
        return Math.max(MIN_WIDTH, Math.min(Math.min(MAX_WIDTH, rw - 16.0f), savedWidth));
    }

    private static float clampedHeight(UiRoot root) {
        float rh = Math.max(300.0f, root.screenHeight());
        return Math.max(MIN_HEIGHT, Math.min(Math.min(MAX_HEIGHT, rh - 16.0f), savedHeight));
    }

    private static float initialLeft(UiRoot root) {
        float rw = Math.max(400.0f, root.screenWidth());
        float w = clampedWidth(root);
        return savedLeft != null
                ? Math.max(4.0f, Math.min(rw - w - 4.0f, savedLeft))
                : Math.max(8.0f, (rw - w) * 0.5f);
    }

    private static float initialTop(UiRoot root) {
        float rh = Math.max(300.0f, root.screenHeight());
        float h = clampedHeight(root);
        return savedTop != null
                ? Math.max(4.0f, Math.min(rh - h - 4.0f, savedTop))
                : Math.max(8.0f, (rh - h) * 0.5f);
    }

    private static int columnsForWidth(float width) {
        return Math.max(5, (int) ((width - 28.0f) / 46.0f));
    }

    private void buildBody() {
        Minecraft client = Minecraft.getInstance();
        List<CreativeBlockCatalog.CatalogTab> tabs = CreativeBlockCatalog.allItemTabs(client);

        UiScrollView tabScroller = new UiScrollView();
        tabScroller.setWidthPercent(100);
        tabScroller.setHeight(36.0f);
        tabScroller.setBackgroundColor(AxiomPalette.BG_TOP);

        UiBox tabsFlow = UiBox.column().gap(2.0f).pad(2.0f);
        tabsFlow.setWidthPercent(100);
        List<UiButton> tabButtons = new ArrayList<>(tabs.size());
        Runnable updateTabStyles = () -> {
            for (int i = 0; i < tabs.size(); i++) {
                boolean active = tabs.get(i).id().equals(activeTabId);
                tabButtons.get(i).setColors(
                        active ? AxiomPalette.ACCENT : AxiomPalette.CELL,
                        active ? AxiomPalette.ACCENT_HOVER : AxiomPalette.HEADER,
                        AxiomPalette.PANEL);
            }
        };

        UiBox tabRow = null;
        for (int i = 0; i < tabs.size(); i++) {
            if (i % 6 == 0) {
                tabRow = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
                tabRow.setWidthPercent(100);
                tabsFlow.add(tabRow);
            }
            CreativeBlockCatalog.CatalogTab tab = tabs.get(i);
            UiButton tabBtn = new UiButton(shorten(tab.title().getString(), 7), null);
            tabBtn.setWidthFlex(1.0f);
            tabBtn.setHeight(15.0f);
            tabBtn.setTextScale(AxiomPalette.SCALE_SMALL);
            tabBtn.setTooltip(tab.title().getString() + " (" + tab.items().size() + " 项)");
            tabBtn.setOnClick(() -> {
                activeTabId = tab.id();
                updateTabStyles.run();
                populateGrid();
            });
            tabButtons.add(tabBtn);
            tabRow.add(tabBtn);
        }
        tabScroller.content().add(tabsFlow);
        updateTabStyles.run();

        UiBox searchRow = UiBox.row().align(UiAlign.CENTER).gap(4.0f);
        searchRow.setWidthPercent(100);
        searchRow.setHeight(16.0f);

        searchField.setWidthFlex(1.0f);
        searchField.setHeight(16.0f);
        searchField.setPlaceholder("搜索方块 / 物品 / 模组ID...");
        searchField.setOnChanged(ignored -> populateGrid());

        UiButton modeBtn = new UiButton(blocksOnly ? "仅方块" : "全部物品", null);
        modeBtn.setWidth(56.0f);
        modeBtn.setHeight(16.0f);
        modeBtn.setTextScale(AxiomPalette.SCALE_SMALL);
        modeBtn.setColors(AxiomPalette.ACCENT, AxiomPalette.ACCENT_HOVER, AxiomPalette.PANEL);
        modeBtn.setOnClick(() -> {
            blocksOnly = !blocksOnly;
            modeBtn.setText(blocksOnly ? "仅方块" : "全部物品");
            populateGrid();
        });

        UiButton clearBtn = new UiButton("清空", () -> {
            searchField.setText("");
            populateGrid();
        });
        clearBtn.setWidth(36.0f);
        clearBtn.setHeight(16.0f);
        clearBtn.setTextScale(AxiomPalette.SCALE_SMALL);
        clearBtn.setColors(AxiomPalette.CELL, AxiomPalette.HEADER, AxiomPalette.PANEL);

        searchRow.addAll(searchField, modeBtn, clearBtn);

        countLabel.setWidthPercent(100);
        countLabel.setHeight(10.0f);

        gridScroller.setWidthPercent(100);
        gridScroller.setHeightFlex(1.0f);
        gridScroller.setBackgroundColor(AxiomPalette.PANEL_DARK);
        gridScroller.content().setGap(2.0f);
        gridScroller.content().setPadding(UiInsets.all(2.0f));

        UiBox recentBar = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
        recentBar.setWidthPercent(100);
        recentBar.setHeight(18.0f);
        UiLabel recentLbl = new UiLabel("常用:", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        recentLbl.setWidth(28.0f);
        recentBar.add(recentLbl);

        List<ClientBlockPalette.PaletteEntry> quickEntries = new ArrayList<>();
        quickEntries.add(new ClientBlockPalette.PaletteEntry(Blocks.AIR.defaultBlockState(), null));
        for (ClientBlockPalette.PaletteEntry recent : ClientBlockPalette.recentEntries()) {
            if (!recent.state().isAir() && quickEntries.size() < 12) {
                quickEntries.add(recent);
            }
        }
        for (ClientBlockPalette.PaletteEntry qe : quickEntries) {
            UiItemSlot qs = new UiItemSlot();
            qs.setWidth(17.0f);
            qs.setHeight(17.0f);
            qs.setItemPayload(EditorItemPayload.iconForEntry(qe));
            qs.setTooltip(ModCompatRegistry.formatPaletteLabel(qe.state(), qe.compatTag()).getString());
            qs.setOnLeftClick(() -> {
                applySelection(qe);
                closeWindow(findRoot());
            });
            recentBar.add(qs);
        }

        UiBox backpackPanel = buildPlayerBackpackPanel(client);
        content().addAll(tabScroller, searchRow, countLabel, gridScroller, recentBar, backpackPanel);

        populateGrid();
        syncBackpackGrid();
    }

    private void populateGrid() {
        Minecraft client = Minecraft.getInstance();
        gridScroller.content().clearChildren();
        gridScroller.scrollToTop();

        CreativeBlockCatalog.CatalogTab tab = CreativeBlockCatalog.allItemTab(client, activeTabId);
        String tabName = tab == null ? "全部" : tab.title().getString();
        List<CreativeBlockCatalog.CatalogItem> matches =
                CreativeBlockCatalog.searchItems(client, activeTabId, searchField.text(), blocksOnly);
        int shown = Math.min(matches.size(), MAX_RESULTS);

        UiBox currentRow = null;
        for (int i = 0; i < shown; i++) {
            if (i % currentCols == 0) {
                currentRow = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
                currentRow.setWidthPercent(100);
                currentRow.setHeight(36.0f);
                gridScroller.content().add(currentRow);
            }
            currentRow.add(itemTile(matches.get(i)));
        }

        String suffix = matches.size() > MAX_RESULTS ? "（显示前 " + MAX_RESULTS + " 条）" : "";
        countLabel.setText("[" + tabName + "] 找到 " + matches.size() + " 项" + suffix
                + " · 左键选方块 / Shift+左键或非方块放入背包 · 右键固定");
    }

    private UiButton itemTile(CreativeBlockCatalog.CatalogItem entry) {
        UiButton tile = new UiButton();
        tile.setWidth(44.0f);
        tile.setHeight(34.0f);
        tile.setDirection(UiDirection.COLUMN);
        tile.setCrossAlign(UiAlign.CENTER);
        tile.setPadding(UiInsets.all(2.0f));
        tile.setGap(1.0f);
        tile.setColors(AxiomPalette.PANEL, AxiomPalette.HEADER, AxiomPalette.ACCENT);
        tile.setTooltip(entry.displayName() + "\n" + entry.registryId()
                + (entry.blockOrNull() == null ? "\n[物品 · 点击放入玩家背包]" : "\n[方块 · 左键选用 / Shift+左键入背包]"));

        UiItemSlot icon = new UiItemSlot();
        icon.setWidth(18.0f);
        icon.setHeight(18.0f);
        icon.setHitTestable(false);
        ItemStack stack = entry.iconStack().isEmpty() && entry.blockOrNull() != null
                ? EditorItemPayload.iconForBlock(entry.blockOrNull())
                : entry.iconStack();
        icon.setItemPayload(stack);

        UiLabel nameLabel = new UiLabel(shorten(entry.displayName(), 6), AxiomPalette.TEXT, 0.78f);
        nameLabel.setWidthPercent(100);
        nameLabel.setHeight(9.0f);
        nameLabel.setHorizontalAlign(UiAlign.CENTER);

        tile.addAll(icon, nameLabel);
        tile.setOnClick(() -> {
            Minecraft client = Minecraft.getInstance();
            boolean shiftDown = UiKeyCodes.hasShift(tile.lastModifiers());
            if ((shiftDown || entry.blockOrNull() == null) && !entry.iconStack().isEmpty()) {
                if (client.player != null && client.player.isCreative()) {
                    ItemStack give = entry.iconStack().copyWithCount(entry.iconStack().getMaxStackSize());
                    EditorClientNetwork.sendGiveItem(give);
                    countLabel.setText("已放入玩家背包: " + entry.displayName() + " ×" + give.getCount());
                } else {
                    countLabel.setText("仅创造模式可直接领取物品进背包");
                }
                return;
            }
            if (entry.blockOrNull() != null) {
                var paletteEntry = new ClientBlockPalette.PaletteEntry(entry.blockOrNull().defaultBlockState(), null);
                applySelection(paletteEntry);
                closeWindow(findRoot());
            }
        });
        tile.setOnRightClick(() -> {
            if (entry.blockOrNull() == null) {
                return;
            }
            var paletteEntry = new ClientBlockPalette.PaletteEntry(entry.blockOrNull().defaultBlockState(), null);
            int pinnedSlot = ClientBlockPalette.pinToNextSlot(paletteEntry);
            if (onSelected != null) {
                onSelected.run();
            }
            if (pinnedSlot >= 0) {
                countLabel.setText("已将 " + entry.displayName() + " 固定到快捷栏 #" + (pinnedSlot + 1));
            }
        });
        return tile;
    }

    private UiBox buildPlayerBackpackPanel(Minecraft client) {
        UiBox panel = UiBox.column().pad(3.0f).gap(2.0f).bg(AxiomPalette.BG_TOP);
        panel.setWidthPercent(100);

        UiBox header = UiBox.row().align(UiAlign.CENTER).gap(4.0f);
        header.setWidthPercent(100);
        header.setHeight(14.0f);
        UiLabel title = new UiLabel("玩家背包 (36格 · 左键交换 / 右键清空 · 打开机器GUI立即可用)",
                AxiomPalette.TEXT, AxiomPalette.SCALE_SMALL);
        title.setWidthFlex(1.0f);

        UiButton clearAllBtn = new UiButton("清空背包", () -> {
            if (client.player != null && client.player.isCreative()) {
                EditorClientNetwork.sendClearBackpack();
                countLabel.setText("已清空玩家背包");
            }
        });
        clearAllBtn.setWidth(48.0f);
        clearAllBtn.setHeight(13.0f);
        clearAllBtn.setTextScale(AxiomPalette.SCALE_SMALL);
        clearAllBtn.setColors(AxiomPalette.CELL, AxiomPalette.HEADER, AxiomPalette.PANEL);
        header.addAll(title, clearAllBtn);
        panel.add(header);

        int[][] rowOrder = {{9, 18}, {18, 27}, {27, 36}, {0, 9}};
        for (int[] range : rowOrder) {
            UiBox row = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
            row.setWidthPercent(100);
            row.setHeight(19.0f);
            for (int slotIdx = range[0]; slotIdx < range[1]; slotIdx++) {
                final int idx = slotIdx;
                UiItemSlot slot = new UiItemSlot();
                slot.setWidth(18.0f);
                slot.setHeight(18.0f);
                slot.setOnLeftClick(() -> {
                    if (client.player == null || !client.player.isCreative()) {
                        return;
                    }
                    if (selectedBackpackSlot < 0) {
                        selectedBackpackSlot = idx;
                    } else if (selectedBackpackSlot == idx) {
                        selectedBackpackSlot = -1;
                    } else {
                        EditorClientNetwork.sendSwapInventorySlots(selectedBackpackSlot, idx);
                        selectedBackpackSlot = -1;
                    }
                });
                slot.setOnRightClick(() -> {
                    if (client.player == null || !client.player.isCreative()) {
                        return;
                    }
                    EditorClientNetwork.sendClearInventorySlot(idx);
                    if (selectedBackpackSlot == idx) {
                        selectedBackpackSlot = -1;
                    }
                });

                UiLabel cnt = new UiLabel("", 0xFFFFFFFF, 0.75f);
                cnt.setShadow(true);
                cnt.setAbsolutePos(2.0f, 8.0f);
                cnt.setWidth(15.0f);
                cnt.setHeight(9.0f);
                cnt.setHorizontalAlign(UiAlign.END);
                slot.add(cnt);

                bpSlots[idx] = slot;
                bpCounts[idx] = cnt;
                row.add(slot);
            }
            panel.add(row);
        }
        return panel;
    }

    @Override
    public void onTick() {
        syncBackpackGrid();
    }

    private void syncBackpackGrid() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        var inv = client.player.getInventory();
        for (int i = 0; i < 36; i++) {
            final int slotNum = i + 1;
            ItemStack stack = inv.getItem(i);
            bpSlots[i].setSelected(i == selectedBackpackSlot);
            if (stack.isEmpty()) {
                bpSlots[i].setItemPayload(null);
                bpCounts[i].setText("");
                bpSlots[i].setTooltip("空槽位 #" + slotNum);
            } else {
                bpSlots[i].setItemPayload(stack);
                bpCounts[i].setText(stack.getCount() > 1 ? Integer.toString(stack.getCount()) : "");
                bpSlots[i].setTooltip(stack.getHoverName().getString() + " ×" + stack.getCount() + " (右键清空)");
            }
        }
    }

    private void applySelection(ClientBlockPalette.PaletteEntry entry) {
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
