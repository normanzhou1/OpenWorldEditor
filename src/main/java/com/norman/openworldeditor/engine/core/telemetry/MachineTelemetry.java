package com.norman.openworldeditor.engine.core.telemetry;

import java.util.List;
import java.util.Objects;

/**
 * Pure-Java read-only machine telemetry snapshot streamed from the server to viewport telemetry
 * windows (energy, fluid tanks, progress/recipe, and non-empty inventory slots).
 */
public record MachineTelemetry(
        int x,
        int y,
        int z,
        String blockId,
        String displayName,
        boolean hasGui,
        boolean active,
        int progress,
        int maxProgress,
        String recipeLabel,
        EnergyInfo energy,
        List<FluidTankInfo> fluids,
        List<ItemSlotInfo> items) {

    public MachineTelemetry {
        Objects.requireNonNull(blockId, "blockId");
        Objects.requireNonNull(displayName, "displayName");
        recipeLabel = recipeLabel == null ? "" : recipeLabel;
        fluids = fluids == null ? List.of() : List.copyOf(fluids);
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record EnergyInfo(long stored, long capacity, String unit) {
        public EnergyInfo {
            unit = unit == null ? "HE" : unit;
        }
    }

    public record FluidTankInfo(String fluidName, int amount, int capacity, int colorArgb) {
        public FluidTankInfo {
            fluidName = fluidName == null ? "" : fluidName;
        }
    }

    public record ItemSlotInfo(String itemId, String displayName, int count) {
        public ItemSlotInfo {
            itemId = itemId == null ? "" : itemId;
            displayName = displayName == null ? "" : displayName;
        }
    }
}
