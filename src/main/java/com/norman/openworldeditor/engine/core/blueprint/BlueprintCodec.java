package com.norman.openworldeditor.engine.core.blueprint;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.norman.openworldeditor.engine.core.volume.PackedPos;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Reads and writes the {@code .indbp} blueprint container.
 *
 * <p><strong>Deterministic by construction.</strong> The palette is written in canonical sorted
 * order (id, then property rendering), block entities in ascending packed position, and indices
 * are bit-packed little-endian. Two volumes with equal content therefore produce byte-identical
 * files regardless of the order blocks were captured or rotated in — which is what lets the Fabric
 * and NeoForge builds exchange blueprints and lets tests assert idempotence at the byte level.
 *
 * <p><strong>Payload layout (decompressed, big-endian, VarInts are LEB128):</strong>
 *
 * <pre>
 *   VarInt   paletteSize
 *   repeat   VarInt idLen, UTF-8 id, VarInt propCount, repeat (VarInt keyLen, key, VarInt valueLen, value)
 *   byte     bitsPerIndex           (1..16)
 *   VarInt   packedLength, packed bytes, ceil(cells * bits / 8), index i at bit i*bits, LSB first
 *   VarInt   blockEntityCount, repeat (long packedPos, VarInt nbtLength, nbt bytes)
 *   VarInt   multiblockCount, repeat (long packedPos, VarInt sizeX, sizeY, sizeZ, VarInt typeLength, type)
 * </pre>
 *
 * <p>Every failure mode throws {@link BlueprintFormatException} naming the offending field: a
 * blueprint that will not load must never silently load as something else.
 */
public final class BlueprintCodec {

    /** Canonical palette order: registry id, then the rendered property map. */
    private static final Comparator<BlockStateId> STATE_ORDER =
            Comparator.comparing(BlockStateId::id).thenComparing(BlockStateId::canonicalKey);

    /** Guard against absurd strings in a hostile file. */
    private static final int MAX_STRING_BYTES = 64 * 1024;

    private BlueprintCodec() {
    }

    /** Serialises a blueprint to a fresh byte array. */
    public static byte[] write(Blueprint blueprint) throws IOException {
        Objects.requireNonNull(blueprint, "blueprint");

        byte[] metadata = blueprint.metadata().toJson().toString().getBytes(StandardCharsets.UTF_8);
        if (metadata.length > BlueprintFormat.MAX_METADATA_BYTES) {
            throw new BlueprintFormatException(
                    "metadata is " + metadata.length + " bytes, limit is " + BlueprintFormat.MAX_METADATA_BYTES);
        }

        byte[] payload = gzip(encodePayload(blueprint));
        if (payload.length > BlueprintFormat.MAX_PAYLOAD_BYTES) {
            throw new BlueprintFormatException(
                    "compressed payload is " + payload.length + " bytes, limit is " + BlueprintFormat.MAX_PAYLOAD_BYTES);
        }

        ByteArrayOutputStream buffer = new ByteArrayOutputStream(metadata.length + payload.length + 16);
        DataOutputStream out = new DataOutputStream(buffer);
        out.write(BlueprintFormat.MAGIC);
        out.writeShort(BlueprintFormat.VERSION);
        out.writeInt(metadata.length);
        out.write(metadata);
        out.writeInt(payload.length);
        out.write(payload);
        out.flush();
        return buffer.toByteArray();
    }

    /** Writes a blueprint to a stream without closing it. */
    public static void write(OutputStream target, Blueprint blueprint) throws IOException {
        target.write(write(blueprint));
        target.flush();
    }

