package com.norman.client.ldlib.ui;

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
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.EditorTools;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintFileFormat;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintMetadata;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintStorage;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import dev.vfyjxf.taffy.style.AlignItems;
import dev.vfyjxf.taffy.style.FlexDirection;
import dev.vfyjxf.taffy.style.TaffyDimension;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Modal LDLib2 dialogs for saving/exporting ({@code .indbp} / {@code .litematic} / vanilla {@code .nbt})
 * and browsing/importing blueprints from {@code blueprints/}, {@code schematics/}, and vanilla structures.
 */
public final class BlueprintDialog {

    private BlueprintDialog() {
    }

    /** Opens a modal dialog prompting for a blueprint name (supports Chinese IME). */
    public static void showSaveDialog(ModularUI modularUI, Runnable onSaved) {
        if (modularUI == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        boolean savePreview = ClientBlueprintPreview.isPreviewActive();
        BlockBox activeSel = !savePreview ? EditorTools.BOX_SELECT.liveDisplayBox() : null;
        boolean saveSelection = !savePreview && activeSel != null;
        boolean saveClipboard = !savePreview && !saveSelection && ClientBlueprintPreview.hasClipboard();
        if (!savePreview && !saveSelection && !saveClipboard) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请先框定选区或复制结构后再保存蓝图"));
            }
            return;
        }

        Dialog dialog = new Dialog();
        dialog.setTitle("保存 / 导出蓝图");
        dialog.width(TaffyDimension.length(300));
        dialog.darkenBackground();
        dialog.setClickOutsideClose(true);

        var body = new UIElement();
        body.layout(layout -> layout.widthPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(4));

        String infoText;
        String defaultName;
        if (savePreview) {
            infoText = String.format("来源：当前预览 %d×%d×%d · 非空气 %d 格",
                    ClientBlueprintPreview.currentSizeX(),
                    ClientBlueprintPreview.currentSizeY(),
                    ClientBlueprintPreview.currentSizeZ(),
                    ClientBlueprintPreview.clipboardBom().totalNonAirBlocks());
            defaultName = ClientBlueprintPreview.clipboardName();
        } else if (saveSelection) {
            infoText = String.format("来源：当前选区 %d×%d×%d（将从服务端导出最新选区结构）",
                    activeSel.sizeX(), activeSel.sizeY(), activeSel.sizeZ());
            defaultName = String.format("选区 %d×%d×%d",
                    activeSel.sizeX(), activeSel.sizeY(), activeSel.sizeZ());
        } else {
            infoText = String.format("来源：剪贴板 %d×%d×%d · 非空气 %d 格",
                    ClientBlueprintPreview.baseSizeX(),
                    ClientBlueprintPreview.baseSizeY(),
                    ClientBlueprintPreview.baseSizeZ(),
                    ClientBlueprintPreview.clipboardBom().totalNonAirBlocks());
            defaultName = ClientBlueprintPreview.clipboardName();
        }

        var info = AxiomTheme.label(Component.literal(infoText), AxiomTheme.TEXT_MUTED, 8.0f);
        info.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        info.layout(layout -> layout.widthPercent(100));

        AtomicReference<BlueprintFileFormat> selectedFormat =
                new AtomicReference<>(ClientBlueprintPreview.lastSaveFormat());
        var formatRow = new UIElement();
        formatRow.layout(layout -> layout.widthPercent(100).height(15).flexDirection(FlexDirection.ROW).gapAll(3));
        var fmtIndbp = formatToggleButton(".indbp");
        var fmtLite = formatToggleButton("Litematica (.litematic)");
        var fmtNbt = formatToggleButton("原版结构 (.nbt)");
        formatRow.addChildren(fmtIndbp, fmtLite, fmtNbt);

        var nameField = new TextField();
        nameField.setAnyString();
        nameField.setText(defaultName);
        nameField.layout(layout -> layout.widthPercent(100).height(16));

