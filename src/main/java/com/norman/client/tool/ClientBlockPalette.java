package com.norman.client.tool;

import com.norman.client.EditorClientNetwork;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.viewport.ViewportPicking;
import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.world.BlockStateCodecHelper;
import com.norman.openworldeditor.engine.world.BlockWriteClassifier;
import com.norman.openworldeditor.engine.world.NbtSanitizer;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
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

    public record PaletteEntry(BlockState state, CompoundTag compatTag) {
        public PaletteEntry {
            Objects.requireNonNull(state, "state");
            compatTag = compatTag == null ? null : compatTag.copy();
        }
    }

    private static final int MAX_RECENT = 8;

    private static PaletteEntry selectedEntry = new PaletteEntry(Blocks.STONE.defaultBlockState(), null);
    private static final Deque<PaletteEntry> RECENT = new ArrayDeque<>();
    private static boolean eyedropperArmed;

    static {
        RECENT.addLast(new PaletteEntry(Blocks.STONE.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.COBBLESTONE.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.GLASS.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.IRON_BLOCK.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.OAK_PLANKS.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.AIR.defaultBlockState(), null));
    }

    private ClientBlockPalette() {
    }

    /** Currently selected palette entry (block state + optional compat metadata). */
    public static PaletteEntry selectedEntry() {
        return selectedEntry;
    }

    /** Currently selected target {@link BlockState} for fill operations. */
    public static BlockState selected() {
        return selectedEntry.state();
    }

    /** Encoded compat NBT bytes for {@link #selectedEntry()}, or an empty array if none. */
    public static byte[] selectedCompatBytes() {
        CompoundTag tag = selectedEntry.compatTag();
        return tag == null ? new byte[0] : NbtSanitizer.encodeTag(tag);
    }

    /** Canonical {@link BlockStateId} of {@link #selected()}. */
    public static BlockStateId selectedId() {
        return BlockStateCodecHelper.toBlockStateId(selectedEntry.state());
    }

    /** Unmodifiable snapshot of recently selected palette entries, most recent first. */
    public static List<PaletteEntry> recentEntries() {
        return List.copyOf(RECENT);
    }

    /** Unmodifiable snapshot of recently selected block states, most recent first. */
    public static List<BlockState> recent() {
        List<BlockState> states = new ArrayList<>(RECENT.size());
        for (PaletteEntry entry : RECENT) {
            states.add(entry.state());
        }
        return List.copyOf(states);
    }

    /** Sets the active palette block, promotes it to the recent list, and disarms eyedropper mode. */
    public static void select(BlockState state) {
        select(state, null);
    }

    /** Sets the active palette entry, promotes it to the recent list, and disarms eyedropper mode. */
    public static void select(PaletteEntry entry) {
        Objects.requireNonNull(entry, "entry");
        select(entry.state(), entry.compatTag());
    }

    /** Sets the active palette block and optional compat metadata, promoting it to recent entries. */
    public static void select(BlockState state, CompoundTag compatTag) {
        Objects.requireNonNull(state, "state");
        PaletteEntry entry = new PaletteEntry(state, compatTag);
        selectedEntry = entry;
        eyedropperArmed = false;
        RECENT.removeIf(existing -> existing.equals(entry));
        RECENT.addFirst(entry);
        while (RECENT.size() > MAX_RECENT) {
            RECENT.removeLast();
        }
        EditorTools.PLACEMENT.onPaletteSelectionChanged(Minecraft.getInstance());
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
        BlockState rawState = client.level.getBlockState(hit);
        BlockState state = ModCompatRegistry.resolvePalettePick(client.level, hit, rawState);
        CompoundTag compatTag = ModCompatRegistry.captureClientFillData(client.level, hit, state);
        if (compatTag != null && BlockWriteClassifier.isConnectingBlock(state)) {
            state = state.getBlock().defaultBlockState();
        }
        select(state, compatTag);
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.translatable(
                    "message.openworldeditor.eyedropper_picked",
                    ModCompatRegistry.formatPaletteLabel(state, compatTag)));
        }
        return true;
    }

    /** Sends a serverbound 2PC selection-fill request using {@link #selectedEntry()}. */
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
        EditorClientNetwork.sendFillSelection(selectedId(), selectedCompatBytes());
    }
}
