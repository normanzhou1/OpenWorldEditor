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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.function.BiConsumer;

/**
 * Client-side active block palette, 27-slot massive quickbar (persisted locally), eyedropper
 * ({@code Q} or eyedropper button), and recent block strip.
 */
public final class ClientBlockPalette {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");

    public record PaletteEntry(BlockState state, CompoundTag compatTag) {
        public PaletteEntry {
            Objects.requireNonNull(state, "state");
            compatTag = compatTag == null ? null : compatTag.copy();
        }
    }

    public record HighRiskConfirmRequest(String operationName, BlockState state) {
    }

    public static final int QUICK_SLOT_COUNT = 54;
    private static final int MAX_RECENT = 18;
    private static final String QUICKBAR_FILE = "config/openworldeditor-quickbar.properties";

    private static final PaletteEntry[] QUICK_SLOTS = new PaletteEntry[QUICK_SLOT_COUNT];
    private static int selectedQuickSlot = 0;
    private static PaletteEntry selectedEntry = new PaletteEntry(Blocks.STONE.defaultBlockState(), null);
    private static final Deque<PaletteEntry> RECENT = new ArrayDeque<>();
    private static boolean eyedropperArmed;
    private static boolean quickbarLoaded;
    private static int paletteVersion = 1;
    private static volatile BiConsumer<HighRiskConfirmRequest, Runnable> highRiskConfirmHandler;

    static {
        initDefaultQuickSlots();
        RECENT.addLast(new PaletteEntry(Blocks.STONE.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.COBBLESTONE.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.GLASS.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.IRON_BLOCK.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.OAK_PLANKS.defaultBlockState(), null));
        RECENT.addLast(new PaletteEntry(Blocks.AIR.defaultBlockState(), null));
    }

    private ClientBlockPalette() {
    }

    private static void initDefaultQuickSlots() {
        QUICK_SLOTS[0] = new PaletteEntry(Blocks.STONE.defaultBlockState(), null);
        QUICK_SLOTS[1] = new PaletteEntry(Blocks.COBBLESTONE.defaultBlockState(), null);
        QUICK_SLOTS[2] = new PaletteEntry(Blocks.STONE_BRICKS.defaultBlockState(), null);
        QUICK_SLOTS[3] = new PaletteEntry(Blocks.SMOOTH_STONE.defaultBlockState(), null);
        QUICK_SLOTS[4] = new PaletteEntry(Blocks.GLASS.defaultBlockState(), null);
        QUICK_SLOTS[5] = new PaletteEntry(Blocks.IRON_BLOCK.defaultBlockState(), null);
        QUICK_SLOTS[6] = new PaletteEntry(Blocks.OAK_PLANKS.defaultBlockState(), null);
        QUICK_SLOTS[7] = new PaletteEntry(Blocks.QUARTZ_BLOCK.defaultBlockState(), null);
        QUICK_SLOTS[8] = new PaletteEntry(Blocks.AIR.defaultBlockState(), null);
        for (int i = 9; i < QUICK_SLOT_COUNT; i++) {
            QUICK_SLOTS[i] = null;
        }
    }

    /** Monotonic version counter incremented on any selection or quickbar slot change. */
    public static int version() {
        return paletteVersion;
    }

    /** Loads persisted 27-slot quickbar from disk once when the Minecraft game directory exists. */
    public static void ensureLoaded() {
        if (quickbarLoaded) {
            return;
        }
        quickbarLoaded = true;
        Path path = quickbarFile();
        if (path == null || !Files.isRegularFile(path)) {
            return;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
        } catch (IOException e) {
            LOGGER.warn("Failed to read quickbar config {}: {}", path, e.getMessage());
            return;
        }
        boolean anyRead = false;
        for (int i = 0; i < QUICK_SLOT_COUNT; i++) {
            String rawState = props.getProperty("slot." + i + ".state");
            if (rawState == null || rawState.isBlank()) {
                QUICK_SLOTS[i] = null;
                continue;
            }
            try {
                BlockStateId id = BlockStateId.parse(rawState);
                Optional<BlockState> resolved = BlockStateCodecHelper.fromBlockStateId(id);
                if (resolved.isEmpty()) {
                    QUICK_SLOTS[i] = null;
                    continue;
                }
                CompoundTag compat = null;
                String rawCompat = props.getProperty("slot." + i + ".compat", "");
                if (!rawCompat.isBlank()) {
                    compat = NbtSanitizer.decodeTag(Base64.getDecoder().decode(rawCompat));
                }
                QUICK_SLOTS[i] = new PaletteEntry(resolved.get(), compat);
                anyRead = true;
            } catch (RuntimeException ex) {
                QUICK_SLOTS[i] = null;
            }
        }
        String rawSel = props.getProperty("selectedSlot", "0");
        try {
            selectedQuickSlot = Math.max(0, Math.min(QUICK_SLOT_COUNT - 1, Integer.parseInt(rawSel)));
        } catch (NumberFormatException ignored) {
            selectedQuickSlot = 0;
        }
        if (anyRead && QUICK_SLOTS[selectedQuickSlot] != null) {
            selectedEntry = QUICK_SLOTS[selectedQuickSlot];
            paletteVersion++;
        }
    }

