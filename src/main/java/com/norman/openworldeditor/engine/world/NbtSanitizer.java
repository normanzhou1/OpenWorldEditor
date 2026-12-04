package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.blueprint.CopyStrategy;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Sanitizes and serializes block-entity {@link CompoundTag} payloads for blueprints and clipboard
 * transfers under {@link CopyStrategy#SMART_COPY} vs. {@link CopyStrategy#FULL_DATA}.
 */
public final class NbtSanitizer {

    private static final long MAX_TAG_BYTES = 2_097_152L;

    private static final Set<String> PRESERVED_COMPAT_SUBTREES = Set.of("hbm_bulk");

    private static final Set<String> STRIPPED_SMART_KEYS = Set.of(
            "Items",
            "Inventory",
            "FluidTanks",
            "Energy",
            "energy",
            "Fuel",
            "CookTime",
            "BurnTime",
            "RecordItem",
            "Book",
            "LootTable",
            "LootTableSeed");

    private NbtSanitizer() {
    }

    /**
     * Returns a sanitized deep copy of {@code raw}. Always removes stale world coordinates
     * ({@code x}, {@code y}, {@code z}); under {@link CopyStrategy#SMART_COPY}, strips inventory,
     * energy, fluid, and loot payloads recursively to prevent item duplication.
     */
    public static CompoundTag sanitize(CompoundTag raw, CopyStrategy strategy) {
        if (raw == null) {
            return null;
        }
        CompoundTag copy = raw.copy();
        copy.remove("x");
        copy.remove("y");
        copy.remove("z");
        if (strategy == CopyStrategy.SMART_COPY) {
            stripSensitiveFields(copy);
        }
        return copy;
    }

    private static void stripSensitiveFields(CompoundTag tag) {
        List<String> toRemove = null;
        for (String key : tag.keySet()) {
            if (PRESERVED_COMPAT_SUBTREES.contains(key)) {
                continue;
            }
            if (STRIPPED_SMART_KEYS.contains(key)) {
                if (toRemove == null) {
                    toRemove = new ArrayList<>();
                }
                toRemove.add(key);
            }
        }
        if (toRemove != null) {
            for (String key : toRemove) {
                tag.remove(key);
            }
        }
        for (String key : tag.keySet()) {
            if (PRESERVED_COMPAT_SUBTREES.contains(key)) {
                continue;
            }
            Tag child = tag.get(key);
            if (child instanceof CompoundTag nested) {
                stripSensitiveFields(nested);
            } else if (child instanceof ListTag list) {
                stripList(list);
            }
        }
    }

    private static void stripList(ListTag list) {
        for (int i = 0; i < list.size(); i++) {
            Tag element = list.get(i);
            if (element instanceof CompoundTag nested) {
                stripSensitiveFields(nested);
            } else if (element instanceof ListTag nestedList) {
                stripList(nestedList);
            }
        }
    }

    public static byte[] encodeTag(CompoundTag tag) {
        if (tag == null) {
            return new byte[0];
        }
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (DataOutputStream out = new DataOutputStream(baos)) {
                NbtIo.write(tag, out);
            }
            return baos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode CompoundTag", e);
        }
    }

    public static CompoundTag decodeTag(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            return NbtIo.read(in, NbtAccounter.create(MAX_TAG_BYTES));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to decode CompoundTag", e);
        }
    }
}
