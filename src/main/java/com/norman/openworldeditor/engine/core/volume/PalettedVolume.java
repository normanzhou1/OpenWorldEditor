package com.norman.openworldeditor.engine.core.volume;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Compact voxel container: palette + flat {@code int[]} + packed {@code long} keys for block
 * entity payloads.
 *
 * <p>This is the storage every other editor feature builds on (blueprint capture, 16³ preview
 * chunks, the 2PC snapshot and the clipboard). A {@code HashMap<BlockPos, BlockState>} is
 * explicitly forbidden: one million blocks would cost >200 MB plus constant GC pressure, while
 * this representation costs 4 bytes per cell plus one palette entry per <em>distinct</em> value.
 *
 * <p>Two type parameters on purpose:
 * <ul>
 *   <li>{@code T} — the block-state representation. The Minecraft layer uses {@code BlockState}.</li>
 *   <li>{@code E} — the block-entity payload. The Minecraft layer uses {@code CompoundTag}.</li>
 * </ul>
 * Keeping both generic means this class has <strong>no Minecraft imports</strong>, so the
 * transform math can be unit tested without a game bootstrap.
 *
 * <p>Index layout is {@code (y * sizeZ + z) * sizeX + x}: Y outermost, then Z, then X. That keeps
 * neighbours on the X axis adjacent in memory, which is the access pattern of the preview mesher
 * and of face-culling loops.
 *
 * <p>Palette lookups use {@link HashMap}. The guide suggests FastUtil's {@code Object2IntMap} to
 * avoid boxing; here the map only ever holds the <em>distinct</em> states of a volume (dozens to a
 * few hundred), not the cells, so boxing is irrelevant — whereas dropping the dependency is what
 * keeps this class loadable outside a modded runtime.
 *
 * @param <T> block-state representation
 * @param <E> block-entity payload representation
 */
public final class PalettedVolume<T, E> {

    /** Upper bound per axis; also the packed-coordinate limit. */
    public static final int MAX_AXIS = PackedPos.MAX_COORDINATE;

    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;

    private final ArrayList<T> palette = new ArrayList<>();
    private final HashMap<T, Integer> idByValue = new HashMap<>();
    private final int[] indices;
    private final HashMap<Long, E> blockEntities = new HashMap<>();

    private PalettedVolume(int sizeX, int sizeY, int sizeZ, T defaultState) {
        checkAxis("sizeX", sizeX);
        checkAxis("sizeY", sizeY);
        checkAxis("sizeZ", sizeZ);
        long total = (long) sizeX * (long) sizeY * (long) sizeZ;
        if (total > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("volume too large: " + sizeX + "x" + sizeY + "x" + sizeZ);
        }
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.indices = new int[(int) total];
        this.palette.add(defaultState);
        this.idByValue.put(defaultState, 0);
    }

    private static void checkAxis(String name, int value) {
        if (value <= 0 || value > MAX_AXIS) {
            throw new IllegalArgumentException(name + " must be in [1, " + MAX_AXIS + "], got " + value);
        }
    }

    /**
     * Creates an empty volume filled with {@code defaultState}.
     *
     * @throws IllegalArgumentException if any axis is outside {@code [1, }{@link #MAX_AXIS}{@code ]}
     *                                  or the volume would exceed {@link Integer#MAX_VALUE} cells
     */
    public static <T, E> PalettedVolume<T, E> empty(int sizeX, int sizeY, int sizeZ, T defaultState) {
        return new PalettedVolume<>(sizeX, sizeY, sizeZ, Objects.requireNonNull(defaultState, "defaultState"));
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    /** Number of addressable cells, {@code sizeX * sizeY * sizeZ}. */
    public int volume() {
        return indices.length;
    }

    /** The value every untouched cell reads as. */
    public T defaultValue() {
        return palette.get(0);
    }

    /** Flat index of a cell. Public so tests and the mesher can share one definition. */
    public int index(int x, int y, int z) {
        if (x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ) {
            throw new IndexOutOfBoundsException(
                    "(" + x + ", " + y + ", " + z + ") outside " + sizeX + "x" + sizeY + "x" + sizeZ);
        }
        return (y * sizeZ + z) * sizeX + x;
    }

    public T get(int x, int y, int z) {
        return palette.get(indices[index(x, y, z)]);
    }

    /**
     * Value at a flat index in {@code [0, volume())}.
     *
     * <p>Bulk consumers (the blueprint codec, the preview mesher) iterate this range instead of
     * triple-nested loops, so they never pay for a bounds check per axis.
     */
    public T valueAt(int flatIndex) {
        Objects.checkIndex(flatIndex, indices.length);
        return palette.get(indices[flatIndex]);
    }

    /** Writes a cell addressed by flat index instead of by coordinate. */
    public void setAt(int flatIndex, T value) {
        Objects.requireNonNull(value, "value");
        Objects.checkIndex(flatIndex, indices.length);
        indices[flatIndex] = idOf(value);
    }

    /**
     * Writes one cell. Equal values share one palette slot, so this is safe to call in tight loops.
     *
     * @throws IllegalArgumentException if {@code value} is {@code null}
     */
    public void set(int x, int y, int z, T value) {
        Objects.requireNonNull(value, "value");
        indices[index(x, y, z)] = idOf(value);
    }

    private int idOf(T value) {
        Integer existing = idByValue.get(value);
        if (existing != null) {
            return existing;
        }
        int id = palette.size();
        palette.add(value);
        idByValue.put(value, id);
        return id;
    }

    /** Read-only view of the distinct values, default first. */
    public List<T> palette() {
        return Collections.unmodifiableList(palette);
    }

    /** Number of distinct values currently in the palette. */
    public int paletteSize() {
        return palette.size();
    }

    public E blockEntity(int x, int y, int z) {
        return blockEntities.get(PackedPos.pack(x, y, z));
    }

    public boolean hasBlockEntity(int x, int y, int z) {
        return blockEntities.containsKey(PackedPos.pack(x, y, z));
    }

    public void putBlockEntity(int x, int y, int z, E payload) {
        Objects.requireNonNull(payload, "payload");
        blockEntities.put(PackedPos.pack(x, y, z), payload);
    }

    public E removeBlockEntity(int x, int y, int z) {
        return blockEntities.remove(PackedPos.pack(x, y, z));
    }

    /** Read-only view of the block-entity payloads, keyed by {@link PackedPos}. */
    public Map<Long, E> blockEntities() {
        return Collections.unmodifiableMap(blockEntities);
    }

    public int blockEntityCount() {
        return blockEntities.size();
    }

    /** Deep copy that shares no mutable state with this volume. */
    public PalettedVolume<T, E> copy() {
        PalettedVolume<T, E> copy = new PalettedVolume<>(sizeX, sizeY, sizeZ, defaultValue());
        System.arraycopy(indices, 0, copy.indices, 0, indices.length);
        copy.palette.clear();
        copy.palette.addAll(palette);
        copy.idByValue.clear();
        copy.idByValue.putAll(idByValue);
        copy.blockEntities.putAll(blockEntities);
        return copy;
    }
}
