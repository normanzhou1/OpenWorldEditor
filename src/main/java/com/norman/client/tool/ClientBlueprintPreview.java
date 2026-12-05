package com.norman.client.tool;

import com.norman.client.EditorClientNetwork;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.viewport.BlueprintPreviewMesh;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorViewport;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.blueprint.Blueprint;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintCodec;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintFileFormat;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintMetadata;
import com.norman.openworldeditor.engine.core.blueprint.BlueprintStorage;
import com.norman.openworldeditor.engine.core.blueprint.BomCalculator;
import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.camera.EditorCamera;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.selection.SelectionGizmoMath;
import com.norman.openworldeditor.engine.core.selection.TransformGizmoMath;
import com.norman.openworldeditor.engine.core.volume.HorizontalTransform;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import com.norman.openworldeditor.engine.world.BlockStateTransformHelper;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import com.norman.openworldeditor.network.protocol.ClipboardCapturePayload;
import com.norman.openworldeditor.network.protocol.ClipboardSyncPayload;
import com.norman.openworldeditor.network.protocol.SelectionStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Client-side controller for the active clipboard, 16³ ghost block preview, Axiom-style 3D
 * Move/Rotate gizmo, and {@code .indbp} save/load flow.
 */
public final class ClientBlueprintPreview {

    public enum PostCaptureAction {
        NONE,
        MIRROR_X,
        MIRROR_Z,
        ROTATE_CW
    }

    private static int syncTransferId = -1;
    private static int syncChunkCount;
    private static byte[][] syncChunks;
    private static int syncReceived;
    private static int syncTotalBytes;

    private static Blueprint clipboardBlueprint;
    private static PalettedVolume<BlockState, CompoundTag> baseVolume;
    private static BomCalculator.Bom clipboardBom = new BomCalculator.Bom(List.of(), 0);
    private static String clipboardName = "";
    private static boolean hasClipboard;

    private static boolean previewActive;
    private static boolean moveMode;
    private static boolean pasteAir;
    private static boolean keepExisting;
    private static boolean smartCopy;
    private static int originX;
    private static int originY;
    private static int originZ;
    private static HorizontalTransform transform = HorizontalTransform.IDENTITY;

    private static PostCaptureAction pendingPostCaptureAction = PostCaptureAction.NONE;
    private static String pendingExportName;
    private static BlueprintFileFormat pendingExportFormat = BlueprintFileFormat.INDBP;
    private static BlueprintFileFormat lastSaveFormat = BlueprintFileFormat.INDBP;

    private static PalettedVolume<BlockState, CompoundTag> transformedCacheSource;
    private static HorizontalTransform transformedCacheTx;
    private static BlueprintPreviewMesh cachedMesh;
    private static int uiVersion;

    // 3D Move / Rotate Gizmo state
    private static boolean hoveredCenter;
    private static SelectionGizmoMath.Axis hoveredAxis;
    private static boolean hoveredRotateRing;
    private static boolean draggingCenter;
    private static SelectionGizmoMath.Axis draggingAxis;
    private static boolean draggingRotateRing;
    private static double dragStartT;
    private static int dragStartOriginX;
    private static int dragStartOriginY;
    private static int dragStartOriginZ;
    private static double[] dragCenter;
    private static double[] dragPlaneNormal;
    private static double[] dragStartHit;
    private static double dragStartAngle;
    private static int dragAppliedTurns;

    private ClientBlueprintPreview() {
    }

    public static int uiVersion() {
        return uiVersion;
    }

    public static boolean hasClipboard() {
        return hasClipboard && baseVolume != null;
    }

    public static boolean isPreviewActive() {
        return previewActive && hasClipboard();
    }

    public static String clipboardName() {
        return clipboardName;
    }

    public static BomCalculator.Bom clipboardBom() {
        return clipboardBom;
    }

    public static boolean isMoveMode() {
        return moveMode;
    }

    public static boolean isPasteAir() {
        return pasteAir;
    }

    public static void togglePasteAir() {
        pasteAir = !pasteAir;
        uiVersion++;
    }

    public static boolean isKeepExisting() {
        return keepExisting;
    }