    private static void saveQuickbar() {
        Path path = quickbarFile();
        if (path == null) {
            return;
        }
        Properties props = new Properties();
        props.setProperty("selectedSlot", Integer.toString(selectedQuickSlot));
        for (int i = 0; i < QUICK_SLOT_COUNT; i++) {
            PaletteEntry entry = QUICK_SLOTS[i];
            if (entry == null) {
                continue;
            }
            props.setProperty("slot." + i + ".state",
                    BlockStateCodecHelper.toBlockStateId(entry.state()).canonicalKey());
            if (entry.compatTag() != null) {
                byte[] bytes = NbtSanitizer.encodeTag(entry.compatTag());
                if (bytes.length > 0) {
                    props.setProperty("slot." + i + ".compat", Base64.getEncoder().encodeToString(bytes));
                }
            }
        }
        try {
            Files.createDirectories(path.getParent());
            try (OutputStream out = Files.newOutputStream(path)) {
                props.store(out, "OpenWorldEditor 54-slot quickbar");
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to write quickbar config {}: {}", path, e.getMessage());
        }
    }

    private static Path quickbarFile() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.gameDirectory == null) {
            return null;
        }
        return client.gameDirectory.toPath().resolve(QUICKBAR_FILE);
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

    public static int selectedQuickSlot() {
        return selectedQuickSlot;
    }

    public static PaletteEntry quickSlot(int index) {
        if (index < 0 || index >= QUICK_SLOT_COUNT) {
            return null;
        }
        return QUICK_SLOTS[index];
    }

    public static List<PaletteEntry> quickSlots() {
        List<PaletteEntry> copy = new ArrayList<>(QUICK_SLOT_COUNT);
        for (int i = 0; i < QUICK_SLOT_COUNT; i++) {
            copy.add(QUICK_SLOTS[i]);
        }
        return List.copyOf(copy);
    }

    /** Selects quickbar slot {@code index}; activates its entry if non-empty. */
    public static void selectQuickSlot(int index) {
        if (index < 0 || index >= QUICK_SLOT_COUNT) {
            return;
        }
        ensureLoaded();
        selectedQuickSlot = index;
        PaletteEntry slotEntry = QUICK_SLOTS[index];
        if (slotEntry != null) {
            selectInternal(slotEntry, false);
        } else {
            paletteVersion++;
        }
        saveQuickbar();
    }

    /** Assigns {@code entry} to quickbar slot {@code index} and selects it. */
    public static void assignQuickSlot(int index, PaletteEntry entry) {
        if (index < 0 || index >= QUICK_SLOT_COUNT || entry == null) {
            return;
        }
        ensureLoaded();
        QUICK_SLOTS[index] = entry;
        selectedQuickSlot = index;
        selectInternal(entry, false);
        saveQuickbar();
    }

    /** Pins {@code entry} into the first empty slot (or active slot if full) without changing active selection. */
    public static int pinToNextSlot(PaletteEntry entry) {
        if (entry == null) {
            return -1;
        }
        ensureLoaded();
        for (int i = 0; i < QUICK_SLOT_COUNT; i++) {
            if (entry.equals(QUICK_SLOTS[i])) {
                return i;
            }
        }
        int target = selectedQuickSlot;
        for (int i = 0; i < QUICK_SLOT_COUNT; i++) {
            if (QUICK_SLOTS[i] == null) {
                target = i;
                break;
            }
        }
        QUICK_SLOTS[target] = entry;
        paletteVersion++;
        saveQuickbar();
        return target;
    }

    /** Clears quickbar slot {@code index}. */
    public static void clearQuickSlot(int index) {
        if (index < 0 || index >= QUICK_SLOT_COUNT) {
            return;
        }
        ensureLoaded();
        QUICK_SLOTS[index] = null;
        paletteVersion++;
        saveQuickbar();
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
        ensureLoaded();
        selectInternal(new PaletteEntry(state, compatTag), true);
        saveQuickbar();
    }

    private static void selectInternal(PaletteEntry entry, boolean syncQuickSlot) {
        selectedEntry = entry;
        eyedropperArmed = false;
        RECENT.removeIf(existing -> existing.equals(entry));
        RECENT.addFirst(entry);
        while (RECENT.size() > MAX_RECENT) {
            RECENT.removeLast();
        }
        if (syncQuickSlot) {
            int existingIdx = -1;
            for (int i = 0; i < QUICK_SLOT_COUNT; i++) {
                if (entry.equals(QUICK_SLOTS[i])) {
                    existingIdx = i;
                    break;
                }
            }
            if (existingIdx >= 0) {
                selectedQuickSlot = existingIdx;
            } else if (QUICK_SLOTS[selectedQuickSlot] == null) {
                QUICK_SLOTS[selectedQuickSlot] = entry;
            }
        }
        paletteVersion++;
        EditorTools.PLACEMENT.onPaletteSelectionChanged(Minecraft.getInstance());
    }

    public static boolean isEyedropperArmed() {
        return eyedropperArmed;
    }

