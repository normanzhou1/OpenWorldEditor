package com.norman.client.ui.editor;

import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiButton;
import com.norman.client.ui.widget.UiItemSlot;
import com.norman.client.ui.widget.UiLabel;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.world.level.block.Blocks;

import java.util.function.Consumer;

/**
 * 54-slot quickbar (3x18, collapsible to 1x18) docked beneath the 3D viewport.
 */
public final class MassiveHotbarPanel extends UiBox {

    private static final int COLS = 18;
    private static final int ROWS = 3;
    private static final float EXPANDED_HEIGHT = 60.0f;
    private static final float COLLAPSED_HEIGHT = 24.0f;

    private final UiItemSlot activeIcon = new UiItemSlot();
    private final UiLabel activeName = new UiLabel("", AxiomPalette.TEXT, AxiomPalette.SCALE_SMALL);
    private final UiButton eyedropperButton = new UiButton();
    private final UiButton collapseButton = new UiButton();

    private final UiItemSlot[] slotViews = new UiItemSlot[ClientBlockPalette.QUICK_SLOT_COUNT];
    private final UiBox[] gridRows = new UiBox[ROWS];

    private final Consumer<Integer> onOpenPickerForSlot;
    private final Runnable onDetach;

    private boolean expanded = true;
    private int shownPaletteVersion = -1;
    private boolean shownEyedropperArmed;

    public MassiveHotbarPanel(Consumer<Integer> onOpenPickerForSlot, Runnable onDetach) {
        this.onOpenPickerForSlot = onOpenPickerForSlot;
        this.onDetach = onDetach;

        setWidthPercent(100);
        setHeight(EXPANDED_HEIGHT);
        setDirection(UiDirection.ROW);
        setCrossAlign(UiAlign.CENTER);
        setPadding(UiInsets.symmetric(2.0f, 4.0f));
        setGap(6.0f);
        setBackgroundColor(AxiomPalette.BG_TOP);

        addAll(buildControlsColumn(), buildSlotsGrid());
        sync(true);
    }

    private UiBox buildControlsColumn() {
        UiBox box = UiBox.column().justify(UiAlign.CENTER).gap(2.0f);
        box.setWidth(166.0f);
        box.setHeightPercent(100);

        UiBox infoRow = UiBox.row().align(UiAlign.CENTER).gap(4.0f);
        infoRow.setWidthPercent(100);
        infoRow.setHeight(18.0f);
        activeIcon.setWidth(16.0f);
        activeIcon.setHeight(16.0f);
        activeIcon.setHitTestable(false);
        activeName.setWidthFlex(1.0f);
        activeName.setHeight(10.0f);
        infoRow.addAll(activeIcon, activeName);

        UiBox actionRow = UiBox.row().gap(2.0f);
        actionRow.setWidthPercent(100);
        actionRow.setHeight(14.0f);

        UiButton pickerBtn = miniButton("方块库", 44.0f, () -> {
            if (onOpenPickerForSlot != null) {
                onOpenPickerForSlot.accept(-1);
            }
        });
        configureMiniButton(eyedropperButton, "取色 Q", 44.0f, () -> {
            ClientBlockPalette.toggleEyedropper();
            sync(true);
        });
        configureMiniButton(collapseButton, "1行", 30.0f, this::toggleExpanded);
        UiButton detachBtn = miniButton("弹出", 36.0f, () -> {
            if (onDetach != null) {
                onDetach.run();
            }
        });
        actionRow.addAll(pickerBtn, eyedropperButton, collapseButton, detachBtn);

        box.addAll(infoRow, actionRow);
        return box;
    }

    private UiBox buildSlotsGrid() {
        UiBox grid = UiBox.column().align(UiAlign.START).gap(1.0f);
        grid.setWidthFlex(1.0f);

        for (int r = 0; r < ROWS; r++) {
            UiBox row = UiBox.row().align(UiAlign.CENTER).gap(1.0f);
            for (int c = 0; c < COLS; c++) {
                final int idx = r * COLS + c;
                UiItemSlot slot = new UiItemSlot();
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
            gridRows[r] = row;
            grid.add(row);
        }
        return grid;
    }

    private void toggleExpanded() {
        expanded = !expanded;
        setHeight(expanded ? EXPANDED_HEIGHT : COLLAPSED_HEIGHT);
        for (int r = 1; r < ROWS; r++) {
            gridRows[r].setVisible(expanded);
        }
        collapseButton.setText(expanded ? "1行" : "3行");
    }

    public void forceSync() {
        sync(true);
    }

    @Override
    public void onTick() {
        sync(false);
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
