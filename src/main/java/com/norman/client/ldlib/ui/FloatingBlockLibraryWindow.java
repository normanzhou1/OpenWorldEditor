package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.WindowDragHelper;
import com.norman.client.EditorClientNetwork;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyPosition;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.function.BiConsumer;

/**
 * Non-modal, draggable independent floating block library window (6 rows × 9 columns = 54 slots)
 * that can be dragged anywhere over the editor without blocking clicks on the 3D viewport outside
 * its bounds, and redocked to the bottom of the viewport at any time.
 */
public final class FloatingBlockLibraryWindow extends UIElement {

    private static final int COLS = 9;
    private static final int ROWS = 6;
    public static final float DEFAULT_WIDTH = 194.0f;
    public static final float DEFAULT_HEIGHT = 186.0f;

    private final UIElement activeIcon = new UIElement();
    private final Label activeName = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 8.0f);
    private final Button pickerButton = new Button();
    private final Button eyedropperButton = new Button();
    private final Button backpackToggleButton = new Button();
    private final Button redockButton = new Button();

    private final Button[] slotButtons = new Button[ClientBlockPalette.QUICK_SLOT_COUNT];
    private final UIElement[] slotIcons = new UIElement[ClientBlockPalette.QUICK_SLOT_COUNT];
    private final Button[] bpButtons = new Button[36];
    private final UIElement[] bpIcons = new UIElement[36];
    private final Label[] bpCounts = new Label[36];

    private final UIElement quickGrid;
    private final UIElement backpackGrid;

    private boolean showBackpackMode;
    private int selectedBackpackSlot = -1;
    private int shownPaletteVersion = -1;
    private boolean shownEyedropperArmed;

    public FloatingBlockLibraryWindow(
            float initialLeft,
            float initialTop,
            Runnable onRedock,
            BiConsumer<Float, Float> onMoved) {
        layout(layout -> layout
                .positionType(TaffyPosition.ABSOLUTE)
                .left(initialLeft)
                .top(initialTop)
                .width(DEFAULT_WIDTH)
                .height(DEFAULT_HEIGHT)
                .flexDirection(FlexDirection.COLUMN)
                .paddingAll(4)
                .gapAll(4));
        style(style -> style
                .backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK))
                .zIndex(50));

        // Prevent clicks / wheel inside the floating window from leaking to the 3D viewport.
        addEventListener(UIEvents.MOUSE_DOWN, e -> e.stopPropagation());
        addEventListener(UIEvents.MOUSE_UP, e -> e.stopPropagation());
        addEventListener(UIEvents.MOUSE_WHEEL, e -> e.stopPropagation());

        this.quickGrid = buildSlotsGrid();
        this.backpackGrid = buildBackpackGrid();

        addChildren(
                buildTitleBar(onRedock, onMoved),
                buildActiveRow(),
                quickGrid,
                backpackGrid);
        backpackGrid.setDisplay(false);

        sync(true);
        addEventListener(UIEvents.TICK, event -> {
            sync(false);
            if (showBackpackMode) {
                syncBackpackGrid();
            }
        });
    }

    private UIElement buildTitleBar(Runnable onRedock, BiConsumer<Float, Float> onMoved) {
        var bar = new UIElement();
        bar.layout(layout -> layout
                .widthPercent(100)
                .height(18)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(4)
                .gapAll(4));
        bar.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.HEADER)));

        Label title = AxiomTheme.label(Component.literal("方块库 (54格)"), AxiomTheme.TEXT, 8.0f);
        title.layout(layout -> layout.flex(1).height(10));

        configureMiniButton(redockButton, "停靠底部", 46, () -> {
            if (onRedock != null) {
                onRedock.run();
            }
        });

        bar.addChildren(title, redockButton);
        WindowDragHelper.setDragMove(bar, this, e -> e.button == 0, e -> {
            if (onMoved != null) {
                onMoved.accept(getLayoutX(), getLayoutY());
            }
        });
        return bar;
    }

    private UIElement buildActiveRow() {
        var box = new UIElement();
        box.layout(layout -> layout
                .widthPercent(100)
                .height(34)
                .flexDirection(FlexDirection.COLUMN)
                .gapAll(2));

        var infoRow = new UIElement();
        infoRow.layout(layout -> layout
                .widthPercent(100)
                .height(16)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .gapAll(4));
        activeIcon.layout(layout -> layout.width(16).height(16));
        activeName.textStyle(style -> style.textWrap(TextWrap.HIDE));
        activeName.layout(layout -> layout.flex(1).height(10));
        infoRow.addChildren(activeIcon, activeName);

        var actionRow = new UIElement();
        actionRow.layout(layout -> layout
                .widthPercent(100)
                .height(14)
                .flexDirection(FlexDirection.ROW)
                .gapAll(4));
        configureMiniButton(pickerButton, "大背包", 56,
                () -> BlockPickerDialog.show(getModularUI(), () -> sync(true)));
        configureMiniButton(eyedropperButton, "取色 Q", 56, () -> {
            ClientBlockPalette.toggleEyedropper();
            sync(true);
        });
        configureMiniButton(backpackToggleButton, "切背包", 60, () -> {
            showBackpackMode = !showBackpackMode;
            quickGrid.setDisplay(!showBackpackMode);
            backpackGrid.setDisplay(showBackpackMode);
            backpackToggleButton.setText(Component.literal(showBackpackMode ? "54格栏" : "36格背包"));
            if (showBackpackMode) {
                syncBackpackGrid();
            }
        });
        actionRow.addChildren(pickerButton, eyedropperButton, backpackToggleButton);

        box.addChildren(infoRow, actionRow);
        return box;
    }

    private UIElement buildSlotsGrid() {
        var grid = new UIElement();
        grid.layout(layout -> layout
                .widthPercent(100)
                .flex(1)
                .flexDirection(FlexDirection.COLUMN)
                .alignItems(AlignItems.CENTER)
                .gapAll(2));

        for (int r = 0; r < ROWS; r++) {
            var row = new UIElement();
            row.layout(layout -> layout
                    .flexDirection(FlexDirection.ROW)
                    .alignItems(AlignItems.CENTER)
                    .gapAll(2));
            for (int c = 0; c < COLS; c++) {
                final int idx = r * COLS + c;
                var btn = new Button();
                btn.noText();
                btn.setFocusable(false);
                btn.layout(layout -> layout.width(18).height(18).paddingAll(1));

                var icon = new UIElement();
                icon.layout(layout -> layout.widthPercent(100).heightPercent(100));
                btn.addChildren(icon);

                btn.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                    if (event.button == 0) {
                        if (ClientBlockPalette.quickSlot(idx) == null) {
                            BlockPickerDialog.showForSlot(getModularUI(), idx, () -> sync(true));
                        } else {
                            ClientBlockPalette.selectQuickSlot(idx);
                            sync(true);
                        }
                        event.stopPropagation();
                    } else if (event.button == 1) {
                        if (ClientBlockPalette.quickSlot(idx) != null) {
                            ClientBlockPalette.clearQuickSlot(idx);
                        } else {
                            ClientBlockPalette.assignQuickSlot(idx, ClientBlockPalette.selectedEntry());
                        }
                        sync(true);
                        event.stopPropagation();
                    }
                });

                slotButtons[idx] = btn;
                slotIcons[idx] = icon;
                row.addChildren(btn);
            }
            grid.addChildren(row);
        }
        return grid;
    }

    private UIElement buildBackpackGrid() {
        var grid = new UIElement();
        grid.layout(layout -> layout
                .widthPercent(100)
                .flex(1)
                .flexDirection(FlexDirection.COLUMN)
                .alignItems(AlignItems.CENTER)
                .gapAll(2));
        int[][] rowOrder = {{9, 18}, {18, 27}, {27, 36}, {0, 9}};
        for (int[] range : rowOrder) {
            var row = new UIElement();
            row.layout(layout -> layout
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
                        .positionType(TaffyPosition.ABSOLUTE)
                        .right(1)
                        .bottom(0));
                btn.addChildren(icon, cnt);
                btn.addEventListener(UIEvents.MOUSE_DOWN, ev -> {
                    Minecraft client = Minecraft.getInstance();
                    if (client.player == null || !client.player.isCreative()) {
                        return;
                    }
                    if (ev.button == 0) {
                        if (selectedBackpackSlot < 0) {
                            selectedBackpackSlot = idx;
                        } else if (selectedBackpackSlot == idx) {
                            selectedBackpackSlot = -1;
                        } else {
                            EditorClientNetwork.sendSwapInventorySlots(selectedBackpackSlot, idx);
                            selectedBackpackSlot = -1;
                        }
                        ev.stopPropagation();
                    } else if (ev.button == 1) {
                        EditorClientNetwork.sendClearInventorySlot(idx);
                        if (selectedBackpackSlot == idx) {
                            selectedBackpackSlot = -1;
                        }
                        ev.stopPropagation();
                    }
                });
                bpButtons[idx] = btn;
                bpIcons[idx] = icon;
                bpCounts[idx] = cnt;
                row.addChildren(btn);
            }
            grid.addChildren(row);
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
            boolean sel = i == selectedBackpackSlot;
            bpButtons[i].buttonStyle(style -> style
                    .baseTexture(AxiomTheme.fill(sel ? AxiomTheme.ACCENT : AxiomTheme.CELL))
                    .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                    .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
            if (stack.isEmpty()) {
                bpIcons[i].style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));
                bpCounts[i].setText(Component.empty());
                bpButtons[i].style(style -> style.tooltips(Component.literal("空背包槽 #" + slotNum)));
            } else {
                bpIcons[i].style(style -> style.backgroundTexture(new ItemStackTexture(stack)));
                bpCounts[i].setText(stack.getCount() > 1
                        ? Component.literal(Integer.toString(stack.getCount()))
                        : Component.empty());
                bpButtons[i].style(style -> style.tooltips(
                        stack.getHoverName().copy().append(" ×" + stack.getCount() + " (右键清空)")));
            }
        }
    }

    public void forceSync() {
        sync(true);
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
        activeIcon.style(style -> style.backgroundTexture(BlockPickerDialog.iconForEntry(active)));
        activeName.setText(ModCompatRegistry.formatPaletteLabel(active.state(), active.compatTag()));

        eyedropperButton.setText(Component.literal(armed ? "取色中" : "取色 Q"));
        eyedropperButton.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(armed ? 0xFF1F6E4A : AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(armed ? 0xFF288D5F : AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));

        int selectedSlot = ClientBlockPalette.selectedQuickSlot();
        for (int i = 0; i < ClientBlockPalette.QUICK_SLOT_COUNT; i++) {
            var entry = ClientBlockPalette.quickSlot(i);
            boolean isSelected = i == selectedSlot;
            int baseColor = isSelected ? AxiomTheme.ACCENT : AxiomTheme.CELL;
            int hoverColor = isSelected ? 0xFF3E95EC : AxiomTheme.HEADER;
            slotButtons[i].buttonStyle(style -> style
                    .baseTexture(AxiomTheme.fill(baseColor))
                    .hoverTexture(AxiomTheme.fill(hoverColor))
                    .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
            final int slotNum = i + 1;
            if (entry == null) {
                slotIcons[i].style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));
                slotButtons[i].style(style -> style.tooltips(
                        Component.literal("空槽位 #" + slotNum + " · 左键打开方块库 · 右键固定当前方块")));
            } else {
                slotIcons[i].style(style -> style.backgroundTexture(BlockPickerDialog.iconForEntry(entry)));
                Component label = entry.state().is(Blocks.AIR)
                        ? Component.literal("空气 (擦除/填充)")
                        : ModCompatRegistry.formatPaletteLabel(entry.state(), entry.compatTag());
                slotButtons[i].style(style -> style.tooltips(
                        label.copy().append(" [#" + slotNum + " · 右键清空]")));
            }
        }
    }

    private static void configureMiniButton(Button btn, String text, float widthPx, Runnable action) {
        btn.setText(Component.literal(text));
        btn.setFocusable(false);
        btn.layout(layout -> layout.width(widthPx).height(14));
        btn.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.5f));
        btn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
        btn.setOnClick(e -> action.run());
    }
}
