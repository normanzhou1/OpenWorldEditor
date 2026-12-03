package com.norman.openworldeditor.engine.core.blueprint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-Java representation of Minecraft NBT tags (types 1–12) for loader-neutral parsing and
 * serialization of {@code .litematic} and vanilla {@code .nbt} structure files.
 */
public sealed interface NbtTag {

    byte ID_END = 0;
    byte ID_BYTE = 1;
    byte ID_SHORT = 2;
    byte ID_INT = 3;
    byte ID_LONG = 4;
    byte ID_FLOAT = 5;
    byte ID_DOUBLE = 6;
    byte ID_BYTE_ARRAY = 7;
    byte ID_STRING = 8;
    byte ID_LIST = 9;
    byte ID_COMPOUND = 10;
    byte ID_INT_ARRAY = 11;
    byte ID_LONG_ARRAY = 12;

    byte typeId();

    /** Human-readable scalar representation for block-state property values when parsed from NBT. */
    default String asPropertyValue() {
        return switch (this) {
            case ByteTag b -> b.value() == 0 ? "false" : (b.value() == 1 ? "true" : Byte.toString(b.value()));
            case ShortTag s -> Short.toString(s.value());
            case IntTag i -> Integer.toString(i.value());
            case LongTag l -> Long.toString(l.value());
            case FloatTag f -> Float.toString(f.value());
            case DoubleTag d -> Double.toString(d.value());
            case StringTag s -> s.value();
            default -> "";
        };
    }

    record ByteTag(byte value) implements NbtTag {
        @Override
        public byte typeId() {
            return ID_BYTE;
        }
    }

    record ShortTag(short value) implements NbtTag {
        @Override
        public byte typeId() {
            return ID_SHORT;
        }
    }

    record IntTag(int value) implements NbtTag {
        @Override
        public byte typeId() {
            return ID_INT;
        }
    }

    record LongTag(long value) implements NbtTag {
        @Override
        public byte typeId() {
            return ID_LONG;
        }
    }

    record FloatTag(float value) implements NbtTag {
        @Override
        public byte typeId() {
            return ID_FLOAT;
        }
    }

    record DoubleTag(double value) implements NbtTag {
        @Override
        public byte typeId() {
            return ID_DOUBLE;
        }
    }

    final class ByteArrayTag implements NbtTag {
        private final byte[] value;

        public ByteArrayTag(byte[] value) {
            this.value = Objects.requireNonNull(value, "value").clone();
        }

        public byte[] value() {
            return value.clone();
        }

        @Override
        public byte typeId() {
            return ID_BYTE_ARRAY;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof ByteArrayTag other && Arrays.equals(value, other.value);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(value);
        }
    }

    record StringTag(String value) implements NbtTag {
        public StringTag {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public byte typeId() {
            return ID_STRING;
        }
    }

    final class ListTag implements NbtTag {
        private final byte elementType;
        private final List<NbtTag> elements;

        public ListTag(byte elementType, List<NbtTag> elements) {
            this.elementType = elementType;
            this.elements = new ArrayList<>(Objects.requireNonNull(elements, "elements"));
        }

        public static ListTag empty() {
            return new ListTag(ID_END, List.of());
        }

        public static ListTag ofCompounds(List<CompoundTag> compounds) {
            if (compounds.isEmpty()) {
                return empty();
            }
            return new ListTag(ID_COMPOUND, new ArrayList<>(compounds));
        }

        public static ListTag ofInts(int... ints) {
            List<NbtTag> list = new ArrayList<>(ints.length);
            for (int v : ints) {
                list.add(new IntTag(v));
            }
            return new ListTag(ID_INT, list);
        }

        public byte elementType() {
            return elements.isEmpty() ? ID_END : elementType;
        }

        public int size() {
            return elements.size();
        }

        public List<NbtTag> elements() {
            return Collections.unmodifiableList(elements);
        }

        @Override
        public byte typeId() {
            return ID_LIST;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof ListTag other
                    && elementType() == other.elementType()
                    && elements.equals(other.elements);
        }

        @Override
        public int hashCode() {
            return Objects.hash(elementType(), elements);
        }
    }

