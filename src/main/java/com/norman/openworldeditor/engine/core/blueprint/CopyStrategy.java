package com.norman.openworldeditor.engine.core.blueprint;

/**
 * How much block-entity data a blueprint carries.
 *
 * <p>{@link #SMART_COPY} is the default and the only mode available without an explicit server
 * permission (requirement §0.6): inventories, fluid tanks, energy buffers and global network
 * pointers are stripped so a paste cannot duplicate items. {@link #FULL_DATA} keeps everything and
 * is reserved for creative mode or the {@code openworldeditor.copy.full_nbt} permission node.
 */
public enum CopyStrategy {

    SMART_COPY,
    FULL_DATA;

    /** Lenient parse used by the metadata reader; throws a format error on unknown values. */
    public static CopyStrategy parse(String raw, String field) throws BlueprintFormatException {
        if (raw == null) {
            throw new BlueprintFormatException("metadata is missing \"" + field + "\"");
        }
        for (CopyStrategy strategy : values()) {
            if (strategy.name().equalsIgnoreCase(raw)) {
                return strategy;
            }
        }
        throw new BlueprintFormatException(
                "unknown copyStrategy \"" + raw + "\"; expected one of SMART_COPY, FULL_DATA");
    }
}