    /** Parses a blueprint from a complete byte array. */
    public static Blueprint read(byte[] bytes) throws IOException {
        Objects.requireNonNull(bytes, "bytes");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            byte[] magic = new byte[BlueprintFormat.MAGIC.length];
            in.readFully(magic);
            if (!Arrays.equals(magic, BlueprintFormat.MAGIC)) {
                throw new BlueprintFormatException(
                        "not a blueprint: expected magic \"INDB\", got \"" + printable(magic) + "\"");
            }

            int version = in.readUnsignedShort();
            if (version != BlueprintFormat.VERSION) {
                throw new BlueprintFormatException(
                        "unsupported blueprint formatVersion " + version + "; this build reads " + BlueprintFormat.VERSION);
            }

            int metadataLength = in.readInt();
            if (metadataLength <= 0 || metadataLength > BlueprintFormat.MAX_METADATA_BYTES) {
                throw new BlueprintFormatException("invalid metadata length " + metadataLength);
            }
            byte[] metadataBytes = new byte[metadataLength];
            in.readFully(metadataBytes);

            BlueprintMetadata metadata = parseMetadata(metadataBytes);

            int payloadLength = in.readInt();
            if (payloadLength <= 0 || payloadLength > BlueprintFormat.MAX_PAYLOAD_BYTES) {
                throw new BlueprintFormatException("invalid payload length " + payloadLength);
            }
            byte[] payload = new byte[payloadLength];
            in.readFully(payload);

            if (in.available() != 0) {
                throw new BlueprintFormatException(in.available() + " unexpected trailing byte(s) after the payload");
            }

            return decodePayload(gunzip(payload), metadata);
        } catch (EOFException truncated) {
            throw new BlueprintFormatException("blueprint is truncated", truncated);
        }
    }

    /** Reads a blueprint from a stream; the stream is drained but not closed. */
    public static Blueprint read(InputStream source) throws IOException {
        return read(source.readAllBytes());
    }

    // ---------------------------------------------------------------- metadata

    private static BlueprintMetadata parseMetadata(byte[] utf8) throws BlueprintFormatException {
        String json = new String(utf8, StandardCharsets.UTF_8);
        try {
            var element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                throw new BlueprintFormatException("metadata JSON must be an object");
            }
            JsonObject root = element.getAsJsonObject();
            return BlueprintMetadata.fromJson(root);
        } catch (JsonParseException malformed) {
            throw new BlueprintFormatException("metadata JSON is malformed: " + malformed.getMessage(), malformed);
        }
    }

    // ---------------------------------------------------------------- encoding

    private static byte[] encodePayload(Blueprint blueprint) throws IOException {
        PalettedVolume<BlockStateId, byte[]> volume = blueprint.volume();
        int cells = volume.volume();

        TreeSet<BlockStateId> distinct = new TreeSet<>(STATE_ORDER);
        for (int i = 0; i < cells; i++) {
            distinct.add(volume.valueAt(i));
        }
        if (distinct.size() > BlueprintFormat.MAX_PALETTE_SIZE) {
            throw new BlueprintFormatException(
                    "palette has " + distinct.size() + " states, limit is " + BlueprintFormat.MAX_PALETTE_SIZE);
        }

        List<BlockStateId> palette = new ArrayList<>(distinct);
        Map<BlockStateId, Integer> idOf = new HashMap<>();
        for (int i = 0; i < palette.size(); i++) {
            idOf.put(palette.get(i), i);
        }

        int bits = bitsFor(palette.size());
        byte[] packed = packIndices(volume, idOf, bits);

        ByteArrayOutputStream buffer = new ByteArrayOutputStream(64 + palette.size() * 24 + packed.length);
        DataOutputStream out = new DataOutputStream(buffer);

        writeVarInt(out, palette.size());
        for (BlockStateId state : palette) {
            writeString(out, state.id());
            writeVarInt(out, state.properties().size());
            for (Map.Entry<String, String> property : state.properties().entrySet()) {
                writeString(out, property.getKey());
                writeString(out, property.getValue());
            }
        }

        out.writeByte(bits);
        writeVarInt(out, packed.length);
        out.write(packed);

        List<Long> positions = new ArrayList<>(volume.blockEntities().keySet());
        positions.sort(null);
        writeVarInt(out, positions.size());
        for (Long position : positions) {
            byte[] payload = volume.blockEntities().get(position);
            out.writeLong(position);
            writeVarInt(out, payload.length);
            out.write(payload);
        }

        writeVarInt(out, blueprint.cores().size());
        for (MultiblockCore core : blueprint.cores()) {
            out.writeLong(PackedPos.pack(core.x(), core.y(), core.z()));
            writeVarInt(out, core.sizeX());
            writeVarInt(out, core.sizeY());
            writeVarInt(out, core.sizeZ());
            writeString(out, core.type());
        }

        out.flush();
        return buffer.toByteArray();
    }

    private static byte[] packIndices(PalettedVolume<BlockStateId, byte[]> volume,
                                      Map<BlockStateId, Integer> idOf, int bits) {
        int cells = volume.volume();
        byte[] packed = new byte[(int) (((long) cells * bits + 7) / 8)];
        long bit = 0L;
        for (int cell = 0; cell < cells; cell++) {
            int id = idOf.get(volume.valueAt(cell));
            for (int b = 0; b < bits; b++) {
                if (((id >>> b) & 1) != 0) {
                    int position = (int) (bit + b);
                    packed[position >>> 3] |= (byte) (1 << (position & 7));
                }
            }
            bit += bits;
        }
        return packed;
    }

    /** Minimum bits per index for {@code paletteSize} distinct values, never below 1. */
    static int bitsFor(int paletteSize) {
        if (paletteSize <= 1) {
            return 1;
        }
        return 32 - Integer.numberOfLeadingZeros(paletteSize - 1);
    }

    // ---------------------------------------------------------------- decoding

    private static Blueprint decodePayload(byte[] payload, BlueprintMetadata metadata) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));

        int paletteSize = readVarInt(in);
        if (paletteSize < 1 || paletteSize > BlueprintFormat.MAX_PALETTE_SIZE) {
            throw new BlueprintFormatException("invalid palette size " + paletteSize);
        }

        List<BlockStateId> palette = new ArrayList<>(paletteSize);
        for (int index = 0; index < paletteSize; index++) {
            String id = readString(in);
            int propertyCount = readVarInt(in);
            if (propertyCount < 0 || propertyCount > 256) {
                throw new BlueprintFormatException(
                        "invalid property count " + propertyCount + " for palette entry " + index);
            }
            Map<String, String> properties = new HashMap<>();
            for (int property = 0; property < propertyCount; property++) {
                properties.put(readString(in), readString(in));
            }
            try {
                palette.add(BlockStateId.of(id, properties));
            } catch (IllegalArgumentException invalid) {
                throw new BlueprintFormatException(
                        "palette entry " + index + " is invalid: " + invalid.getMessage(), invalid);
            }
        }

        int bits = in.readUnsignedByte();
        if (bits < 1 || bits > 16) {
            throw new BlueprintFormatException("invalid bitsPerIndex " + bits);
        }
        if (paletteSize > (1 << bits)) {
            throw new BlueprintFormatException(
                    "palette of " + paletteSize + " values does not fit in " + bits + " bit(s)");
        }

        long cellsLong = (long) metadata.sizeX() * metadata.sizeY() * metadata.sizeZ();
        if (cellsLong > Integer.MAX_VALUE) {
            throw new BlueprintFormatException("blueprint volume is too large: " + cellsLong + " cells");
        }
        int cells = (int) cellsLong;
        int expectedPackedLength = (int) (((long) cells * bits + 7) / 8);

        int packedLength = readVarInt(in);
        if (packedLength != expectedPackedLength) {
            throw new BlueprintFormatException("index stream is " + packedLength
                    + " bytes but " + expectedPackedLength + " were expected for " + cells + " cells");
        }
        byte[] packed = new byte[packedLength];
        in.readFully(packed);

        PalettedVolume<BlockStateId, byte[]> volume =
                PalettedVolume.empty(metadata.sizeX(), metadata.sizeY(), metadata.sizeZ(), palette.get(0));
        long bit = 0L;
        for (int cell = 0; cell < cells; cell++) {
            int id = 0;
            for (int b = 0; b < bits; b++) {
                int position = (int) (bit + b);
                if ((packed[position >>> 3] & (1 << (position & 7))) != 0) {
                    id |= 1 << b;
                }
            }
            if (id >= paletteSize) {
                throw new BlueprintFormatException(
                        "cell " + cell + " references palette slot " + id + " but the palette has " + paletteSize);
            }
            volume.setAt(cell, palette.get(id));
            bit += bits;
        }

        int blockEntityCount = readVarInt(in);
        if (blockEntityCount < 0) {
            throw new BlueprintFormatException("invalid block entity count " + blockEntityCount);
        }
        for (int index = 0; index < blockEntityCount; index++) {
            long position = in.readLong();
            int x = PackedPos.unpackX(position);
            int y = PackedPos.unpackY(position);
            int z = PackedPos.unpackZ(position);
            if (x >= metadata.sizeX() || y >= metadata.sizeY() || z >= metadata.sizeZ()) {
                throw new BlueprintFormatException("block entity " + index + " at " + x + "," + y + "," + z
                        + " lies outside the volume");
            }
            int length = readVarInt(in);
            if (length < 0 || length > BlueprintFormat.MAX_PAYLOAD_BYTES) {
                throw new BlueprintFormatException("invalid block entity payload length " + length);
            }
            byte[] payloadBytes = new byte[length];
            in.readFully(payloadBytes);
            volume.putBlockEntity(x, y, z, payloadBytes);
        }

        int multiblockCount = readVarInt(in);
        if (multiblockCount < 0) {
            throw new BlueprintFormatException("invalid multiblock count " + multiblockCount);
        }
        List<MultiblockCore> cores = new ArrayList<>(multiblockCount);
        for (int index = 0; index < multiblockCount; index++) {
            long position = in.readLong();
            int sizeX = readVarInt(in);
            int sizeY = readVarInt(in);
            int sizeZ = readVarInt(in);
            String type = readString(in);
            try {
                cores.add(new MultiblockCore(
                        PackedPos.unpackX(position), PackedPos.unpackY(position), PackedPos.unpackZ(position),
                        sizeX, sizeY, sizeZ, type));
            } catch (IllegalArgumentException invalid) {
                throw new BlueprintFormatException(
                        "multiblock " + index + " is invalid: " + invalid.getMessage(), invalid);
            }
        }

        if (in.available() != 0) {
            throw new BlueprintFormatException(in.available() + " unexpected trailing byte(s) in the payload");
        }

        return new Blueprint(metadata, volume, cores);
    }

    // ---------------------------------------------------------------- primitives

    private static int readVarInt(DataInputStream in) throws IOException {
        int value = 0;
        for (int shift = 0; shift <= 35; shift += 7) {
            int current = in.readUnsignedByte();
            value |= (current & 0x7F) << shift;
            if ((current & 0x80) == 0) {
                return value;
            }
        }
        throw new BlueprintFormatException("malformed VarInt (more than 5 bytes)");
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        int remaining = value;
        while ((remaining & ~0x7F) != 0) {
            out.writeByte((remaining & 0x7F) | 0x80);
            remaining >>>= 7;
        }
        out.writeByte(remaining);
    }

    private static String readString(DataInputStream in) throws IOException {
        int length = readVarInt(in);
        if (length < 0 || length > MAX_STRING_BYTES) {
            throw new BlueprintFormatException("invalid string length " + length);
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_STRING_BYTES) {
            throw new BlueprintFormatException("string too long to store: " + bytes.length + " bytes");
        }
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    private static byte[] gzip(byte[] raw) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(raw.length / 4 + 64);
        try (GZIPOutputStream gzip = new GZIPOutputStream(buffer)) {
            gzip.write(raw);
        }
        return buffer.toByteArray();
    }

    private static byte[] gunzip(byte[] compressed) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(Math.max(64, compressed.length * 4));
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            byte[] chunk = new byte[8192];
            int read;
            long total = 0L;
            while ((read = gzip.read(chunk)) != -1) {
                total += read;
                if (total > BlueprintFormat.MAX_PAYLOAD_BYTES) {
                    throw new BlueprintFormatException("decompressed payload exceeds "
                            + BlueprintFormat.MAX_PAYLOAD_BYTES + " bytes");
                }
                buffer.write(chunk, 0, read);
            }
        }
        return buffer.toByteArray();
    }

    private static String printable(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length);
        for (byte value : bytes) {
            char character = (char) (value & 0xFF);
            builder.append(character >= 0x20 && character < 0x7F ? character : '?');
        }
        return builder.toString();
    }
}
