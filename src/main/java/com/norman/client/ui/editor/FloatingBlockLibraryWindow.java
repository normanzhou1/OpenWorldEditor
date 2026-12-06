package com.norman.client.ui.editor;

import com.norman.client.EditorClientNetwork;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiButton;
import com.norman.client.ui.widget.UiFloatingWindow;
import com.norman.client.ui.widget.UiItemSlot;
import com.norman.client.ui.widget.UiLabel;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Independent draggable 54-slot floating block library window (with 36-slot creative backpack toggle).
 */
public final class FloatingBlockLibraryWindow extends UiFloatingWindow {

    private static final int COLS = 9;
    private static final int ROWS = 6;
    public static final float DEFAULT_WIDTH = 198.0f;
    public static final float DEFAULT_HEIGHT = 194.0f;

    private final UiItemSlot activeIcon = new UiItemSlot();
    private final UiLabel activeName = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_SMALL);
    private final UiButton eyedropperButton = new UiButton();
    private final UiButton backpackToggleButton = new UiButton();

    private final UiItemSlot[] slotViews = new UiItemSlot[ClientBlockPalette.QUICK_SLOT_COUNT];
    private final UiItemSlot[] bpSlots = new UiItemSlot[36];
    private final UiLabel[] bpCounts = new UiLabel[36];

    private final UiBox quickGrid;
    private final UiBox backpackGrid;

    private final Consumer<Integer> onOpenPickerForSlot;
    private boolean showBackpackMode;
    private int selectedBackpackSlot = -1;
    private int shownPaletteVersion = -1;
    private boolean shownEyedropperArmed;

    public FloatingBlockLibraryWindow(
            float initialLeft,
            float initialTop,
            Consumer<Integer> onOpenPickerForSlot,
            Runnable onRedock,
            BiConsumer<Float, Float> onMoved) {
        super("方块库 (54格)", initialLeft, initialTop, DEFAULT_WIDTH, DEFAULT_HEIGHT);
        this.onOpenPickerForSlot = onOpenPickerForSlot;
        setOnMoved(onMoved);
        setOnCloseRequested(onRedock);

        UiButton redockBtn = miniButton("停靠底部", 46.0f, onRedock);
        redockBtn.setHeight(12.0f);
        headerExtras().add(redockBtn);

        this.quickGrid = buildSlotsGrid();
        this.backpackGrid = buildBackpackGrid();
        this.backpackGrid.setVisible(false);

        content().addAll(buildActiveRow(), quickGrid, backpackGrid);
        sync(true);
    }

    private UiBox buildActiveRow() {
        UiBox box = UiBox.column().gap(2.0f);
        box.setWidthPercent(100);
        box.setHeight(34.0f);

        UiBox infoRow = UiBox.row().align(UiAlign.CENTER).gap(4.0f);
        infoRow.setWidthPercent(100);
        infoRow.setHeight(16.0f);
        activeIcon.setWidth(16.0f);
        activeIcon.setHeight(16.0f);
        activeIcon.setHitTestable(false);
        activeName.setWidthFlex(1.0f);
        activeName.setHeight(10.0f);
        infoRow.addAll(activeIcon, activeName);

        UiBox actionRow = UiBox.row().gap(4.0f);
        actionRow.setWidthPercent(100);
        actionRow.setHeight(14.0f);
        UiButton pickerBtn = miniButton("大背包", 56.0f, () -> {
            if (onOpenPickerForSlot != null) {
                onOpenPickerForSlot.accept(-1);
            }
        });
        configureMiniButton(eyedropperButton, "取色 Q", 56.0f, () -> {
            ClientBlockPalette.toggleEyedropper();
            sync(true);
        });
        configureMiniButton(backpackToggleButton, "36格背包", 60.0f, () -> {
            showBackpackMode = !showBackpackMode;
            quickGrid.setVisible(!showBackpackMode);
            backpackGrid.setVisible(showBackpackMode);
            backpackToggleButton.setText(showBackpackMode ? "54格栏" : "36格背包");
            if (showBackpackMode) {
                syncBackpackGrid();
            }
        });
        actionRow.addAll(pickerBtn, eyedropperButton, backpackToggleButton);
        box.addAll(infoRow, actionRow);
        return box;
    }

    private UiBox buildSlotsGrid() {
        UiBox grid = UiBox.column().align(UiAlign.CENTER).gap(2.0f);
        grid.setWidthPercent(100);
        grid.setHeightFlex(1.0f);

        for (int r = 0; r < ROWS; r++) {
            UiBox row = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
            for (int c = 0; c < COLS; c++) {
                final int idx = r * COLS + c;
                UiItemSlot slot = new UiItemSlot();
                slot.setWidth(18.0f);
                slot.setHeight(18.0f);
                slot.setOnLeftClick(() -> {
                    if (ClientBlockPalette.quickSlot(idx) == null) {
                        if (onOpenPickerForSlot != null) {
                            onOpenPickerForSlot.accept(idx);
                        }
                    } else {
                        ClientBlockPalette.selectQuickSlot(idx);
                        sync(true);
                    }
                });
                slot.setOnRightClick(() -> {
                    if (ClientBlockPalette.quickSlot(idx) != null) {
                        ClientBlockPalette.clearQuickSlot(idx);
                    } else {
                        ClientBlockPalette.assignQuickSlot(idx, ClientBlockPalette.selectedEntry());
                    }
                    sync(true);
                });
                slotViews[idx] = slot;
                row.add(slot);
            }
            grid.add(row);
        }
        return grid;
    }

    private UiBox buildBackpackGrid() {
        UiBox grid = UiBox.column().align(UiAlign.CENTER).gap(2.0f);
        grid.setWidthPercent(100);
        grid.setHeightFlex(1.0f);

        int[][] rowOrder = {{9, 18}, {18, 27}, {27, 36}, {0, 9}};
        for (int[] range : rowOrder) {
            UiBox row = UiBox.row().align(UiAlign.CENTER).gap(2.0f);
            for (int slotIdx = range[0]; slotIdx < range[1]; slotIdx++) {
                final int idx = slotIdx;
                UiItemSlot slot = new UiItemSlot();
                slot.setWidth(18.0f);
                slot.setHeight(18.0f);
                slot.setOnLeftClick(() -> {
                    Minecraft client = Minecraft.getInstance();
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
                    Minecraft client = Minecraft.getInstance();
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
            grid.add(row);
        }
        return grid;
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
                bpSlots[i].setTooltip("空背包槽 #" + slotNum);
            } else {
                bpSlots[i].setItemPayload(stack);
                bpCounts[i].setText(stack.getCount() > 1 ? Integer.toString(stack.getCount()) : "");
                bpSlots[i].setTooltip(stack.getHoverName().getString() + " ×" + stack.getCount() + " (右键清空)");
            }
        }
    }

    public void forceSync() {
        sync(true);
    }

    @Override
    public void onTick() {
        sync(false);
        if (showBackpackMode) {
            syncBackpackGrid();
        }
    }

    private void sync(boolean force) {
        ClientBlockPalette.ensureLoaded();
        int ver = ClientBlockPalette.version();
        boolean armed = ClientBlockPalette.isEyedropperArmed();
        if (!force && ver == shownPaletteVersion && armed == shownEyedropperArmed) {
            return;
        }
        shownPaletteVersion = ver;
        shownEyedropperArmed = armed;

        var active = ClientBlockPalette.selectedEntry();
        activeIcon.setItemPayload(EditorItemPayload.iconForEntry(active));
        activeName.setText(ModCompatRegistry.formatPaletteLabel(active.state(), active.compatTag()).getString());

        eyedropperButton.setText(armed ? "取色中" : "取色 Q");
        eyedropperButton.setColors(
                armed ? AxiomPalette.SUCCESS : AxiomPalette.CELL,
                armed ? AxiomPalette.SUCCESS_HOVER : AxiomPalette.HEADER,
                AxiomPalette.PANEL);

        int selectedSlot = ClientBlockPalette.selectedQuickSlot();
        for (int i = 0; i < ClientBlockPalette.QUICK_SLOT_COUNT; i++) {
            var entry = ClientBlockPalette.quickSlot(i);
            slotViews[i].setSelected(i == selectedSlot);
            final int slotNum = i + 1;
            if (entry == null) {
                slotViews[i].setItemPayload(null);
                slotViews[i].setTooltip("空槽位 #" + slotNum + " · 左键打开方块库 · 右键固定当前方块");
            } else {
                slotViews[i].setItemPayload(EditorItemPayload.iconForEntry(entry));
                String label = entry.state().is(Blocks.AIR)
                        ? "空气 (擦除/填充)"
                        : ModCompatRegistry.formatPaletteLabel(entry.state(), entry.compatTag()).getString();
                slotViews[i].setTooltip(label + " [#" + slotNum + " · 右键清空]");
            }
        }
    }

    private static UiButton miniButton(String text, float width, Runnable action) {
        UiButton btn = new UiButton();
        configureMiniButton(btn, text, width, action);
        return btn;
    }

    private static void configureMiniButton(UiButton btn, String text, float width, Runnable action) {
        btn.setText(text);
        btn.setWidth(width);
        btn.setHeight(14.0f);
        btn.setTextScale(AxiomPalette.SCALE_SMALL);
        btn.setColors(AxiomPalette.CELL, AxiomPalette.HEADER, AxiomPalette.PANEL);
        btn.setOnClick(action);
    }
}
