package com.norman.openworldeditor.engine.core.blueprint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * The JSON metadata block of a {@code .indbp} file (requirement §3.2).
 *
 * <p>It lives outside the compressed payload so tools can list blueprints without inflating them,
 * and it is the source of truth for the volume dimensions: the binary body carries indices only.
 *
 * <p>Unknown JSON keys are ignored on read (forward compatibility); unknown or missing
 * <em>required</em> values are a {@link BlueprintFormatException}.
 *
 * @param name                human readable blueprint name
 * @param author              free-form author string, empty when unknown
 * @param sizeX               volume extent along X
 * @param sizeY               volume extent along Y
 * @param sizeZ               volume extent along Z
 * @param mcVersion           Minecraft version the blueprint was captured on, e.g. {@code 26.2}
 * @param requiredMods        mod id to version range, e.g. {@code ntm_next -> >=1.0.1}
 * @param copyStrategy        how much block-entity data the payload carries
 * @param ports             discovered connection points, possibly empty
 * @param thumbnailPngBase64 optional base64 PNG preview, {@code null} when absent
 */
public record BlueprintMetadata(
        String name,
        String author,
        int sizeX,
        int sizeY,
        int sizeZ,
        String mcVersion,
        SortedMap<String, String> requiredMods,
        CopyStrategy copyStrategy,
        List<PortDescriptor> ports,
        String thumbnailPngBase64) {

    public BlueprintMetadata {
        name = requireText(name, "name");
        author = author == null ? "" : author;
        mcVersion = requireText(mcVersion, "mcVersion");
        Objects.requireNonNull(requiredMods, "requiredMods");
        Objects.requireNonNull(copyStrategy, "copyStrategy");
        ports = List.copyOf(Objects.requireNonNull(ports, "ports"));
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            throw new IllegalArgumentException(
                    "blueprint size must be positive, got " + sizeX + "x" + sizeY + "x" + sizeZ);
        }
        SortedMap<String, String> sortedMods = new TreeMap<>();
        for (Map.Entry<String, String> entry : requiredMods.entrySet()) {
            sortedMods.put(requireText(entry.getKey(), "requiredMods key"),
                    Objects.requireNonNull(entry.getValue(), "requiredMods value"));
        }
        requiredMods = Collections.unmodifiableSortedMap(sortedMods);
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    /** Convenience constructor for a blueprint with no ports and no thumbnail. */
    public static BlueprintMetadata of(String name, String author, int sizeX, int sizeY, int sizeZ, String mcVersion) {
        return new BlueprintMetadata(name, author, sizeX, sizeY, sizeZ, mcVersion,
                Collections.emptySortedMap(), CopyStrategy.SMART_COPY, List.of(), null);
    }

    /** Serialises to the JSON object written between the header and the payload. */
    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("name", name);
        root.addProperty("author", author);

        JsonArray size = new JsonArray();
        size.add(sizeX);
        size.add(sizeY);
        size.add(sizeZ);
        root.add("size", size);

        root.addProperty("mcVersion", mcVersion);

        JsonObject mods = new JsonObject();
        requiredMods.forEach(mods::addProperty);
        root.add("requiredMods", mods);

        root.addProperty("copyStrategy", copyStrategy.name());

        JsonArray portsJson = new JsonArray();
        for (PortDescriptor port : ports) {
            JsonObject entry = new JsonObject();
            JsonArray relPos = new JsonArray();
            relPos.add(port.x());
            relPos.add(port.y());
            relPos.add(port.z());
            entry.add("relPos", relPos);
            entry.addProperty("dir", port.direction());
            entry.addProperty("type", port.type());
            entry.addProperty("flow", port.flow());
            portsJson.add(entry);
        }
        root.add("portsSummary", portsJson);

        if (thumbnailPngBase64 != null) {
            root.addProperty("thumbnailPngBase64", thumbnailPngBase64);
        }
        return root;
    }

    /** Parses the metadata object, rejecting anything structurally invalid. */
    public static BlueprintMetadata fromJson(JsonObject root) throws BlueprintFormatException {
        if (root == null) {
            throw new BlueprintFormatException("metadata JSON is not an object");
        }
        String name = requiredString(root, "name");
        String author = optionalString(root, "author", "");

        JsonElement sizeElement = root.get("size");
        if (sizeElement == null || !sizeElement.isJsonArray() || sizeElement.getAsJsonArray().size() != 3) {
            throw new BlueprintFormatException("metadata \"size\" must be an array of three integers");
        }
        JsonArray size = sizeElement.getAsJsonArray();
        int sizeX = arrayInt(size, 0, "size[0]");
        int sizeY = arrayInt(size, 1, "size[1]");
        int sizeZ = arrayInt(size, 2, "size[2]");
        if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
            throw new BlueprintFormatException(
                    "metadata size must be positive, got " + sizeX + "x" + sizeY + "x" + sizeZ);
        }

        String mcVersion = requiredString(root, "mcVersion");

        SortedMap<String, String> requiredMods = new TreeMap<>();
        JsonElement modsElement = root.get("requiredMods");
        if (modsElement != null && !modsElement.isJsonNull()) {
            if (!modsElement.isJsonObject()) {
                throw new BlueprintFormatException("metadata \"requiredMods\" must be an object");
            }
            for (Map.Entry<String, JsonElement> entry : modsElement.getAsJsonObject().entrySet()) {
                if (!entry.getValue().isJsonPrimitive()) {
                    throw new BlueprintFormatException(
                            "metadata requiredMods[\"" + entry.getKey() + "\"] must be a string");
                }
                requiredMods.put(entry.getKey(), entry.getValue().getAsString());
            }
        }

        CopyStrategy copyStrategy = CopyStrategy.parse(
                root.has("copyStrategy") ? root.get("copyStrategy").getAsString() : null, "copyStrategy");

        List<PortDescriptor> ports = new ArrayList<>();
        JsonElement portsElement = root.get("portsSummary");
        if (portsElement != null && !portsElement.isJsonNull()) {
            if (!portsElement.isJsonArray()) {
                throw new BlueprintFormatException("metadata \"portsSummary\" must be an array");
            }
            for (JsonElement portElement : portsElement.getAsJsonArray()) {
                ports.add(parsePort(portElement));
            }
        }

        String thumbnail = null;
        JsonElement thumbnailElement = root.get("thumbnailPngBase64");
        if (thumbnailElement != null && !thumbnailElement.isJsonNull()) {
            if (!thumbnailElement.isJsonPrimitive()) {
                throw new BlueprintFormatException("metadata \"thumbnailPngBase64\" must be a string");
            }
            thumbnail = thumbnailElement.getAsString();
        }

        try {
            return new BlueprintMetadata(name, author, sizeX, sizeY, sizeZ, mcVersion,
                    requiredMods, copyStrategy, ports, thumbnail);
        } catch (IllegalArgumentException error) {
            throw new BlueprintFormatException("invalid metadata: " + error.getMessage(), error);
        }
    }

    private static PortDescriptor parsePort(JsonElement element) throws BlueprintFormatException {
        if (!element.isJsonObject()) {
            throw new BlueprintFormatException("each portsSummary entry must be an object");
        }
        JsonObject port = element.getAsJsonObject();
        JsonElement relPosElement = port.get("relPos");
        if (relPosElement == null || !relPosElement.isJsonArray() || relPosElement.getAsJsonArray().size() != 3) {
            throw new BlueprintFormatException("port \"relPos\" must be an array of three integers");
        }
        JsonArray relPos = relPosElement.getAsJsonArray();
        try {
            return new PortDescriptor(
                    arrayInt(relPos, 0, "relPos[0]"),
                    arrayInt(relPos, 1, "relPos[1]"),
                    arrayInt(relPos, 2, "relPos[2]"),
                    requiredString(port, "dir"),
                    requiredString(port, "type"),
                    requiredString(port, "flow"));
        } catch (IllegalArgumentException error) {
            throw new BlueprintFormatException("invalid port: " + error.getMessage(), error);
        }
    }

    private static int arrayInt(JsonArray array, int index, String field) throws BlueprintFormatException {
        JsonElement element = array.get(index);
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new BlueprintFormatException("metadata " + field + " must be a number");
        }
        return element.getAsInt();
    }

    private static String requiredString(JsonObject root, String field) throws BlueprintFormatException {
        JsonElement element = root.get(field);
        if (element == null || !element.isJsonPrimitive()) {
            throw new BlueprintFormatException("metadata is missing \"" + field + "\"");
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (!primitive.isString()) {
            throw new BlueprintFormatException("metadata \"" + field + "\" must be a string");
        }
        return primitive.getAsString();
    }

    private static String optionalString(JsonObject root, String field, String fallback) throws BlueprintFormatException {
        JsonElement element = root.get(field);
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw new BlueprintFormatException("metadata \"" + field + "\" must be a string");
        }
        return element.getAsString();
    }
}
