package com.norman.client.ui.editor;

import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientIrregularSelection;
import com.norman.client.tool.EditorTools;
import com.norman.client.ui.core.UiAlign;
import com.norman.client.ui.core.UiDirection;
import com.norman.client.ui.core.UiInsets;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.widget.AxiomPalette;
import com.norman.client.ui.widget.UiBox;
import com.norman.client.ui.widget.UiButton;
import com.norman.client.ui.widget.UiLabel;
import com.norman.client.ui.widget.UiModalDialog;
import com.norman.client.ui.widget.UiScrollView;
import com.norman.client.ui.widget.UiTextInput;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintFileFormat;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintMetadata;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintStorage;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Modal dialogs for saving/exporting (.indbp/.litematic/.nbt) and browsing/loading blueprints.
 */
public final class BlueprintModal {

    private BlueprintModal() {
    }

    public static void showSaveDialog(UiRoot root, Runnable onSaved) {
        if (root == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        boolean savePreview = ClientBlueprintPreview.isPreviewActive();
        BlockBox activeSel = !savePreview ? EditorTools.BOX_SELECT.liveDisplayBox() : null;
        boolean saveIrregular = !savePreview && activeSel == null && ClientIrregularSelection.isPresent();
        boolean saveSelection = !savePreview && (activeSel != null || saveIrregular);
        boolean saveClipboard = !savePreview && !saveSelection && ClientBlueprintPreview.hasClipboard();
        if (!savePreview && !saveSelection && !saveClipboard) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请先框定选区或复制结构后再保存蓝图"));
            }
            return;
        }

        UiModalDialog dialog = new UiModalDialog("保存 / 导出蓝图", 310.0f);

