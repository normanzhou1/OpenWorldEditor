package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Ephemeral server-side per-player clipboard store holding captured volumes and optional move-source
 * bounding boxes / sparse positions. Cleared on logout, dimension switch, or server stop.
 */
public final class ServerClipboardStore {

    public record ClipboardEntry(
            PalettedVolume<BlockState, CompoundTag> volume,
            BlockBox sourceBox,
            String dimension,
            String name,
            CopyStrategy defaultStrategy,
            boolean oneShotFullData,
            List<BlockPos> sourcePositions) {

        public ClipboardEntry(
                PalettedVolume<BlockState, CompoundTag> volume,
                BlockBox sourceBox,
                String dimension,
                String name,
                CopyStrategy defaultStrategy) {
            this(volume, sourceBox, dimension, name, defaultStrategy, false, null);
        }

        public ClipboardEntry(
                PalettedVolume<BlockState, CompoundTag> volume,
                BlockBox sourceBox,
                String dimension,
                String name,
                CopyStrategy defaultStrategy,
                boolean oneShotFullData) {
            this(volume, sourceBox, dimension, name, defaultStrategy, oneShotFullData, null);
        }
    }

    private static final Map<UUID, ClipboardEntry> CLIPBOARDS = new HashMap<>();
    private static final Map<UUID, ClipboardEntry> PLACEMENT_BLUEPRINTS = new HashMap<>();

    private ServerClipboardStore() {
    }

    public static void put(UUID playerId, ClipboardEntry entry) {
        CLIPBOARDS.put(playerId, entry);
    }

    public static Optional<ClipboardEntry> find(UUID playerId) {
        return Optional.ofNullable(CLIPBOARDS.get(playerId));
    }

    public static void putPlacementBlueprint(UUID playerId, ClipboardEntry entry) {
        PLACEMENT_BLUEPRINTS.put(playerId, entry);
    }

    public static Optional<ClipboardEntry> findPlacementBlueprint(UUID playerId) {
        return Optional.ofNullable(PLACEMENT_BLUEPRINTS.get(playerId));
    }

    public static void clearPlayer(UUID playerId) {
        CLIPBOARDS.remove(playerId);
        PLACEMENT_BLUEPRINTS.remove(playerId);
    }

    public static void clearAll() {
        CLIPBOARDS.clear();
        PLACEMENT_BLUEPRINTS.clear();
    }
}
