package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.selection.MagicSelectionFloodFill;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.util.LinkedHashSet;
import java.util.List;

/**
 * Tool 8: Magic Select flood-fills connected blocks of the same type, with a toggle for diagonal
 * adjacency (6-connected vs 26-connected) and RTSBuilding-inspired horizontal/vertical/count limits
 * to avoid runaway air or terrain fills.
 */
public final class MagicSelectTool implements EditorTool {

    private static final int[] RADIUS_PRESETS = {16, 32, 48, 64};
    private static final int[] BLOCK_LIMIT_PRESETS = {512, 2048, 4096, 8192};

    private boolean includeDiagonals = false;
    private int radiusPresetIndex = 1; // default 32 (RTSBuilding standard radius)
    private int limitPresetIndex = 2;  // default 4096

    @Override
    public String id() {
        return "magic_select";
    }

    @Override
    public String titleKey() {
        return "tool.openworldeditor.magic_select.name";
    }

    @Override
    public String statusHintKey() {
        return "status.openworldeditor.tool.magic_select";
    }

    public boolean includeDiagonals() {
        return includeDiagonals;
    }

    public void toggleIncludeDiagonals() {
        includeDiagonals = !includeDiagonals;
    }

    public int maxHorizontalRadius() {
        return RADIUS_PRESETS[radiusPresetIndex];
    }

    public int maxVerticalRadius() {
        return RADIUS_PRESETS[radiusPresetIndex];
    }

    public void cycleRadius() {
        radiusPresetIndex = (radiusPresetIndex + 1) % RADIUS_PRESETS.length;
    }

    public int maxBlocks() {
        return BLOCK_LIMIT_PRESETS[limitPresetIndex];
    }

    public void cycleMaxBlocks() {
        limitPresetIndex = (limitPresetIndex + 1) % BLOCK_LIMIT_PRESETS.length;
    }

    @Override
    public boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        if (client == null || client.level == null) {
            return false;
        }
        BlockPos hit = ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
        if (hit == null) {
            return false;
        }
        Level level = client.level;
        BlockState seedState = level.getBlockState(hit);
        if (seedState.isAir()) {
            return false;
        }
        Block seedBlock = seedState.getBlock();
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();

        MagicSelectionFloodFill.Result result = MagicSelectionFloodFill.floodFill(
                hit.getX(), hit.getY(), hit.getZ(),
                includeDiagonals,
                maxBlocks(),
                maxHorizontalRadius(),
                maxVerticalRadius(),
                (x, y, z) -> {
                    probe.set(x, y, z);
                    if (!level.hasChunkAt(probe)) {
                        return false;
                    }
                    BlockState st = level.getBlockState(probe);
                    return !st.isAir() && st.getBlock() == seedBlock;
                });

        LinkedHashSet<BlockPos> expanded = new LinkedHashSet<>(result.positions().size());
        for (int[] p : result.positions()) {
            BlockPos bp = new BlockPos(p[0], p[1], p[2]);
            BlockState st = level.getBlockState(bp);
            List<BlockPos> whole = ModCompatRegistry.resolveWholeStructurePositions(level, bp, st);
            if (whole.isEmpty()) {
                expanded.add(bp);
            } else {
                for (BlockPos part : whole) {
                    expanded.add(part.immutable());
                }
            }
        }

        var window = client.getWindow();
        boolean ctrlDown = window != null && (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL));
        boolean altDown = window != null && (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT));

        String blockName = ModCompatRegistry.formatPaletteLabel(seedState, null).getString();
        if (altDown) {
            ClientIrregularSelection.removeAll(expanded);
        } else if (ctrlDown) {
            ClientIrregularSelection.addAll(expanded, "魔法选择 · " + blockName);
        } else {
            ClientIrregularSelection.set(expanded, "魔法选择 · " + blockName);
        }

        if (client.player != null) {
            String note = result.truncated() ? "（" + result.stopReason() + "）" : "";
            client.player.sendOverlayMessage(Component.literal(
                    "魔法选择 [" + blockName + "]：已选中 " + ClientIrregularSelection.size() + " 格" + note));
        }
        return true;
    }
}