        Path dir = ClientBlueprintPreview.blueprintsDirectory(client);
        var pathHint = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 6.8f);
        pathHint.textStyle(style -> style.textWrap(TextWrap.WRAP).adaptiveHeight(true));
        pathHint.layout(layout -> layout.widthPercent(100));

        Runnable updateFormatUi = () -> {
            BlueprintFileFormat fmt = selectedFormat.get();
            styleFilterButton(fmtIndbp, fmt == BlueprintFileFormat.INDBP);
            styleFilterButton(fmtLite, fmt == BlueprintFileFormat.LITEMATIC);
            styleFilterButton(fmtNbt, fmt == BlueprintFileFormat.VANILLA_NBT);
            String previewFile;
            try {
                previewFile = BlueprintStorage.sanitizeName(nameField.getValue()) + fmt.extension();
            } catch (Exception ex) {
                previewFile = "<请输入有效名称>" + fmt.extension();
            }
            pathHint.setText(Component.literal("导出目标: " + dir.resolve(previewFile)));
        };
        fmtIndbp.setOnClick(e -> {
            selectedFormat.set(BlueprintFileFormat.INDBP);
            updateFormatUi.run();
        });
        fmtLite.setOnClick(e -> {
            selectedFormat.set(BlueprintFileFormat.LITEMATIC);
            updateFormatUi.run();
        });
        fmtNbt.setOnClick(e -> {
            selectedFormat.set(BlueprintFileFormat.VANILLA_NBT);
            updateFormatUi.run();
        });
        nameField.setTextResponder(ignored -> updateFormatUi.run());
        updateFormatUi.run();

        body.addChildren(info, formatRow, nameField, pathHint);
        dialog.addContent(body);

        var saveBtn = new Button();
        saveBtn.setText(Component.literal("保存 / 导出"));
        saveBtn.setFocusable(false);
        saveBtn.setOnClick(e -> {
            BlueprintFileFormat fmt = selectedFormat.get();
            boolean ok = saveSelection
                    ? ClientBlueprintPreview.requestSaveSelection(client, nameField.getValue(), fmt)
                    : ClientBlueprintPreview.saveBlueprint(client, nameField.getValue(), fmt);
            if (ok) {
                if (onSaved != null) {
                    onSaved.run();
                }
                modularUI.clearFocus();
                dialog.close();
                LdlibImeBridge.syncFocus(client);
            }
        });

        var cancelBtn = new Button();
        cancelBtn.setText(Component.literal("取消"));
        cancelBtn.setFocusable(false);
        cancelBtn.setOnClick(e -> {
            modularUI.clearFocus();
            dialog.close();
            LdlibImeBridge.syncFocus(client);
        });
        dialog.addButton(saveBtn);
        dialog.addButton(cancelBtn);

        dialog.show(modularUI);
        modularUI.requestFocus(nameField);
        LdlibImeBridge.syncFocus(client);
    }

    /** Opens a searchable blueprint browser listing {@code .indbp}, {@code .litematic}, and {@code .nbt}. */
    public static void showLoadDialog(ModularUI modularUI, Runnable onLoaded) {
        if (modularUI == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        List<BlueprintStorage.SavedEntry> entries;
        try {
            entries = BlueprintStorage.listRoots(ClientBlueprintPreview.blueprintSourceRoots(client));
        } catch (IOException e) {
            entries = List.of();
        }
        List<BlueprintStorage.SavedEntry> finalEntries = entries;

        Dialog dialog = new Dialog();
        dialog.setTitle("加载 / 导入蓝图 (.indbp / .litematic / .nbt)");
        dialog.width(TaffyDimension.length(340));
        dialog.darkenBackground();
        dialog.setClickOutsideClose(true);

        var body = new UIElement();
        body.layout(layout -> layout.widthPercent(100).flexDirection(FlexDirection.COLUMN).gapAll(4));

        AtomicReference<BlueprintFileFormat> filterFormat = new AtomicReference<>(null);
        var filterRow = new UIElement();
        filterRow.layout(layout -> layout.widthPercent(100).height(15).flexDirection(FlexDirection.ROW).gapAll(3));
        var filterAll = formatToggleButton("全部");
        var filterIndbp = formatToggleButton(".indbp");
        var filterLite = formatToggleButton(".litematic");
        var filterNbt = formatToggleButton(".nbt");
        filterRow.addChildren(filterAll, filterIndbp, filterLite, filterNbt);

        var searchField = new TextField();
        searchField.setAnyString();
        searchField.layout(layout -> layout.widthPercent(100).height(16));

        var countLabel = AxiomTheme.label(Component.empty(), AxiomTheme.TEXT_MUTED, 7.5f);
        countLabel.layout(layout -> layout.widthPercent(100));

        var list = new ScrollerView();
        list.layout(layout -> layout.widthPercent(100).height(180));
        list.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.AUTO)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .scrollerViewStyle(2));
        list.style(style -> style.backgroundTexture(AxiomTheme.fill(AxiomTheme.PANEL_DARK)));

        Runnable refresh = () -> {
            BlueprintFileFormat activeFilter = filterFormat.get();
            styleFilterButton(filterAll, activeFilter == null);
            styleFilterButton(filterIndbp, activeFilter == BlueprintFileFormat.INDBP);
            styleFilterButton(filterLite, activeFilter == BlueprintFileFormat.LITEMATIC);
            styleFilterButton(filterNbt, activeFilter == BlueprintFileFormat.VANILLA_NBT);
            populateList(
                    searchField.getValue(), activeFilter,
                    finalEntries, list, countLabel, dialog, modularUI, onLoaded, client);
        };
        filterAll.setOnClick(e -> {
            filterFormat.set(null);
            refresh.run();
        });
        filterIndbp.setOnClick(e -> {
            filterFormat.set(BlueprintFileFormat.INDBP);
            refresh.run();
        });
        filterLite.setOnClick(e -> {
            filterFormat.set(BlueprintFileFormat.LITEMATIC);
            refresh.run();
        });
        filterNbt.setOnClick(e -> {
            filterFormat.set(BlueprintFileFormat.VANILLA_NBT);
            refresh.run();
        });
        searchField.setTextResponder(ignored -> refresh.run());
        refresh.run();

        body.addChildren(filterRow, searchField, countLabel, list);
        dialog.addContent(body);

        var closeBtn = new Button();
        closeBtn.setText(Component.literal("关闭"));
        closeBtn.setFocusable(false);
        closeBtn.setOnClick(e -> {
            modularUI.clearFocus();
            dialog.close();
            LdlibImeBridge.syncFocus(client);
        });
        dialog.addButton(closeBtn);

        dialog.show(modularUI);
        modularUI.requestFocus(searchField);
        LdlibImeBridge.syncFocus(client);
    }

    private static Button formatToggleButton(String label) {
        var btn = new Button();
        btn.setText(Component.literal(label));
        btn.setFocusable(false);
        btn.layout(layout -> layout.flex(1).height(15));
        btn.textStyle(style -> style.textColor(AxiomTheme.TEXT).fontSize(7.5f));
        return btn;
    }

    private static void styleFilterButton(Button btn, boolean active) {
        btn.buttonStyle(style -> style
                .baseTexture(AxiomTheme.fill(active ? 0xFF1F6E4A : AxiomTheme.CELL))
                .hoverTexture(AxiomTheme.fill(active ? 0xFF288D5F : AxiomTheme.HEADER))
                .pressedTexture(AxiomTheme.fill(AxiomTheme.PANEL)));
    }

    private static void populateList(
            String rawQuery,
            BlueprintFileFormat filterFormat,
            List<BlueprintStorage.SavedEntry> entries,
            ScrollerView list,
            Label countLabel,
            Dialog dialog,
            ModularUI modularUI,
            Runnable onLoaded,
            Minecraft client) {
        list.clearAllScrollViewChildren();
        String q = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (BlueprintStorage.SavedEntry entry : entries) {
            if (filterFormat != null && entry.format() != filterFormat) {
                continue;
            }
            BlueprintMetadata meta = entry.metadata();
            if (!q.isEmpty()
                    && !meta.name().toLowerCase(Locale.ROOT).contains(q)
                    && !entry.fileName().toLowerCase(Locale.ROOT).contains(q)
                    && !entry.sourceTag().toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            shown++;
            var row = new Button();
            row.noText();
            row.setFocusable(false);
            row.layout(layout -> layout
                    .widthPercent(100)
                    .height(24)
                    .flexDirection(FlexDirection.COLUMN)
                    .alignItems(AlignItems.FLEX_START)
                    .paddingHorizontal(4)
                    .paddingVertical(2)
                    .gapAll(1));
            row.buttonStyle(style -> style
                    .baseTexture(AxiomTheme.fill(AxiomTheme.PANEL))
                    .hoverTexture(AxiomTheme.fill(AxiomTheme.HEADER))
                    .pressedTexture(AxiomTheme.fill(AxiomTheme.ACCENT)));

            var title = AxiomTheme.label(
                    Component.literal("[" + entry.format().badge() + "] " + meta.name()),
                    AxiomTheme.TEXT, 8.5f);
            title.textStyle(style -> style
                    .textAlignHorizontal(Horizontal.LEFT)
                    .textAlignVertical(Vertical.CENTER)
                    .textWrap(TextWrap.HIDE));
            title.layout(layout -> layout.widthPercent(100).height(9));

            var sub = AxiomTheme.label(
                    Component.literal(String.format("%s · %d×%d×%d · %.1f KB · [%s]",
                            entry.fileName(),
                            meta.sizeX(), meta.sizeY(), meta.sizeZ(),
                            entry.fileSizeBytes() / 1024.0,
                            entry.sourceTag())),
                    AxiomTheme.TEXT_MUTED, 7.0f);
            sub.textStyle(style -> style
                    .textAlignHorizontal(Horizontal.LEFT)
                    .textWrap(TextWrap.HIDE));
            sub.layout(layout -> layout.widthPercent(100).height(8));

            row.addChildren(title, sub);
            row.setOnClick(e -> {
                if (EditorTools.PLACEMENT.loadBlueprintFile(client, entry.path()) && onLoaded != null) {
                    onLoaded.run();
                }
                modularUI.clearFocus();
                dialog.close();
                LdlibImeBridge.syncFocus(client);
            });
            list.addScrollViewChild(row);
        }
        if (entries.isEmpty()) {
            countLabel.setText(Component.literal("暂无蓝图（支持 blueprints/、schematics/ 下的 .indbp / .litematic / .nbt）"));
        } else {
            countLabel.setText(Component.literal("共 " + shown + " / " + entries.size() + " 个蓝图（扫描 blueprints/ 与 schematics/）"));
        }
    }
}