    final class IntArrayTag implements NbtTag {
        private final int[] value;

        public IntArrayTag(int[] value) {
            this.value = Objects.requireNonNull(value, "value").clone();
        }

        public int[] value() {
            return value.clone();
        }

        @Override
        public byte typeId() {
            return ID_INT_ARRAY;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof IntArrayTag other && Arrays.equals(value, other.value);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(value);
        }
    }

    final class LongArrayTag implements NbtTag {
        private final long[] value;

        public LongArrayTag(long[] value) {
            this.value = Objects.requireNonNull(value, "value").clone();
        }

        public long[] raw() {
            return value;
        }

        public long[] value() {
            return value.clone();
        }

        @Override
        public byte typeId() {
            return ID_LONG_ARRAY;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof LongArrayTag other && Arrays.equals(value, other.value);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(value);
        }
    }

    final class CompoundTag implements NbtTag {
        private final LinkedHashMap<String, NbtTag> entries;

        public CompoundTag() {
            this.entries = new LinkedHashMap<>();
        }

        public CompoundTag(Map<String, NbtTag> entries) {
            this.entries = new LinkedHashMap<>(Objects.requireNonNull(entries, "entries"));
        }

        @Override
        public byte typeId() {
            return ID_COMPOUND;
        }

        public Map<String, NbtTag> entries() {
            return Collections.unmodifiableMap(entries);
        }

        public boolean contains(String key) {
            return entries.containsKey(key);
        }

        public NbtTag get(String key) {
            return entries.get(key);
        }

        public void put(String key, NbtTag tag) {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(tag, "tag");
            entries.put(key, tag);
        }

        public void putByte(String key, byte value) {
            put(key, new ByteTag(value));
        }

        public void putInt(String key, int value) {
            put(key, new IntTag(value));
        }

        public void putLong(String key, long value) {
            put(key, new LongTag(value));
        }

        public void putString(String key, String value) {
            put(key, new StringTag(value));
        }

        public void remove(String key) {
            entries.remove(key);
        }

        public CompoundTag copyWithout(String... omittedKeys) {
            CompoundTag copy = new CompoundTag(entries);
            for (String key : omittedKeys) {
                copy.remove(key);
            }
            return copy;
        }

        public int getInt(String key, int fallback) {
            NbtTag tag = entries.get(key);
            return switch (tag) {
                case IntTag i -> i.value();
                case ShortTag s -> s.value();
                case ByteTag b -> b.value();
                case LongTag l -> (int) l.value();
                case null, default -> fallback;
            };
        }

        public long getLong(String key, long fallback) {
            NbtTag tag = entries.get(key);
            return switch (tag) {
                case LongTag l -> l.value();
                case IntTag i -> i.value();
                case ShortTag s -> s.value();
                case ByteTag b -> b.value();
                case null, default -> fallback;
            };
        }

        public String getString(String key, String fallback) {
            return entries.get(key) instanceof StringTag s ? s.value() : fallback;
        }

        public CompoundTag getCompound(String key) {
            return entries.get(key) instanceof CompoundTag c ? c : null;
        }

        public ListTag getList(String key) {
            return entries.get(key) instanceof ListTag l ? l : ListTag.empty();
        }

        public long[] getLongArray(String key) {
            return entries.get(key) instanceof LongArrayTag la ? la.raw() : null;
        }

        public int[] getIntList3(String key) {
            ListTag list = getList(key);
            if (list.size() != 3) {
                return null;
            }
            int[] out = new int[3];
            for (int i = 0; i < 3; i++) {
                NbtTag el = list.elements().get(i);
                out[i] = switch (el) {
                    case IntTag it -> it.value();
                    case ShortTag st -> st.value();
                    case ByteTag bt -> bt.value();
                    default -> Integer.MIN_VALUE;
                };
                if (out[i] == Integer.MIN_VALUE && !(el instanceof IntTag)) {
                    return null;
                }
            }
            return out;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof CompoundTag other && entries.equals(other.entries);
        }

        @Override
        public int hashCode() {
            return entries.hashCode();
        }
    }
}
