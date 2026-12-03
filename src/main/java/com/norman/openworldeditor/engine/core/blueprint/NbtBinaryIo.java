package com.norman.openworldeditor.engine.core.blueprint;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Pure-Java reader/writer for Minecraft binary NBT streams (both GZIP-compressed and raw
 * uncompressed root compounds, byte-compatible with {@code NbtIo}).
 */
public final class NbtBinaryIo {

    static final int MAX_DECOMPRESSED_BYTES = 64 * 1024 * 1024;
    static final int MAX_NESTING_DEPTH = 512;

    private NbtBinaryIo() {
    }

    /** Reads either a GZIP-compressed or raw uncompressed root {@link NbtTag.CompoundTag}. */
    public static NbtTag.CompoundTag readAuto(byte[] rawBytes) throws IOException {
        Objects.requireNonNull(rawBytes, "rawBytes");
        if (rawBytes.length < 2) {
            throw new BlueprintFormatException("NBT payload is truncated");
        }
        byte[] nbtBytes = isGzip(rawBytes) ? gunzipBounded(rawBytes) : rawBytes;
        return readUncompressed(nbtBytes);
    }

    /** Reads an uncompressed named root {@link NbtTag.CompoundTag}. */
    public static NbtTag.CompoundTag readUncompressed(byte[] nbtBytes) throws IOException {
        Objects.requireNonNull(nbtBytes, "nbtBytes");
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(nbtBytes))) {
            byte rootType = in.readByte();
            if (rootType != NbtTag.ID_COMPOUND) {
                throw new BlueprintFormatException("Expected root TAG_Compound (10), got " + rootType);
            }
            in.readUTF(); // Root tag name (typically empty "")
            return readCompound(in, 0);
        }
    }

    /** Writes an uncompressed named root {@link NbtTag.CompoundTag} matching MC {@code NbtIo.write}. */
    public static byte[] writeUncompressed(NbtTag.CompoundTag root) throws IOException {
        Objects.requireNonNull(root, "root");
        ByteArrayOutputStream baos = new ByteArrayOutputStream(256);
        try (DataOutputStream out = new DataOutputStream(baos)) {
            out.writeByte(NbtTag.ID_COMPOUND);
            out.writeUTF("");
            writeCompound(root, out);
        }
        return baos.toByteArray();
    }

    /** Writes a GZIP-compressed {@link NbtTag.CompoundTag} matching {@code NbtIo.writeCompressed}. */
    public static byte[] writeCompressed(NbtTag.CompoundTag root) throws IOException {
        Objects.requireNonNull(root, "root");
        ByteArrayOutputStream baos = new ByteArrayOutputStream(1024);
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos);
             DataOutputStream out = new DataOutputStream(gzip)) {
            out.writeByte(NbtTag.ID_COMPOUND);
            out.writeUTF("");
            writeCompound(root, out);
        }
        return baos.toByteArray();
    }

    public static boolean isGzip(byte[] bytes) {
        return bytes.length >= 2 && bytes[0] == 0x1F && bytes[1] == (byte) 0x8B;
    }

    private static byte[] gunzipBounded(byte[] compressed) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(compressed.length * 4, 65536));
            byte[] buf = new byte[8192];
            int total = 0;
            int read;
            while ((read = gzip.read(buf)) != -1) {
                total += read;
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw new BlueprintFormatException(
                            "Decompressed NBT exceeds " + MAX_DECOMPRESSED_BYTES + " byte safety limit");
                }
                out.write(buf, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static NbtTag readPayload(byte type, DataInputStream in, int depth) throws IOException {
        if (depth > MAX_NESTING_DEPTH) {
            throw new BlueprintFormatException("NBT nesting exceeds depth " + MAX_NESTING_DEPTH);
        }
        return switch (type) {
            case NbtTag.ID_BYTE -> new NbtTag.ByteTag(in.readByte());
            case NbtTag.ID_SHORT -> new NbtTag.ShortTag(in.readShort());
            case NbtTag.ID_INT -> new NbtTag.IntTag(in.readInt());
            case NbtTag.ID_LONG -> new NbtTag.LongTag(in.readLong());
            case NbtTag.ID_FLOAT -> new NbtTag.FloatTag(in.readFloat());
            case NbtTag.ID_DOUBLE -> new NbtTag.DoubleTag(in.readDouble());
            case NbtTag.ID_BYTE_ARRAY -> {
                int len = requireNonNegativeLength(in.readInt(), "byte array");
                byte[] arr = new byte[len];
                in.readFully(arr);
                yield new NbtTag.ByteArrayTag(arr);
            }
            case NbtTag.ID_STRING -> new NbtTag.StringTag(in.readUTF());
            case NbtTag.ID_LIST -> {
                byte elemType = in.readByte();
                int len = requireNonNegativeLength(in.readInt(), "list");
                if (elemType == NbtTag.ID_END && len > 0) {
                    throw new BlueprintFormatException("Non-empty TAG_List cannot have TAG_End elements");
                }
                List<NbtTag> list = new ArrayList<>(Math.min(len, 1024));
                for (int i = 0; i < len; i++) {
                    list.add(readPayload(elemType, in, depth + 1));
                }
                yield new NbtTag.ListTag(elemType, list);
            }
            case NbtTag.ID_COMPOUND -> readCompound(in, depth + 1);
            case NbtTag.ID_INT_ARRAY -> {
                int len = requireNonNegativeLength(in.readInt(), "int array");
                int[] arr = new int[len];
                for (int i = 0; i < len; i++) {
                    arr[i] = in.readInt();
                }
                yield new NbtTag.IntArrayTag(arr);
            }
            case NbtTag.ID_LONG_ARRAY -> {
                int len = requireNonNegativeLength(in.readInt(), "long array");
                long[] arr = new long[len];
                for (int i = 0; i < len; i++) {
                    arr[i] = in.readLong();
                }
                yield new NbtTag.LongArrayTag(arr);
            }
            default -> throw new BlueprintFormatException("Unknown NBT tag type id: " + type);
        };
    }

    private static NbtTag.CompoundTag readCompound(DataInputStream in, int depth) throws IOException {
        if (depth > MAX_NESTING_DEPTH) {
            throw new BlueprintFormatException("NBT nesting exceeds depth " + MAX_NESTING_DEPTH);
        }
        NbtTag.CompoundTag compound = new NbtTag.CompoundTag();
        while (true) {
            byte tagType = in.readByte();
            if (tagType == NbtTag.ID_END) {
                return compound;
            }
            String key = in.readUTF();
            compound.put(key, readPayload(tagType, in, depth));
        }
    }

    private static void writePayload(NbtTag tag, DataOutputStream out) throws IOException {
        switch (tag) {
            case NbtTag.ByteTag b -> out.writeByte(b.value());
            case NbtTag.ShortTag s -> out.writeShort(s.value());
            case NbtTag.IntTag i -> out.writeInt(i.value());
            case NbtTag.LongTag l -> out.writeLong(l.value());
            case NbtTag.FloatTag f -> out.writeFloat(f.value());
            case NbtTag.DoubleTag d -> out.writeDouble(d.value());
            case NbtTag.ByteArrayTag ba -> {
                byte[] arr = ba.value();
                out.writeInt(arr.length);
                out.write(arr);
            }
            case NbtTag.StringTag s -> out.writeUTF(s.value());
            case NbtTag.ListTag list -> {
                out.writeByte(list.elementType());
                out.writeInt(list.size());
                for (NbtTag el : list.elements()) {
                    writePayload(el, out);
                }
            }
            case NbtTag.CompoundTag compound -> writeCompound(compound, out);
            case NbtTag.IntArrayTag ia -> {
                int[] arr = ia.value();
                out.writeInt(arr.length);
                for (int v : arr) {
                    out.writeInt(v);
                }
            }
            case NbtTag.LongArrayTag la -> {
                long[] arr = la.raw();
                out.writeInt(arr.length);
                for (long v : arr) {
                    out.writeLong(v);
                }
            }
        }
    }

    private static void writeCompound(NbtTag.CompoundTag compound, DataOutputStream out) throws IOException {
        for (Map.Entry<String, NbtTag> entry : compound.entries().entrySet()) {
            NbtTag val = entry.getValue();
            out.writeByte(val.typeId());
            out.writeUTF(entry.getKey());
            writePayload(val, out);
        }
        out.writeByte(NbtTag.ID_END);
    }

    private static int requireNonNegativeLength(int len, String kind) throws IOException {
        if (len < 0 || len > 16_777_216) {
            throw new BlueprintFormatException("Invalid NBT " + kind + " length: " + len);
        }
        return len;
    }
}
