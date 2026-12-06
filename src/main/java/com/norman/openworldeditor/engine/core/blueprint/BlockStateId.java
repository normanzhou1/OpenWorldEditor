package com.norman.openworldeditor.engine.core.blueprint;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * A block state as it is stored in a blueprint: the registry id plus its full property map.
 *
 * <p>Numeric registry ids are forbidden on the wire (requirement §3.2): they are not stable across
 * Minecraft versions, mod sets or loaders. The string id is the only thing two installations can
 * agree on.
 *
 * <p>Properties are kept in a {@link TreeMap}, so equal states have one canonical rendering. That
 * is what makes the codec's palette ordering deterministic and the bytes reproducible across
 * loaders.
 *
 * @param id         registry name such as {@code minecraft:stone}
 * @param properties property name to value, e.g. {@code {axis=y}}; sorted, never {@code null}
 */
public record BlockStateId(String id, SortedMap<String, String> properties) {

    public BlockStateId {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(properties, "properties");
        if (id.isBlank()) {
            throw new IllegalArgumentException("block state id must not be blank");
        }
        SortedMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> entry : properties.entrySet()) {
            String key = Objects.requireNonNull(entry.getKey(), "property name");
            String value = Objects.requireNonNull(entry.getValue(), "property value");
            if (key.isBlank()) {
                throw new IllegalArgumentException("property name must not be blank in " + id);
            }
            sorted.put(key, value);
        }
        properties = Collections.unmodifiableSortedMap(sorted);
    }

    /** A state without properties. */
    public static BlockStateId of(String id) {
        return new BlockStateId(id, Collections.emptySortedMap());
    }

    /** A state with properties; the map is copied and sorted. */
    public static BlockStateId of(String id, Map<String, String> properties) {
        return new BlockStateId(id, new TreeMap<>(properties));
    }

    /** Parses a canonical {@code id} or {@code id[k=v,...]} string produced by {@link #canonicalKey()}. */
    public static BlockStateId parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("block state id must not be blank");
        }
        String trimmed = raw.trim();
        int bracket = trimmed.indexOf('[');
        if (bracket < 0) {
            return of(trimmed);
        }
        if (!trimmed.endsWith("]")) {
            throw new IllegalArgumentException("Malformed block state id: " + raw);
        }
        String id = trimmed.substring(0, bracket).trim();
        String propBody = trimmed.substring(bracket + 1, trimmed.length() - 1).trim();
        if (propBody.isEmpty()) {
            return of(id);
        }
        SortedMap<String, String> props = new TreeMap<>();
        for (String pair : propBody.split(",")) {
            int eq = pair.indexOf('=');
            if (eq <= 0 || eq >= pair.length() - 1) {
                throw new IllegalArgumentException("Malformed block property in " + raw + ": " + pair);
            }
            props.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
        }
        return new BlockStateId(id, props);
    }

    /** True for {@code minecraft:air}; convenience for callers that treat air as empty. */
    public boolean isAir() {
        return "minecraft:air".equals(id);
    }

    /**
     * Canonical textual form, {@code id[prop=value,...]}, used for sorting, diagnostics and logs.
     * Equal states always produce the same string.
     */
    public String canonicalKey() {
        if (properties.isEmpty()) {
            return id;
        }
        StringBuilder builder = new StringBuilder(id).append('[');
        boolean first = true;
        for (Map.Entry<String, String> entry : properties.entrySet()) {
            if (!first) {
                builder.append(',');
            }
            builder.append(entry.getKey()).append('=').append(entry.getValue());
            first = false;
        }
        return builder.append(']').toString();
    }

    @Override
    public String toString() {
        return canonicalKey();
    }
}
