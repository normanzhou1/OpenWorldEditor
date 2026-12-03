package com.norman.openworldeditor.engine.core.blueprint;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Supported blueprint and schematic file formats for save/export and load/import.
 */
public enum BlueprintFileFormat {
    INDBP(BlueprintFormat.EXTENSION, "OpenWorldEditor (.indbp)", "INDBP"),
    LITEMATIC(".litematic", "Litematica (.litematic)", "LITEMATIC"),
    VANILLA_NBT(".nbt", "原版结构 (.nbt)", "NBT");

    private final String extension;
    private final String displayName;
    private final String badge;

    BlueprintFileFormat(String extension, String displayName, String badge) {
        this.extension = extension;
        this.displayName = displayName;
        this.badge = badge;
    }

    public String extension() {
        return extension;
    }

    public String displayName() {
        return displayName;
    }

    public String badge() {
        return badge;
    }

    /** Detects a supported format by file extension, ignoring case. */
    public static Optional<BlueprintFileFormat> fromFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return Optional.empty();
        }
        String lower = fileName.trim().toLowerCase(Locale.ROOT);
        for (BlueprintFileFormat format : values()) {
            if (lower.endsWith(format.extension)) {
                return Optional.of(format);
            }
        }
        return Optional.empty();
    }

    /** Removes any known blueprint extension suffix from {@code name}. */
    public static String stripKnownExtension(String name) {
        Objects.requireNonNull(name, "name");
        String trimmed = name.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        for (BlueprintFileFormat format : values()) {
            if (lower.endsWith(format.extension)) {
                return trimmed.substring(0, trimmed.length() - format.extension.length()).trim();
            }
        }
        return trimmed;
    }
}
