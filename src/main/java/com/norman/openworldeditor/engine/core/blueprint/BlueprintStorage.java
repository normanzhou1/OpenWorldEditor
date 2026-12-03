package com.norman.openworldeditor.engine.core.blueprint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * File-system helper for listing, saving, and loading {@code .indbp} blueprints under a dedicated
 * directory, with path-traversal protection and safe Unicode filename sanitization.
 */
public final class BlueprintStorage {

    public static final String EXTENSION = ".indbp";

    public record SavedEntry(String fileName, Path path, BlueprintMetadata metadata, long fileSizeBytes) {
    }

    private BlueprintStorage() {
    }

    /** Produces a safe filesystem basename without extension from {@code rawName}. */
    public static String sanitizeName(String rawName) {
        Objects.requireNonNull(rawName, "rawName");
        String trimmed = rawName.trim();
        if (trimmed.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
            trimmed = trimmed.substring(0, trimmed.length() - EXTENSION.length()).trim();
        }
        StringBuilder sb = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == '<' || c == '>' || c == ':' || c == '"'
                    || c == '/' || c == '\\' || c == '|' || c == '?' || c == '*') {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        String clean = sb.toString().trim();
        while (clean.endsWith(".")) {
            clean = clean.substring(0, clean.length() - 1).trim();
        }
        if (clean.isEmpty() || "..".equals(clean) || ".".equals(clean)) {
            throw new IllegalArgumentException("Blueprint name must contain valid filename characters");
        }
        if (clean.length() > 64) {
            clean = clean.substring(0, 64).trim();
        }
        return clean;
    }

    /** Writes {@code blueprint} to {@code directory/<sanitized>.indbp}. */
    public static Path save(Path directory, Blueprint blueprint) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(blueprint, "blueprint");
        String safe = sanitizeName(blueprint.metadata().name());
        Files.createDirectories(directory);
        Path target = directory.resolve(safe + EXTENSION).normalize();
        if (!target.startsWith(directory.normalize())) {
            throw new IllegalArgumentException("Resolved path escaped blueprint directory");
        }
        Files.write(target, BlueprintCodec.write(blueprint));
        return target;
    }

    /** Lists all valid {@code .indbp} files sorted case-insensitively by filename. */
    public static List<SavedEntry> list(Path directory) throws IOException {
        if (directory == null || !Files.isDirectory(directory)) {
            return List.of();
        }
        List<SavedEntry> entries = new ArrayList<>();
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION))
                    .forEach(path -> {
                        try {
                            byte[] bytes = Files.readAllBytes(path);
                            Blueprint bp = BlueprintCodec.read(bytes);
                            entries.add(new SavedEntry(
                                    path.getFileName().toString(),
                                    path,
                                    bp.metadata(),
                                    bytes.length));
                        } catch (Exception ignored) {
                            // Ignore corrupt/foreign files during directory listing.
                        }
                    });
        }
        entries.sort(Comparator.comparing(SavedEntry::fileName, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(entries);
    }

    /** Loads a single {@code .indbp} file via {@link BlueprintCodec#read(byte[])}. */
    public static Blueprint load(Path file) throws IOException {
        Objects.requireNonNull(file, "file");
        return BlueprintCodec.read(Files.readAllBytes(file));
    }
}
