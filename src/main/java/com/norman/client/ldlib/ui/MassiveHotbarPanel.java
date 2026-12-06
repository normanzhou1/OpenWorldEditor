package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;

/**
 * RTSbuilding-inspired 54-slot massive quickbar (3 rows × 18 columns, collapsible to 1×18) docked
 * beneath the 3D viewport for rapid block switching, eyedropper capture, palette pinning, and
 * detaching into an independent floating window.
 */
public final class MassiveHotbarPanel extends UIElement {

    private static final int COLS = 18;
    private static final int ROWS = 3;
    private static final int EXPANDED_HEIGHT = 60;
    private static final int COLLAPSED_HEIGHT = 24;

    private final UIElement activeIcon = new UIElement();
    private final Label activeName = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT, 8.0f);
    private final Button pickerButton = new Button();
    private final Button eyedropperButton = new Button();
    private final Button collapseButton = new Button();
    private final Button detachButton = new Button();
    private final Runnable onDetach;

    private final Button[] slotButtons = new Button[ClientBlockPalette.QUICK_SLOT_COUNT];
    private final UIElement[] slotIcons = new UIElement[ClientBlockPalette.QUICK_SLOT_COUNT];
    private final UIElement[] gridRows = new UIElement[ROWS];

    private boolean expanded = true;
    private int shownPaletteVersion = -1;
    private boolean shownEyedropperArmed;

    public MassiveHotbarPanel() {
        this(null);
    }

    public MassiveHotbarPanel(Runnable onDetach) {
        this.onDetach = onDetach;
        layout(layout -> layout
                .widthPercent(100)
                .height(EXPANDED_HEIGHT)
                .flexDirection(FlexDirection.ROW)
                .alignItems(AlignItems.CENTER)
                .paddingHorizontal(4)
                .paddingVertical(2)
                .gapAll(6));
        style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.BG_TOP)));

        addChildren(buildControlsColumn(), buildSlotsGrid());

        sync(true);
        addEventListener(UIEvents.TICK, event -> sync(false));
    }

    private UIElement buildControlsColumn() {
        var box = new UIElement();
        box.layout(layout -> layout
                .width(166)
                .heightPercent(100)
                .flexDirection(FlexDirection.COLUMN)
                .justifyContent(dev.vfyjxf.taffy.style.AlignContent.CENTER)
                .gapAll(2));

        var infoRow = new UIElement();
        infoRow.layout(layout -> layout
                .widthPercent(100)
                .height(18)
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
                .gapAll(2));
        configureMiniButton(pickerButton, "方块库", 44,
                () -> BlockPickerDialog.show(getModularUI(), () -> sync(true)));
        configureMiniButton(eyedropperButton, "取色 Q", 44, () -> {
            ClientBlockPalette.toggleEyedropper();
            sync(true);
        });
        configureMiniButton(collapseButton, "1行", 30, this::toggleExpanded);
        configureMiniButton(detachButton, "弹出", 36, () -> {
            if (onDetach != null) {
                onDetach.run();
            }
        });
        actionRow.addChildren(pickerButton, eyedropperButton, collapseButton, detachButton);

        box.addChildren(infoRow, actionRow);
        return box;
    }

    private UIElement buildSlotsGrid() {
        var grid = new UIElement();
        grid.layout(layout -> layout
                .flex(1)
                .flexDirection(FlexDirection.COLUMN)
                .alignItems(AlignItems.FLEX_START)
                .gapAll(1));

        for (int r = 0; r < ROWS; r++) {
            var row = new UIElement();
            row.layout(layout -> layout
                    .flexDirection(FlexDirection.ROW)
                    .alignItems(AlignItems.CENTER)
                    .gapAll(1));
            for (int c = 0; c < COLS; c++) {
                final int idx = r * COLS + c;
                var btn = new Button();
                btn.noText();
                btn.setFocusable(false);
                btn.layout(layout -> layout.width(17).height(17).paddingAll(1));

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
            gridRows[r] = row;
            grid.addChildren(row);
        }
        return grid;
    }

    private void toggleExpanded() {
        expanded = !expanded;
        layout(layout -> layout.height(expanded ? EXPANDED_HEIGHT : COLLAPSED_HEIGHT));
        for (int r = 1; r < ROWS; r++) {
            gridRows[r].setDisplay(expanded);
        }
        collapseButton.setText(Component.literal(expanded ? "1行" : "3行"));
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