        String infoText;
        String defaultName;
        if (savePreview) {
            infoText = String.format("来源：当前预览 %d×%d×%d · 非空气 %d 格",
                    ClientBlueprintPreview.currentSizeX(),
                    ClientBlueprintPreview.currentSizeY(),
                    ClientBlueprintPreview.currentSizeZ(),
                    ClientBlueprintPreview.clipboardBom().totalNonAirBlocks());
            defaultName = ClientBlueprintPreview.clipboardName();
        } else if (saveIrregular) {
            BlockBox ib = ClientIrregularSelection.bounds();
            infoText = String.format("来源：不规则选区 %d 格 · 外接 %d×%d×%d",
                    ClientIrregularSelection.size(), ib.sizeX(), ib.sizeY(), ib.sizeZ());
            defaultName = String.format("不规则选区 %d格", ClientIrregularSelection.size());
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

        UiLabel info = new UiLabel(infoText, AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        info.setWrap(true);
        info.setWidthPercent(100);

        AtomicReference<BlueprintFileFormat> selectedFormat =
                new AtomicReference<>(ClientBlueprintPreview.lastSaveFormat());
        UiBox formatRow = UiBox.row().gap(3.0f);
        formatRow.setWidthPercent(100);
        formatRow.setHeight(15.0f);
        UiButton fmtIndbp = formatToggleButton(".indbp");
        UiButton fmtLite = formatToggleButton("Litematica (.litematic)");
        UiButton fmtNbt = formatToggleButton("原版结构 (.nbt)");
        formatRow.addAll(fmtIndbp, fmtLite, fmtNbt);

        UiTextInput nameField = new UiTextInput();
        nameField.setText(defaultName);
        nameField.setWidthPercent(100);
        nameField.setHeight(16.0f);

        Path dir = ClientBlueprintPreview.blueprintsDirectory(client);
        UiLabel pathHint = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        pathHint.setWrap(true);
        pathHint.setWidthPercent(100);

        Runnable updateFormatUi = () -> {
            BlueprintFileFormat fmt = selectedFormat.get();
            styleFilterButton(fmtIndbp, fmt == BlueprintFileFormat.INDBP);
            styleFilterButton(fmtLite, fmt == BlueprintFileFormat.LITEMATIC);
            styleFilterButton(fmtNbt, fmt == BlueprintFileFormat.VANILLA_NBT);
            String previewFile;
            try {
                previewFile = BlueprintStorage.sanitizeName(nameField.text()) + fmt.extension();
            } catch (Exception ex) {
                previewFile = "<请输入有效名称>" + fmt.extension();
            }
            pathHint.setText("导出目标: " + dir.resolve(previewFile));
        };
        fmtIndbp.setOnClick(() -> {
            selectedFormat.set(BlueprintFileFormat.INDBP);
            updateFormatUi.run();
        });
        fmtLite.setOnClick(() -> {
            selectedFormat.set(BlueprintFileFormat.LITEMATIC);
            updateFormatUi.run();
        });
        fmtNbt.setOnClick(() -> {
            selectedFormat.set(BlueprintFileFormat.VANILLA_NBT);
            updateFormatUi.run();
        });
        nameField.setOnChanged(ignored -> updateFormatUi.run());
        updateFormatUi.run();

        UiBox actions = UiBox.row().gap(6.0f);
        actions.setWidthPercent(100);
        actions.setHeight(18.0f);

        UiButton saveBtn = new UiButton("保存 / 导出", () -> {
            BlueprintFileFormat fmt = selectedFormat.get();
            boolean ok = saveSelection
                    ? ClientBlueprintPreview.requestSaveSelection(client, nameField.text(), fmt)
                    : ClientBlueprintPreview.saveBlueprint(client, nameField.text(), fmt);
            if (ok) {
                if (onSaved != null) {
                    onSaved.run();
                }
                dialog.close();
            }
        });
        saveBtn.setWidthFlex(1.0f);
        saveBtn.setHeight(18.0f);
        saveBtn.setColors(AxiomPalette.ACCENT, AxiomPalette.ACCENT_HOVER, AxiomPalette.PANEL);

        UiButton cancelBtn = new UiButton("取消", dialog::close);
        cancelBtn.setWidthFlex(1.0f);
        cancelBtn.setHeight(18.0f);

        actions.addAll(saveBtn, cancelBtn);
        dialog.content().addAll(info, formatRow, nameField, pathHint, actions);
        dialog.show(root);
        root.setFocusedNode(nameField);
    }

    public static void showLoadDialog(UiRoot root, Runnable onLoaded) {
        if (root == null) {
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

        UiModalDialog dialog = new UiModalDialog("加载 / 导入蓝图 (.indbp / .litematic / .nbt)", 350.0f);

        AtomicReference<BlueprintFileFormat> filterFormat = new AtomicReference<>(null);
        UiBox filterRow = UiBox.row().gap(3.0f);
        filterRow.setWidthPercent(100);
        filterRow.setHeight(15.0f);
        UiButton filterAll = formatToggleButton("全部");
        UiButton filterIndbp = formatToggleButton(".indbp");
        UiButton filterLite = formatToggleButton(".litematic");
        UiButton filterNbt = formatToggleButton(".nbt");
        filterRow.addAll(filterAll, filterIndbp, filterLite, filterNbt);

        UiTextInput searchField = new UiTextInput();
        searchField.setWidthPercent(100);
        searchField.setHeight(16.0f);
        searchField.setPlaceholder("搜索蓝图名称或来源...");

        UiLabel countLabel = new UiLabel("", AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
        countLabel.setWidthPercent(100);
        countLabel.setHeight(10.0f);

        UiScrollView list = new UiScrollView();
        list.setWidthPercent(100);
        list.setHeight(180.0f);
        list.setBackgroundColor(AxiomPalette.PANEL_DARK);
        list.content().setGap(2.0f);
        list.content().setPadding(UiInsets.all(2.0f));

        Runnable refresh = () -> {
            BlueprintFileFormat activeFilter = filterFormat.get();
            styleFilterButton(filterAll, activeFilter == null);
            styleFilterButton(filterIndbp, activeFilter == BlueprintFileFormat.INDBP);
            styleFilterButton(filterLite, activeFilter == BlueprintFileFormat.LITEMATIC);
            styleFilterButton(filterNbt, activeFilter == BlueprintFileFormat.VANILLA_NBT);
            populateList(searchField.text(), activeFilter, finalEntries, list, countLabel, dialog, onLoaded, client);
        };
        filterAll.setOnClick(() -> {
            filterFormat.set(null);
            refresh.run();
        });
        filterIndbp.setOnClick(() -> {
            filterFormat.set(BlueprintFileFormat.INDBP);
            refresh.run();
        });
        filterLite.setOnClick(() -> {
            filterFormat.set(BlueprintFileFormat.LITEMATIC);
            refresh.run();
        });
        filterNbt.setOnClick(() -> {
            filterFormat.set(BlueprintFileFormat.VANILLA_NBT);
            refresh.run();
        });
        searchField.setOnChanged(ignored -> refresh.run());
        refresh.run();

        UiButton closeBtn = new UiButton("关闭", dialog::close);
        closeBtn.setWidthPercent(100);
        closeBtn.setHeight(18.0f);

        dialog.content().addAll(filterRow, searchField, countLabel, list, closeBtn);
        dialog.show(root);
        root.setFocusedNode(searchField);
    }

    private static UiButton formatToggleButton(String label) {
        UiButton btn = new UiButton(label, null);
        btn.setWidthFlex(1.0f);
        btn.setHeight(15.0f);
        btn.setTextScale(AxiomPalette.SCALE_SMALL);
        return btn;
    }

    private static void styleFilterButton(UiButton btn, boolean active) {
        btn.setColors(
                active ? AxiomPalette.SUCCESS : AxiomPalette.CELL,
                active ? AxiomPalette.SUCCESS_HOVER : AxiomPalette.HEADER,
                AxiomPalette.PANEL);
    }

    private static void populateList(
            String rawQuery,
            BlueprintFileFormat filterFormat,
            List<BlueprintStorage.SavedEntry> entries,
            UiScrollView list,
            UiLabel countLabel,
            UiModalDialog dialog,
            Runnable onLoaded,
            Minecraft client) {
        list.content().clearChildren();
        list.scrollToTop();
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
            UiButton row = new UiButton();
            row.setWidthPercent(100);
            row.setHeight(24.0f);
            row.setDirection(UiDirection.COLUMN);
            row.setCrossAlign(UiAlign.START);
            row.setPadding(UiInsets.symmetric(2.0f, 4.0f));
            row.setGap(1.0f);
            row.setColors(AxiomPalette.PANEL, AxiomPalette.HEADER, AxiomPalette.ACCENT);

            UiLabel title = new UiLabel("[" + entry.format().badge() + "] " + meta.name(),
                    AxiomPalette.TEXT, AxiomPalette.SCALE_BODY);
            title.setWidthPercent(100);
            title.setHeight(10.0f);

            UiLabel sub = new UiLabel(
                    String.format("%s · %d×%d×%d · %.1f KB · [%s]",
                            entry.fileName(),
                            meta.sizeX(), meta.sizeY(), meta.sizeZ(),
                            entry.fileSizeBytes() / 1024.0,
                            entry.sourceTag()),
                    AxiomPalette.TEXT_MUTED, AxiomPalette.SCALE_SMALL);
            sub.setWidthPercent(100);
            sub.setHeight(9.0f);

            row.addAll(title, sub);
            row.setOnClick(() -> {
                if (EditorTools.PLACEMENT.loadBlueprintFile(client, entry.path()) && onLoaded != null) {
                    onLoaded.run();
                }
                dialog.close();
            });
            list.content().add(row);
        }
        if (entries.isEmpty()) {
            countLabel.setText("暂无蓝图（支持 blueprints/、schematics/ 下的 .indbp / .litematic / .nbt）");
        } else {
            countLabel.setText("共 " + shown + " / " + entries.size() + " 个蓝图（扫描 blueprints/ 与 schematics/）");
        }
    }
}
