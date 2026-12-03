package com.norman.client.tool;

import com.norman.client.EditorClientNetwork;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.world.BlockStateCodecHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * Client-side active block palette for selection fill, block-picker dialog, eyedropper (`Q` or
 * eyedropper button), and recent block strip.
 */
public final class ClientBlockPalette {

    private static final int MAX_RECENT = 8;

    private static BlockState selected = Blocks.STONE.defaultBlockState();
    private static final Deque<BlockState> RECENT = new ArrayDeque<>();
    private static boolean eyedropperArmed;

    static {
        RECENT.addLast(Blocks.STONE.defaultBlockState());
        RECENT.addLast(Blocks.COBBLESTONE.defaultBlockState());
        RECENT.addLast(Blocks.GLASS.defaultBlockState());
        RECENT.addLast(Blocks.IRON_BLOCK.defaultBlockState());
        RECENT.addLast(Blocks.OAK_PLANKS.defaultBlockState());
        RECENT.addLast(Blocks.AIR.defaultBlockState());
    }

    private ClientBlockPalette() {
    }

    /** Currently selected target {@link BlockState} for fill operations. */
    public static BlockState selected() {
        return selected;
    }

    /** Canonical {@link BlockStateId} of {@link #selected()}. */
    public static BlockStateId selectedId() {
        return BlockStateCodecHelper.toBlockStateId(selected);
    }

    /** Unmodifiable snapshot of recently selected blocks, most recent first. */
    public static List<BlockState> recent() {
        return List.copyOf(RECENT);
    }

    /** Sets the active palette block, promotes it to the recent list, and disarms eyedropper mode. */
    public static void select(BlockState state) {
        Objects.requireNonNull(state, "state");
        selected = state;
        eyedropperArmed = false;
        RECENT.removeIf(existing -> existing == state);
        RECENT.addFirst(state);
        while (RECENT.size() > MAX_RECENT) {
            RECENT.removeLast();
        }
    }

    public static boolean isEyedropperArmed() {
        return eyedropperArmed;
    }

    public static void armEyedropper() {
        eyedropperArmed = true;
    }

    public static void toggleEyedropper() {
        eyedropperArmed = !eyedropperArmed;
    }

    public static void disarmEyedropper() {
        eyedropperArmed = false;
    }

    /**
     * Samples the block state under GUI pointer {@code (mouseX, mouseY)} via viewport raycasting.
     *
     * @return {@code true} if a block was hit and sampled
     */
    public static boolean pickFromWorld(Minecraft client, double mouseX, double mouseY) {
        if (client.level == null) {
            return false;
        }
        BlockPos hit = ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
        if (hit == null) {
            return false;
        }
        BlockState state = client.level.getBlockState(hit);
        select(state);
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.translatable(
                    "message.openworldeditor.eyedropper_picked",
                    state.getBlock().getName()));
        }
        return true;
    }

    /** Sends a serverbound 2PC selection-fill request using {@link #selected()}. */
    public static void requestFillSelection(Minecraft client) {
        if (ClientHistoryManager.isServerBusy()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            }
            return;
        }
        BlockBox box = EditorTools.BOX_SELECT.liveDisplayBox();
        if (box == null) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.no_selection"));
            }
            return;
        }
        ClientHistoryManager.markServerRequestStarted();
        EditorClientNetwork.sendFillSelection(selectedId());
    }
}
