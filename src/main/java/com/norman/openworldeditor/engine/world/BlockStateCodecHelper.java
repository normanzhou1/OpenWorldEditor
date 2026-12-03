package com.norman.openworldeditor.engine.world;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Bidirectional conversion between Minecraft's live {@link BlockState} and the loader-neutral
 * {@link BlockStateId} used on the wire and in {@code .indbp} blueprints.
 */
public final class BlockStateCodecHelper {

    private BlockStateCodecHelper() {
    }

    /** Serializes {@code state} into a canonical string-id + sorted property map. */
    public static BlockStateId toBlockStateId(BlockState state) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        TreeMap<String, String> props = new TreeMap<>();
        for (Property<?> property : state.getProperties()) {
            props.put(property.getName(), propertyValueName(state, property));
        }
        return BlockStateId.of(key.toString(), props);
    }

    /** Resolves {@code id} against {@link BuiltInRegistries#BLOCK}, applying matching properties. */
    public static Optional<BlockState> fromBlockStateId(BlockStateId id) {
        Identifier ident = Identifier.tryParse(id.id());
        if (ident == null || !BuiltInRegistries.BLOCK.containsKey(ident)) {
            return Optional.empty();
        }
        Block block = BuiltInRegistries.BLOCK.getValue(ident);
        if (block == null) {
            return Optional.empty();
        }
        BlockState state = block.defaultBlockState();
        var definition = block.getStateDefinition();
        for (Map.Entry<String, String> entry : id.properties().entrySet()) {
            Property<?> property = definition.getProperty(entry.getKey());
            if (property != null) {
                state = applyPropertyValue(state, property, entry.getValue());
            }
        }
        return Optional.of(state);
    }

    private static <T extends Comparable<T>> String propertyValueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static <T extends Comparable<T>> BlockState applyPropertyValue(
            BlockState state, Property<T> property, String rawValue) {
        Optional<T> parsed = property.getValue(rawValue);
        return parsed.map(value -> state.setValue(property, value)).orElse(state);
    }
}