    public static void armEyedropper() {
        eyedropperArmed = true;
        paletteVersion++;
    }

    public static void toggleEyedropper() {
        eyedropperArmed = !eyedropperArmed;
        paletteVersion++;
    }

    public static void disarmEyedropper() {
        eyedropperArmed = false;
        paletteVersion++;
    }

    /**
     * Samples the block state under GUI pointer {@code (mouseX, mouseY)} via viewport raycasting,
     * resolving multiblock cores and placing the sampled entry into the 27-slot quickbar.
     *
     * @return {@code true} if a block was hit and sampled
     */
    public static boolean pickFromWorld(Minecraft client, double mouseX, double mouseY) {
        if (client.level == null) {
            return false;
        }
        ensureLoaded();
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
        PaletteEntry picked = new PaletteEntry(state, compatTag);
        int existingIdx = -1;
        int firstEmpty = -1;
        for (int i = 0; i < QUICK_SLOT_COUNT; i++) {
            if (picked.equals(QUICK_SLOTS[i])) {
                existingIdx = i;
                break;
            }
            if (firstEmpty < 0 && QUICK_SLOTS[i] == null) {
                firstEmpty = i;
            }
        }
        if (existingIdx >= 0) {
            selectedQuickSlot = existingIdx;
        } else {
            int targetSlot = firstEmpty >= 0 ? firstEmpty : selectedQuickSlot;
            QUICK_SLOTS[targetSlot] = picked;
            selectedQuickSlot = targetSlot;
        }
        selectInternal(picked, false);
        saveQuickbar();
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.translatable(
                    "message.openworldeditor.eyedropper_picked",
                    ModCompatRegistry.formatPaletteLabel(state, compatTag)));
        }
        return true;
    }

    public static void setHighRiskConfirmHandler(BiConsumer<HighRiskConfirmRequest, Runnable> handler) {
        highRiskConfirmHandler = handler;
    }

    /**
     * Runs {@code onConfirm} immediately if {@code state} is an ordinary block, or prompts the
     * user via {@link #highRiskConfirmHandler} when filling/planarizing a non-ordinary block.
     */
    public static void confirmIfHighRisk(String operationName, BlockState state, Runnable onConfirm) {
        if (onConfirm == null) {
            return;
        }
        if (BlockWriteClassifier.isOrdinaryBlock(state)) {
            onConfirm.run();
            return;
        }
        BiConsumer<HighRiskConfirmRequest, Runnable> handler = highRiskConfirmHandler;
        if (handler == null) {
            onConfirm.run();
            return;
        }
        handler.accept(new HighRiskConfirmRequest(operationName, state), onConfirm);
    }

    /** Sends a serverbound 2PC selection-fill request using {@link #selectedEntry()}. */
    public static void requestFillSelection(Minecraft client) {
        if (ClientHistoryManager.isServerBusy()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            }
            return;
        }
        if (ClientIrregularSelection.isPresent()) {
            long[] packed = ClientIrregularSelection.toPackedArray();
            BlockStateId stateId = selectedId();
            byte[] compatBytes = selectedCompatBytes();
            String label = ModCompatRegistry.formatPaletteLabel(selected(), selectedEntry().compatTag()).getString();
            String summary = "填充不规则选区 (" + packed.length + " 格) · " + label;
            confirmIfHighRisk("不规则选区填充", selected(), () -> {
                if (ClientHistoryManager.isServerBusy()) {
                    return;
                }
                ClientHistoryManager.markServerRequestStarted();
                EditorClientNetwork.sendPlaceBlocks(stateId, compatBytes, packed, true, summary);
            });
            return;
        }
        BlockBox box = EditorTools.BOX_SELECT.liveDisplayBox();
        if (box == null) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.no_selection"));
            }
            return;
        }
        BlockStateId stateId = selectedId();
        byte[] compatBytes = selectedCompatBytes();
        confirmIfHighRisk("选区填充", selected(), () -> {
            if (ClientHistoryManager.isServerBusy()) {
                return;
            }
            ClientHistoryManager.markServerRequestStarted();
            EditorClientNetwork.sendFillSelection(stateId, compatBytes);
        });
    }

    /** Clears (empties to air) all blocks inside the active rectangular or irregular selection via a 2PC transaction. */
    public static void requestClearSelection(Minecraft client) {
        if (ClientHistoryManager.isServerBusy()) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.translatable("message.openworldeditor.edit_busy"));
            }
            return;
        }
        if (ClientIrregularSelection.isPresent()) {
            long[] packed = ClientIrregularSelection.toPackedArray();
            String summary = "清空不规则选区 (" + packed.length + " 格)";
            ClientHistoryManager.markServerRequestStarted();
            EditorClientNetwork.sendPlaceBlocks(
                    BlockStateCodecHelper.toBlockStateId(Blocks.AIR.defaultBlockState()),
                    new byte[0],
                    packed,
                    true,
                    summary);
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
        EditorClientNetwork.sendFillSelection(
                BlockStateCodecHelper.toBlockStateId(Blocks.AIR.defaultBlockState()), null);
    }
}
