package com.norman.client.tool;

import com.norman.client.EditorClientNetwork;
import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import com.norman.openworldeditor.network.protocol.MachineTelemetryPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Pure client-side state manager for viewport machine telemetry windows (up to 4 simultaneous
 * pinned/unpinned cards), decoupled from LDLib2 UI classes.
 */
public final class ClientTelemetryManager {

    public static final int MAX_WINDOWS = 4;

    public static final class WindowEntry {
        public final BlockPos pos;
        public boolean pinned;
        public MachineTelemetry latest;
        public float left;
        public float top;

        WindowEntry(BlockPos pos, float left, float top) {
            this.pos = pos.immutable();
            this.left = left;
            this.top = top;
        }
    }

    private static final List<WindowEntry> ENTRIES = new ArrayList<>();
    private static int uiVersion = 1;
    private static volatile Consumer<BlockPos> openMachineGuiHandler;

    private ClientTelemetryManager() {
    }

    public static void setOpenMachineGuiHandler(Consumer<BlockPos> handler) {
        openMachineGuiHandler = handler;
    }

    public static void requestOpenMachineGui(BlockPos pos) {
        Consumer<BlockPos> handler = openMachineGuiHandler;
        if (handler != null && pos != null) {
            handler.accept(pos);
        }
    }

    public static int uiVersion() {
        return uiVersion;
    }

    public static List<WindowEntry> entries() {
        return List.copyOf(ENTRIES);
    }

    /**
     * Opens or focuses a telemetry window for {@code rawPos}; replaces the unpinned window if one
     * exists, or opens a new card (up to {@link #MAX_WINDOWS}).
     */
    public static void openOrFocus(Minecraft client, BlockPos rawPos) {
        if (rawPos == null) {
            return;
        }
        BlockPos immutable = rawPos.immutable();
        for (WindowEntry existing : ENTRIES) {
            if (existing.pos.equals(immutable)) {
                EditorClientNetwork.sendSubscribeTelemetry(immutable, true);
                uiVersion++;
                return;
            }
        }
        WindowEntry unpinned = null;
        for (WindowEntry entry : ENTRIES) {
            if (!entry.pinned) {
                unpinned = entry;
                break;
            }
        }
        if (unpinned != null) {
            EditorClientNetwork.sendSubscribeTelemetry(unpinned.pos, false);
            ENTRIES.remove(unpinned);
        } else if (ENTRIES.size() >= MAX_WINDOWS) {
            WindowEntry oldest = ENTRIES.remove(0);
            EditorClientNetwork.sendSubscribeTelemetry(oldest.pos, false);
        }
        int idx = ENTRIES.size();
        float defaultLeft = 140.0f + idx * 24.0f;
        float defaultTop = 44.0f + idx * 22.0f;
        ENTRIES.add(new WindowEntry(immutable, defaultLeft, defaultTop));
        EditorClientNetwork.sendSubscribeTelemetry(immutable, true);
        uiVersion++;
    }

    public static void togglePin(BlockPos pos) {
        for (WindowEntry entry : ENTRIES) {
            if (entry.pos.equals(pos)) {
                entry.pinned = !entry.pinned;
                uiVersion++;
                return;
            }
        }
    }

    public static void setPosition(BlockPos pos, float left, float top) {
        for (WindowEntry entry : ENTRIES) {
            if (entry.pos.equals(pos)) {
                entry.left = left;
                entry.top = top;
                return;
            }
        }
    }

    public static void close(BlockPos pos) {
        if (pos == null) {
            return;
        }
        if (ENTRIES.removeIf(e -> e.pos.equals(pos))) {
            EditorClientNetwork.sendSubscribeTelemetry(pos, false);
            uiVersion++;
        }
    }

    public static void closeAll() {
        if (ENTRIES.isEmpty()) {
            return;
        }
        ENTRIES.clear();
        EditorClientNetwork.sendClearTelemetry();
        uiVersion++;
    }

    public static void resubscribeAll() {
        for (WindowEntry entry : ENTRIES) {
            EditorClientNetwork.sendSubscribeTelemetry(entry.pos, true);
        }
    }

    public static void onServerTelemetry(Minecraft client, MachineTelemetryPayload payload) {
        if (payload == null) {
            return;
        }
        BlockPos target = new BlockPos(payload.x(), payload.y(), payload.z());
        if (!payload.valid() || payload.telemetry() == null) {
            boolean removed = ENTRIES.removeIf(e -> e.pos.equals(target));
            if (removed) {
                uiVersion++;
                if (client != null && client.player != null) {
                    client.player.sendOverlayMessage(Component.literal("该方块不是可遥测机器或容器"));
                }
            }
            return;
        }
        MachineTelemetry t = payload.telemetry();
        BlockPos corePos = new BlockPos(t.x(), t.y(), t.z());
        for (WindowEntry entry : ENTRIES) {
            if (entry.pos.equals(target) || entry.pos.equals(corePos)) {
                entry.latest = t;
                uiVersion++;
                return;
            }
        }
    }
}
