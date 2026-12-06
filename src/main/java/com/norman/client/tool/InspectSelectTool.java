package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.EditorClientNetwork;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Single-block / multiblock-machine selector & inspector tool (hotkey {@code 6}):
 * <ul>
 *   <li>Left-click selects the entire block or multiblock machine footprint into the active
 *       selection box so the player can immediately {@code Ctrl+C/X/M/R/F}.</li>
 *   <li>{@code Alt + Left-click} opens a read-only telemetry window for the targeted machine.</li>
 * </ul>
 */
public final class InspectSelectTool implements EditorTool {

    private BlockPos hoveredBlock;
    private List<BlockPos> hoveredFootprint = List.of();
    private boolean directEmbeddedGuiMode = true;

    public boolean isDirectEmbeddedGuiMode() {
        return directEmbeddedGuiMode;
    }

    public void toggleDirectEmbeddedGuiMode() {
        directEmbeddedGuiMode = !directEmbeddedGuiMode;
    }

    @Override
    public String id() {
        return "inspect_select";
    }

    @Override
    public String titleKey() {
        return "tool.openworldeditor.inspect_select.name";
    }

    @Override
    public String statusHintKey() {
        return "status.openworldeditor.tool.inspect_select";
    }

    public BlockPos hoveredBlock() {
        return hoveredBlock;
    }

    public List<BlockPos> hoveredFootprint() {
        return hoveredFootprint;
    }

    @Override
    public void onFrameUpdate(Minecraft client, double mouseX, double mouseY, boolean leftButtonDown) {
        if (client == null || client.level == null) {
            hoveredBlock = null;
            hoveredFootprint = List.of();
            return;
        }
        BlockPos hit = ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
        if (hit == null) {
            hoveredBlock = null;
            hoveredFootprint = List.of();
            return;
        }
        if (!hit.equals(hoveredBlock)) {
            hoveredBlock = hit;
            BlockState state = client.level.getBlockState(hit);
            hoveredFootprint = ModCompatRegistry.resolveWholeStructurePositions(client.level, hit, state);
        }
    }

    @Override
    public boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        if (client == null || client.level == null || client.getWindow() == null) {
            return false;
        }
        BlockPos hit = ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
        if (hit == null) {
            return false;
        }
        var window = client.getWindow();
        boolean altDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
        if (altDown) {
            if (directEmbeddedGuiMode) {
                ClientTelemetryManager.requestOpenMachineGui(hit);
            } else {
                ClientTelemetryManager.openOrFocus(client, hit);
            }
            return true;
        }

        BlockState state = client.level.getBlockState(hit);
        List<BlockPos> footprint = ModCompatRegistry.resolveWholeStructurePositions(client.level, hit, state);
        if (footprint.isEmpty()) {
            footprint = List.of(hit);
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : footprint) {
            if (p.getX() < minX) minX = p.getX();
            if (p.getY() < minY) minY = p.getY();
            if (p.getZ() < minZ) minZ = p.getZ();
            if (p.getX() > maxX) maxX = p.getX();
            if (p.getY() > maxY) maxY = p.getY();
            if (p.getZ() > maxZ) maxZ = p.getZ();
        }
        BlockBox box = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
        EditorClientNetwork.sendSelectionBox(box);
        if (client.player != null) {
            Component name = ModCompatRegistry.formatPaletteLabel(state, null);
            client.player.sendOverlayMessage(Component.literal(
                    "已选中整机/方块：" + name.getString()
                            + " (" + box.sizeX() + "×" + box.sizeY() + "×" + box.sizeZ()
                            + "，可 Ctrl+C/X/M 复制或移动)"));
        }
        return true;
    }

    @Override
    public void onDeactivate() {
        hoveredBlock = null;
        hoveredFootprint = List.of();
    }
}