    public static void toggleKeepExisting() {
        keepExisting = !keepExisting;
        uiVersion++;
    }

    public static boolean isSmartCopy() {
        return smartCopy;
    }

    public static void toggleSmartCopy() {
        smartCopy = !smartCopy;
        uiVersion++;
    }

    public static HorizontalTransform transform() {
        return transform;
    }

    public static int originX() {
        return originX;
    }

    public static int originY() {
        return originY;
    }

    public static int originZ() {
        return originZ;
    }

    public static int baseSizeX() {
        return baseVolume == null ? 0 : baseVolume.sizeX();
    }

    public static int baseSizeY() {
        return baseVolume == null ? 0 : baseVolume.sizeY();
    }

    public static int baseSizeZ() {
        return baseVolume == null ? 0 : baseVolume.sizeZ();
    }

    public static int currentSizeX() {
        return baseVolume == null ? 0 : transform.transformedSizeX(baseVolume.sizeX(), baseVolume.sizeZ());
    }

    public static int currentSizeY() {
        return baseVolume == null ? 0 : baseVolume.sizeY();
    }

    public static int currentSizeZ() {
        return baseVolume == null ? 0 : transform.transformedSizeZ(baseVolume.sizeX(), baseVolume.sizeZ());
    }

    public static boolean isHoveredCenter() {
        return hoveredCenter;
    }

    public static SelectionGizmoMath.Axis hoveredAxis() {
        return hoveredAxis;
    }

    public static boolean isHoveredRotateRing() {
        return hoveredRotateRing;
    }

    public static boolean isDraggingCenter() {
        return draggingCenter;
    }

    public static SelectionGizmoMath.Axis draggingAxis() {
        return draggingAxis;
    }

    public static boolean isDraggingRotateRing() {
        return draggingRotateRing;
    }

    public static boolean isDraggingGizmo() {
        return draggingCenter || draggingAxis != null || draggingRotateRing;
    }

    /** Directory {@code <gameDir>/openworldeditor/blueprints} where exported files live. */
    public static Path blueprintsDirectory(Minecraft client) {
        return client.gameDirectory.toPath().resolve("openworldeditor").resolve("blueprints");
    }

    /** Directory {@code <gameDir>/schematics} used by Litematica. */
    public static Path litematicaDirectory(Minecraft client) {
        return client.gameDirectory.toPath().resolve("schematics");
    }

    /** Multi-root list scanned when opening the blueprint import/load dialog. */
    public static List<BlueprintStorage.SourceRoot> blueprintSourceRoots(Minecraft client) {
        List<BlueprintStorage.SourceRoot> roots = new ArrayList<>();
        roots.add(new BlueprintStorage.SourceRoot(blueprintsDirectory(client), "蓝图库", 2));
        roots.add(new BlueprintStorage.SourceRoot(litematicaDirectory(client), "schematics", 3));
        Path savesDir = client.gameDirectory.toPath().resolve("saves");
        if (Files.isDirectory(savesDir)) {
            try (Stream<Path> worlds = Files.list(savesDir)) {
                worlds.filter(Files::isDirectory).forEach(worldDir -> {
                    Path generatedDir = worldDir.resolve("generated");
                    if (!Files.isDirectory(generatedDir)) {
                        return;
                    }
                    try (Stream<Path> namespaces = Files.list(generatedDir)) {
                        namespaces.filter(Files::isDirectory).forEach(nsDir -> {
                            Path structuresDir = nsDir.resolve("structures");
                            if (Files.isDirectory(structuresDir)) {
                                roots.add(new BlueprintStorage.SourceRoot(structuresDir, "原版结构", 2));
                            }
                        });
                    } catch (IOException ignored) {
                    }
                });
            } catch (IOException ignored) {
            }
        }
        return List.copyOf(roots);
    }

    public static BlueprintFileFormat lastSaveFormat() {
        return lastSaveFormat;
    }

    public static void requestCopy(Minecraft client) {
        pendingPostCaptureAction = PostCaptureAction.NONE;
        sendCapture(client, ClipboardCapturePayload.Mode.COPY);
    }

