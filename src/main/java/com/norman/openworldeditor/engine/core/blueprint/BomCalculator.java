package com.norman.openworldeditor.engine.core.blueprint;

import com.norman.openworldeditor.engine.core.volume.PalettedVolume;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Computes deterministic non-air block material counts (Bill of Materials) from a {@link PalettedVolume}.
 */
public final class BomCalculator {

    public record Entry(String blockId, int count) {
    }

    public record Bom(List<Entry> entries, int totalNonAirBlocks) {
    }

    private BomCalculator() {
    }

    public static Bom compute(PalettedVolume<BlockStateId, ?> volume) {
        Objects.requireNonNull(volume, "volume");
        Map<String, Integer> counts = new HashMap<>();
        int total = volume.volume();
        int nonAir = 0;
        for (int i = 0; i < total; i++) {
            BlockStateId state = volume.valueAt(i);
            if (state == null || state.isAir()) {
                continue;
            }
            counts.merge(state.id(), 1, Integer::sum);
            nonAir++;
        }
        List<Entry> entries = new ArrayList<>(counts.size());
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            entries.add(new Entry(e.getKey(), e.getValue()));
        }
        entries.sort(Comparator.comparingInt(Entry::count).reversed().thenComparing(Entry::blockId));
        return new Bom(List.copyOf(entries), nonAir);
    }
}
