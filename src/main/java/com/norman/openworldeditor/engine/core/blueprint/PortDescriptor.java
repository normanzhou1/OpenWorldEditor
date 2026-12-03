package com.norman.openworldeditor.engine.core.blueprint;

import java.util.Locale;
import java.util.Objects;

/**
 * One connection point of a blueprint, recorded in the metadata so a paste preview and the X-Ray
 * layer can show ports without loading the full volume.
 *
 * @param x         relative X coordinate, in {@code [0, sizeX)}
 * @param y         relative Y coordinate, in {@code [0, sizeY)}
 * @param z         relative Z coordinate, in {@code [0, sizeZ)}
 * @param direction facing, e.g. {@code NORTH}, {@code UP}; upper-cased on construction
 * @param type      resource kind, e.g. {@code ENERGY}, {@code FLUID}, {@code ITEM}
 * @param flow      {@code INPUT}, {@code OUTPUT} or {@code BIDIRECTIONAL}
 */
public record PortDescriptor(int x, int y, int z, String direction, String type, String flow) {

    public PortDescriptor {
        direction = normalise(direction, "direction");
        type = normalise(type, "type");
        flow = normalise(flow, "flow");
    }

    private static String normalise(String raw, String field) {
        Objects.requireNonNull(raw, field);
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }

    @Override
    public String toString() {
        return type + "/" + flow + "@" + x + "," + y + "," + z + " " + direction;
    }
}