    public static void requestCut(Minecraft client) {
        if (ClientHistoryManager.isServerBusy()) {
            showBusyMessage(client);
            return;
        }
        pendingPostCaptureAction = PostCaptureAction.NONE;
        sendCapture(client, ClipboardCapturePayload.Mode.CUT);
    }

    public static void requestMove(Minecraft client) {
        requestMoveWithTransform(client, PostCaptureAction.NONE);
    }

    public static void requestMoveWithTransform(Minecraft client, PostCaptureAction action) {
        if (!hasSelection()) {
            if (client != null && client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请先框定选区后再执行复制/剪切/移动"));
            }
            return;
        }
        pendingPostCaptureAction = action == null ? PostCaptureAction.NONE : action;
        EditorClientNetwork.sendClipboardCapture(ClipboardCapturePayload.Mode.MOVE, smartCopy);
    }

    /** Exports the active selection directly to {@code .indbp} without overwriting the clipboard. */
    public static boolean requestSaveSelection(Minecraft client, String name) {
        return requestSaveSelection(client, name, BlueprintFileFormat.INDBP);
    }

    /** Exports the active selection directly to {@code format} without overwriting the clipboard. */
    public static boolean requestSaveSelection(Minecraft client, String name, BlueprintFileFormat format) {
        if (!hasSelection()) {
            if (client != null && client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请先框定选区后再保存蓝图"));
            }
            return false;
        }
        BlueprintFileFormat effective = format == null ? BlueprintFileFormat.INDBP : format;
        lastSaveFormat = effective;
        pendingExportFormat = effective;
        pendingExportName = (name == null || name.isBlank()) ? "选区蓝图" : name.trim();
        EditorClientNetwork.sendClipboardCapture(ClipboardCapturePayload.Mode.EXPORT_SELECTION, smartCopy);
        return true;
    }

