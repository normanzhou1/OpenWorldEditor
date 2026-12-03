package com.norman.openworldeditor.engine.core.blueprint;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * File-system helper for listing, saving, and loading {@code .indbp}, Litematica {@code .litematic},
 * and vanilla structure {@code .nbt} blueprints with path-traversal protection and Unicode filename
 * sanitization.
 */
public final class BlueprintStorage {

    public static final String EXTENSION = BlueprintFileFormat.INDBP.extension();

    public record SavedEntry(
            String fileName,
            Path path,
            BlueprintMetadata metadata,
            long fileSizeBytes,
            BlueprintFileFormat format,
            String sourceTag) {
    }

    public record SourceRoot(Path directory, String tag, int maxDepth) {
    }

    private BlueprintStorage() {
    }

    /** Produces a safe filesystem basename without extension from {@code rawName}. */
    public static String sanitizeName(String rawName) {
        Objects.requireNonNull(rawName, "rawName");
        String trimmed = BlueprintFileFormat.stripKnownExtension(rawName);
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

    /** Writes {@code blueprint} in native {@code .indbp} format. */
    public static Path save(Path directory, Blueprint blueprint) throws IOException {
        return save(directory, blueprint, BlueprintFileFormat.INDBP);
    }

    /** Writes {@code blueprint} to {@code directory/<sanitized><ext>} in {@code format}. */
    public static Path save(Path directory, Blueprint blueprint, BlueprintFileFormat format) throws IOException {
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(blueprint, "blueprint");
        Objects.requireNonNull(format, "format");
        String safe = sanitizeName(blueprint.metadata().name());
        Files.createDirectories(directory);
        Path target = directory.resolve(safe + format.extension()).normalize();
        if (!target.startsWith(directory.normalize())) {
            throw new IllegalArgumentException("Resolved path escaped blueprint directory");
        }
        byte[] encoded = switch (format) {
            case INDBP -> BlueprintCodec.write(blueprint);
            case LITEMATIC -> LitematicaCodec.write(blueprint);
            case VANILLA_NBT -> VanillaStructureCodec.write(blueprint);
        };
        Files.write(target, encoded);
        return target;
    }

    /** Lists all supported blueprint files in {@code directory} sorted case-insensitively. */
    public static List<SavedEntry> list(Path directory) throws IOException {
        if (directory == null) {
            return List.of();
        }
        return listRoots(List.of(new SourceRoot(directory, "蓝图库", 1)));
    }

    /** Scans multiple blueprint roots ({@code blueprints/}, {@code schematics/}, etc.) up to depth. */
    public static List<SavedEntry> listRoots(List<SourceRoot> roots) throws IOException {
        if (roots == null || roots.isEmpty()) {
            return List.of();
        }
        List<SavedEntry> entries = new ArrayList<>();
        Set<Path> seenPaths = new HashSet<>();
        for (SourceRoot root : roots) {
            if (root.directory() == null || !Files.isDirectory(root.directory())) {
                continue;
            }
            int depth = Math.max(1, root.maxDepth());
            try (Stream<Path> stream = Files.walk(root.directory(), depth)) {
                stream.filter(Files::isRegularFile)
                        .forEach(path -> {
                            Path normalized = path.toAbsolutePath().normalize();
                            if (!seenPaths.add(normalized)) {
                                return;
                            }
                            BlueprintFileFormat format = BlueprintFileFormat
                                    .fromFileName(path.getFileName().toString())
                                    .orElse(null);
                            if (format == null) {
                                return;
                            }
                            try {
                                Blueprint bp = load(path);
                                long fileSize = Files.size(path);
                                entries.add(new SavedEntry(
                                        path.getFileName().toString(),
                                        path,
                                        bp.metadata(),
                                        fileSize,
                                        format,
                                        root.tag()));
                            } catch (Exception ignored) {
                                // Ignore corrupt/foreign files during directory scanning.
                            }
                        });
            }
        }
        entries.sort(Comparator.comparing(SavedEntry::fileName, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(entries);
    }

    /** Auto-detects format by extension and parses {@code file} into a canonical {@link Blueprint}. */
    public static Blueprint load(Path file) throws IOException {
        Objects.requireNonNull(file, "file");
        String fileName = file.getFileName() != null ? file.getFileName().toString() : "";
        BlueprintFileFormat format = BlueprintFileFormat.fromFileName(fileName)
                .orElseThrow(() -> new BlueprintFormatException("Unsupported blueprint extension: " + fileName));
        byte[] bytes = Files.readAllBytes(file);
        return switch (format) {
            case INDBP -> BlueprintCodec.read(bytes);
            case LITEMATIC -> LitematicaCodec.read(bytes, fileName);
            case VANILLA_NBT -> VanillaStructureCodec.read(bytes, fileName);
        };
    }
}