    private static void sendCapture(Minecraft client, ClipboardCapturePayload.Mode mode) {
        if (!hasSelection()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("请先框定选区后再执行复制/剪切/移动"));
            }
            return;
        }
        if (mode == ClipboardCapturePayload.Mode.CUT) {
            ClientHistoryManager.markServerRequestStarted();
        }
        EditorClientNetwork.sendClipboardCapture(mode, smartCopy);
    }

    /** Handles chunked {@code .indbp} sync sent from the server after copy/cut/move/export. */
    public static void onClipboardSyncChunk(Minecraft client, ClipboardSyncPayload payload) {
        if (payload.chunkIndex() == 0 || syncTransferId != payload.transferId()
                || syncChunkCount != payload.chunkCount()) {
            syncTransferId = payload.transferId();
            syncChunkCount = payload.chunkCount();
            syncChunks = new byte[payload.chunkCount()][];
            syncReceived = 0;
            syncTotalBytes = 0;
        }
        if (syncChunks[payload.chunkIndex()] == null) {
            syncChunks[payload.chunkIndex()] = payload.data();
            syncTotalBytes += payload.data().length;
            syncReceived++;
        }
        if (syncReceived < syncChunkCount) {
            return;
        }
        ByteArrayOutputStream assembled = new ByteArrayOutputStream(syncTotalBytes);
        for (byte[] chunk : syncChunks) {
            assembled.writeBytes(chunk);
        }
        syncChunks = null;
        syncTransferId = -1;

        try {
            Blueprint bp = BlueprintCodec.read(assembled.toByteArray());
            if (payload.exportOnly()) {
                String exportName = (pendingExportName != null && !pendingExportName.isBlank())
                        ? pendingExportName
                        : payload.name();
                BlueprintFileFormat exportFormat = pendingExportFormat;
                pendingExportName = null;
                pendingExportFormat = BlueprintFileFormat.INDBP;
                saveNamedBlueprintToDisk(client, bp, exportName, exportFormat, "已导出选区蓝图: ");
                return;
            }
            PalettedVolume<BlockState, CompoundTag> live = BlockStateTransformHelper.fromBlueprint(bp);
            installClipboard(bp, live, payload.name(),
                    payload.originX(), payload.originY(), payload.originZ(), payload.moveMode());
            if (payload.moveMode()) {
                previewActive = true;
                switch (pendingPostCaptureAction) {
                    case MIRROR_X -> mirrorX();
                    case MIRROR_Z -> mirrorZ();
                    case ROTATE_CW -> rotateCw90();
                    case NONE -> {
                    }
                }
            }
            pendingPostCaptureAction = PostCaptureAction.NONE;
            if (client.player != null) {
                String verb = payload.moveMode() ? "移动预览已就绪" : "已复制到剪贴板";
                client.player.sendOverlayMessage(Component.literal(
                        verb + "：" + live.sizeX() + "×" + live.sizeY() + "×" + live.sizeZ()
                                + "（" + clipboardBom.totalNonAirBlocks() + " 格实体方块）"));
            }
        } catch (IOException e) {
            pendingExportName = null;
            pendingPostCaptureAction = PostCaptureAction.NONE;
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("剪贴板蓝图解码失败: " + e.getMessage()));
            }
        }
    }

    private static void installClipboard(
            Blueprint bp,
            PalettedVolume<BlockState, CompoundTag> live,
            String name,
            int ox,
            int oy,
            int oz,
            boolean moving) {
        clipboardBlueprint = bp;
        baseVolume = live;
        clipboardBom = BomCalculator.compute(bp.volume());
        clipboardName = (name == null || name.isBlank()) ? bp.metadata().name() : name;
        hasClipboard = true;
        moveMode = moving;
        originX = ox;
        originY = oy;
        originZ = oz;
        transform = HorizontalTransform.IDENTITY;
        invalidateMeshCache();
        clearGizmoInteraction();
        uiVersion++;
    }

    /** Opens paste preview (anchoring near active selection or in front of the viewport camera). */
    public static void enterPastePreview(Minecraft client) {
        if (!hasClipboard()) {
            if (client != null && client.player != null) {
                client.player.sendOverlayMessage(Component.literal("剪贴板为空，请先按 Ctrl+C 复制或加载蓝图"));
            }
            return;
        }
        if (!previewActive) {
            moveMode = false;
            anchorNearViewport(client);
            previewActive = true;
            clearGizmoInteraction();
            uiVersion++;
        }
    }

    /** Saves the current clipboard or active transformed preview to {@code .indbp}. */
    public static boolean saveBlueprint(Minecraft client, String name) {
        return saveBlueprint(client, name, BlueprintFileFormat.INDBP);
    }

    /** Saves the current clipboard or active transformed preview in {@code format}. */
    public static boolean saveBlueprint(Minecraft client, String name, BlueprintFileFormat format) {
        if (!hasClipboard()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("剪贴板为空，无法保存蓝图"));
            }
            return false;
        }
        BlueprintFileFormat effective = format == null ? BlueprintFileFormat.INDBP : format;
        lastSaveFormat = effective;
        try {
            String trimmed = (name == null || name.isBlank()) ? clipboardName : name.trim();
            Blueprint sourceBp = clipboardBlueprint;
            CopyStrategy exportStrategy = smartCopy ? CopyStrategy.SMART_COPY : CopyStrategy.FULL_DATA;
            if ((isPreviewActive() && !transform.isIdentity())
                    || exportStrategy != sourceBp.metadata().copyStrategy()) {
                HorizontalTransform effectiveTx = isPreviewActive() ? transform : HorizontalTransform.IDENTITY;
                var registries = client.level != null ? client.level.registryAccess() : null;
                PalettedVolume<BlockState, CompoundTag> oriented =
                        BlockStateTransformHelper.transformVolume(baseVolume, effectiveTx, exportStrategy, registries);
                String author = client.player != null
                        ? client.player.getName().getString()
                        : sourceBp.metadata().author();
                sourceBp = BlockStateTransformHelper.toBlueprint(oriented, trimmed, author, exportStrategy);
            }
            Blueprint savedBp = saveNamedBlueprintToDisk(client, sourceBp, trimmed, effective, "已保存蓝图: ");
            if (!isPreviewActive()) {
                clipboardBlueprint = savedBp;
                clipboardName = savedBp.metadata().name();
                uiVersion++;
            }
            return true;
        } catch (Exception e) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("保存蓝图失败: " + e.getMessage()));
            }
            return false;
        }
    }

    private static Blueprint saveNamedBlueprintToDisk(
            Minecraft client,
            Blueprint sourceBp,
            String name,
            BlueprintFileFormat format,
            String toastPrefix) throws IOException {
        BlueprintMetadata oldMeta = sourceBp.metadata();
        String finalName = (name == null || name.isBlank()) ? oldMeta.name() : name.trim();
        BlueprintMetadata namedMeta = new BlueprintMetadata(
                finalName,
                client.player != null ? client.player.getName().getString() : oldMeta.author(),
                oldMeta.sizeX(),
                oldMeta.sizeY(),
                oldMeta.sizeZ(),
                oldMeta.mcVersion(),
                oldMeta.requiredMods(),
                oldMeta.copyStrategy(),
                oldMeta.ports(),
                oldMeta.thumbnailPngBase64());
        Blueprint namedBp = new Blueprint(namedMeta, sourceBp.volume(), sourceBp.cores());
        Path saved = BlueprintStorage.save(blueprintsDirectory(client), namedBp, format);
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.literal(toastPrefix + saved.getFileName()));
        }
        return namedBp;
    }

    /** Loads {@code .indbp}/{@code .litematic}/{@code .nbt}, uploads canonical bytes, and opens preview. */
    public static boolean loadBlueprint(Minecraft client, Path file) {
        try {
            Blueprint bp = BlueprintStorage.load(file);
            byte[] canonicalBytes = BlueprintCodec.write(bp);
            int missingBlocks = BlockStateTransformHelper.countUnknownBlocks(bp);
            PalettedVolume<BlockState, CompoundTag> live = BlockStateTransformHelper.fromBlueprint(bp);
            installClipboard(bp, live, bp.metadata().name(), 0, 64, 0, false);
            anchorNearViewport(client);
            previewActive = true;
            EditorClientNetwork.uploadBlueprint(bp.metadata().name(), canonicalBytes);
            if (client.player != null) {
                String warn = missingBlocks > 0 ? "（已跳过 " + missingBlocks + " 个未安装模组方块）" : "";
                client.player.sendOverlayMessage(Component.literal(
                        "已载入蓝图：" + bp.metadata().name() + "（"
                                + bp.metadata().sizeX() + "×" + bp.metadata().sizeY() + "×" + bp.metadata().sizeZ()
                                + "，共 " + clipboardBom.totalNonAirBlocks() + " 格）" + warn));
            }
            return true;
        } catch (Exception e) {
            if (client != null && client.player != null) {
                client.player.sendOverlayMessage(Component.literal("读取蓝图失败: " + e.getMessage()));
            }
            return false;
        }
    }

    private static void anchorNearViewport(Minecraft client) {
        if (client == null || baseVolume == null) {
            return;
        }
        SelectionStatePayload sel = ClientSelectionState.current();
        if (sel.present()) {
            originX = sel.minX();
            originY = sel.minY();
            originZ = sel.minZ();
            return;
        }
        double centerX = client.getWindow() != null ? EditorViewport.presentation(
                client.getWindow(), EditorViewport.viewportRect()).rect().x()
                + EditorViewport.presentation(client.getWindow(), EditorViewport.viewportRect()).rect().width() * 0.5 : 0;
        double centerY = client.getWindow() != null ? EditorViewport.presentation(
                client.getWindow(), EditorViewport.viewportRect()).rect().y()
                + EditorViewport.presentation(client.getWindow(), EditorViewport.viewportRect()).rect().height() * 0.5 : 0;
        BlockPos hit = ViewportPicking.pickBlock(client, centerX, centerY, ViewportPicking.REACH_BLOCKS);
        int sx = currentSizeX();
        int sz = currentSizeZ();
        if (hit != null) {
            originX = hit.getX() - sx / 2;
            originY = hit.getY() + 1;
            originZ = hit.getZ() - sz / 2;
        } else {
            EditorCamera cam = EditorViewport.camera();
            double yawRad = Math.toRadians(cam.yaw());
            originX = (int) Math.floor(cam.x() - Math.sin(yawRad) * 16.0) - sx / 2;
            originY = (int) Math.floor(cam.y()) - currentSizeY() / 2;
            originZ = (int) Math.floor(cam.z() + Math.cos(yawRad) * 16.0) - sz / 2;
        }
    }

    public static void rotateCw90() {
        if (!isPreviewActive()) {
            return;
        }
        applyTransformKeepingCenter(transform.rotateCw90());
    }

    public static void rotateCcw90() {
        if (!isPreviewActive()) {
            return;
        }
        applyTransformKeepingCenter(transform.rotateCcw90());
    }

    public static void mirrorX() {
        if (!isPreviewActive()) {
            return;
        }
        applyTransformKeepingCenter(transform.mirrorWorldX());
    }

    public static void mirrorZ() {
        if (!isPreviewActive()) {
            return;
        }
        applyTransformKeepingCenter(transform.mirrorWorldZ());
    }

    private static void applyTransformKeepingCenter(HorizontalTransform next) {
        int oldSx = currentSizeX();
        int oldSz = currentSizeZ();
        transform = next;
        int newSx = currentSizeX();
        int newSz = currentSizeZ();
        int[] recentered = TransformGizmoMath.recenterOrigin(originX, originZ, oldSx, oldSz, newSx, newSz);
        originX = recentered[0];
        originZ = recentered[1];
        invalidateMeshCache();
        uiVersion++;
    }

    public static void nudge(int dx, int dy, int dz) {
        if (!isPreviewActive()) {
            return;
        }
        originX += dx;
        originY += dy;
        originZ += dz;
        uiVersion++;
    }

    /** Drops preview onto the solid surface directly beneath its horizontal center. */
    public static void snapToGround(Minecraft client) {
        if (!isPreviewActive() || client == null || client.level == null) {
            return;
        }
        int cx = originX + currentSizeX() / 2;
        int cz = originZ + currentSizeZ() / 2;
        int minY = client.level.getMinY();
        int startY = Math.min(client.level.getMaxY(), Math.max(minY, originY + currentSizeY() - 1));
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        for (int y = startY; y >= minY; y--) {
            probe.set(cx, y, cz);
            if (!client.level.getBlockState(probe).isAir()) {
                originY = y + 1;
                uiVersion++;
                return;
            }
        }
    }

    /** Commits the transformed paste/move to the server via Protocol v7 2PC. */
    public static void confirm(Minecraft client, boolean keepPreviewOpen, boolean selectAfter) {
        if (!isPreviewActive() || client == null) {
            return;
        }
        if (ClientHistoryManager.isServerBusy()) {
            showBusyMessage(client);
            return;
        }
        boolean doMove = moveMode && !keepPreviewOpen;
        ClientHistoryManager.markServerRequestStarted();
        EditorClientNetwork.sendPasteClipboard(
                originX,
                originY,
                originZ,
                transform.mirror(),
                transform.rotation(),
                pasteAir,
                keepExisting,
                smartCopy,
                doMove,
                selectAfter);
        if (!keepPreviewOpen) {
            previewActive = false;
            moveMode = false;
            clearGizmoInteraction();
        }
        uiVersion++;
    }

    public static void cancel() {
        if (!previewActive) {
            return;
        }
        previewActive = false;
        moveMode = false;
        clearGizmoInteraction();
        uiVersion++;
    }

    /** Returns the baked 16³ mesh for the current transformed preview, baking once on change. */
    public static BlueprintPreviewMesh ensureMesh(Minecraft client) {
        if (!isPreviewActive()) {
            return null;
        }
        if (cachedMesh != null && transformedCacheSource == baseVolume && transform.equals(transformedCacheTx)) {
            return cachedMesh;
        }
        PalettedVolume<BlockState, CompoundTag> transformed =
                BlockStateTransformHelper.transformVolume(baseVolume, transform, CopyStrategy.FULL_DATA);
        cachedMesh = BlueprintPreviewMesh.bake(client, transformed);
        transformedCacheSource = baseVolume;
        transformedCacheTx = transform;
        return cachedMesh;
    }

    private static void invalidateMeshCache() {
        cachedMesh = null;
        transformedCacheSource = null;
        transformedCacheTx = null;
    }

    /** Per-frame update of 3D arrow / green rotation ring hover and dragging. */
    public static void onFrameUpdate(Minecraft client, double mouseX, double mouseY, boolean leftButtonDown) {
        if (!isPreviewActive() || client == null) {
            clearGizmoInteraction();
            return;
        }
        if (!leftButtonDown && isDraggingGizmo()) {
            clearGizmoInteraction();
            return;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] rayOrigin = {camera.x(), camera.y(), camera.z()};
        double[] rayDir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (rayDir == null) {
            return;
        }
        if (draggingCenter) {
            double[] hit = TransformGizmoMath.intersectViewPlane(rayOrigin, rayDir, dragCenter, dragPlaneNormal);
            if (hit != null) {
                int dx = clampCoarseDelta((int) Math.round(hit[0] - dragStartHit[0]));
                int dy = clampCoarseDelta((int) Math.round(hit[1] - dragStartHit[1]));
                int dz = clampCoarseDelta((int) Math.round(hit[2] - dragStartHit[2]));
                originX = dragStartOriginX + dx;
                originY = dragStartOriginY + dy;
                originZ = dragStartOriginZ + dz;
                uiVersion++;
            }
            return;
        }
        if (draggingAxis != null) {
            double[] unit = TransformGizmoMath.axisUnit(draggingAxis);
            double t = SelectionGizmoMath.closestAxisParameter(
                    rayOrigin[0], rayOrigin[1], rayOrigin[2],
                    rayDir[0], rayDir[1], rayDir[2],
                    dragCenter[0], dragCenter[1], dragCenter[2],
                    unit[0], unit[1], unit[2]);
            if (Double.isFinite(t)) {
                int delta = (int) Math.round(t - dragStartT);
                switch (draggingAxis) {
                    case X -> originX = dragStartOriginX + delta;
                    case Y -> originY = dragStartOriginY + delta;
                    case Z -> originZ = dragStartOriginZ + delta;
                }
                uiVersion++;
            }
            return;
        }
        if (draggingRotateRing) {
            double angle = TransformGizmoMath.intersectHorizontalAngle(rayOrigin, rayDir, dragCenter);
            if (Double.isFinite(angle)) {
                int desiredTurns = TransformGizmoMath.snapQuarterTurns(angle - dragStartAngle);
                while (dragAppliedTurns < desiredTurns) {
                    rotateCw90();
                    dragAppliedTurns++;
                }
                while (dragAppliedTurns > desiredTurns) {
                    rotateCcw90();
                    dragAppliedTurns--;
                }
            }
            return;
        }

        double[] center = gizmoCenter();
        double dist = Math.sqrt(
                Math.pow(center[0] - rayOrigin[0], 2)
                        + Math.pow(center[1] - rayOrigin[1], 2)
                        + Math.pow(center[2] - rayOrigin[2], 2));
        double arrowLen = TransformGizmoMath.arrowLength(dist);
        double ringRadius = TransformGizmoMath.ringRadius(dist);
        double cubeHalf = Math.max(0.16, Math.min(0.48, arrowLen * 0.08));

        hoveredCenter = TransformGizmoMath.pickCenterHandle(rayOrigin, rayDir, center, cubeHalf);
        hoveredAxis = hoveredCenter ? null : TransformGizmoMath.pickArrowAxis(rayOrigin, rayDir, center, arrowLen);
        hoveredRotateRing = (!hoveredCenter && hoveredAxis == null)
                && TransformGizmoMath.pickHorizontalRing(rayOrigin, rayDir, center, ringRadius);
    }

    /** Handles left-press on the center cube, 3D gizmo arrows, or green rotation ring. */
    public static boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        if (!isPreviewActive() || client == null) {
            return false;
        }
        EditorCamera camera = EditorViewport.camera();
        double[] rayOrigin = {camera.x(), camera.y(), camera.z()};
        double[] rayDir = EditorCameraController.worldDirection(client, camera, mouseX, mouseY);
        if (rayDir == null) {
            return false;
        }
        double[] center = gizmoCenter();
        double dist = Math.sqrt(
                Math.pow(center[0] - rayOrigin[0], 2)
                        + Math.pow(center[1] - rayOrigin[1], 2)
                        + Math.pow(center[2] - rayOrigin[2], 2));
        double arrowLen = TransformGizmoMath.arrowLength(dist);
        double ringRadius = TransformGizmoMath.ringRadius(dist);
        double cubeHalf = Math.max(0.16, Math.min(0.48, arrowLen * 0.08));

        if (TransformGizmoMath.pickCenterHandle(rayOrigin, rayDir, center, cubeHalf)) {
            double[] planeNormal = camera.viewVector();
            double[] hit = TransformGizmoMath.intersectViewPlane(rayOrigin, rayDir, center, planeNormal);
            if (hit != null) {
                draggingCenter = true;
                draggingAxis = null;
                draggingRotateRing = false;
                dragCenter = center;
                dragPlaneNormal = planeNormal;
                dragStartHit = hit;
                dragStartOriginX = originX;
                dragStartOriginY = originY;
                dragStartOriginZ = originZ;
                hoveredCenter = true;
                hoveredAxis = null;
                hoveredRotateRing = false;
                return true;
            }
        }

        SelectionGizmoMath.Axis axis = TransformGizmoMath.pickArrowAxis(rayOrigin, rayDir, center, arrowLen);
        if (axis != null) {
            double[] unit = TransformGizmoMath.axisUnit(axis);
            double t = SelectionGizmoMath.closestAxisParameter(
                    rayOrigin[0], rayOrigin[1], rayOrigin[2],
                    rayDir[0], rayDir[1], rayDir[2],
                    center[0], center[1], center[2],
                    unit[0], unit[1], unit[2]);
            if (Double.isFinite(t)) {
                draggingAxis = axis;
                draggingRotateRing = false;
                dragCenter = center;
                dragStartT = t;
                dragStartOriginX = originX;
                dragStartOriginY = originY;
                dragStartOriginZ = originZ;
                hoveredAxis = axis;
                return true;
            }
        }
        if (TransformGizmoMath.pickHorizontalRing(rayOrigin, rayDir, center, ringRadius)) {
            double angle = TransformGizmoMath.intersectHorizontalAngle(rayOrigin, rayDir, center);
            if (Double.isFinite(angle)) {
                draggingRotateRing = true;
                draggingAxis = null;
                dragCenter = center;
                dragStartAngle = angle;
                dragAppliedTurns = 0;
                hoveredRotateRing = true;
                return true;
            }
        }
        return false;
    }

    public static boolean onLeftUp() {
        if (!isDraggingGizmo()) {
            return false;
        }
        clearGizmoInteraction();
        return true;
    }

    public static double[] gizmoCenter() {
        return new double[]{
                originX + currentSizeX() * 0.5,
                originY + currentSizeY() * 0.5,
                originZ + currentSizeZ() * 0.5
        };
    }

    public static void resetSessionState() {
        syncTransferId = -1;
        syncChunks = null;
        clipboardBlueprint = null;
        baseVolume = null;
        clipboardBom = new BomCalculator.Bom(List.of(), 0);
        clipboardName = "";
        hasClipboard = false;
        previewActive = false;
        moveMode = false;
        transform = HorizontalTransform.IDENTITY;
        pendingPostCaptureAction = PostCaptureAction.NONE;
        pendingExportName = null;
        invalidateMeshCache();
        clearGizmoInteraction();
        uiVersion++;
    }

    private static void clearGizmoInteraction() {
        hoveredCenter = false;
        hoveredAxis = null;
        hoveredRotateRing = false;
        draggingCenter = false;
        draggingAxis = null;
        draggingRotateRing = false;
        dragCenter = null;
        dragPlaneNormal = null;
        dragStartHit = null;
    }

    private static int clampCoarseDelta(int delta) {
        return Math.max(-128, Math.min(128, delta));
    }

    private static boolean hasSelection() {
        return EditorTools.BOX_SELECT.liveDisplayBox() != null || ClientSelectionState.current().present();
    }

    private static void showBusyMessage(Minecraft client) {
        if (client != null && client.player != null) {
            client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
        }
    }
}
