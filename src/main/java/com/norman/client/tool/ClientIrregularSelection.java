package com.norman.client.tool;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Client-side irregular (sparse) selection produced by Frustum Select or Magic Select.
 * Mutually exclusive with the rectangular {@link BoxSelectTool} selection.
 */
public final class ClientIrregularSelection {

    public record RenderCube(int x, int y, int z) {
    }

    private static final LinkedHashSet<BlockPos> BLOCKS = new LinkedHashSet<>();
    private static BlockBox bounds;
    private static String sourceLabel = "";
    private static int version = 0;
    private static List<BlockPos> exposedBlocksCache = List.of();

    private ClientIrregularSelection() {
    }

    public static boolean isPresent() {
        return !BLOCKS.isEmpty() && bounds != null;
    }

    public static int size() {
        return BLOCKS.size();
    }

    public static BlockBox bounds() {
        return bounds;
    }

    public static String sourceLabel() {
        return sourceLabel;
    }

    public static int version() {
        return version;
    }

    public static Set<BlockPos> blocks() {
        return Collections.unmodifiableSet(BLOCKS);
    }

    public static List<BlockPos> exposedBlocks() {
        return exposedBlocksCache;
    }

    public static long[] toPackedArray() {
        long[] out = new long[BLOCKS.size()];
        int i = 0;
        for (BlockPos p : BLOCKS) {
            out[i++] = p.asLong();
        }
        return out;
    }

    public static void set(Collection<BlockPos> positions, String label) {
        if (positions == null || positions.isEmpty()) {
            clear();
            return;
        }
        EditorTools.BOX_SELECT.clearSelection();
        BLOCKS.clear();
        for (BlockPos p : positions) {
            if (p != null) {
                BLOCKS.add(p.immutable());
            }
        }
        sourceLabel = label == null ? "" : label;
        recomputeBoundsAndExposed();
        version++;
    }

    public static void addAll(Collection<BlockPos> positions, String label) {
        if (positions == null || positions.isEmpty()) {
            return;
        }
        EditorTools.BOX_SELECT.clearSelection();
        for (BlockPos p : positions) {
            if (p != null) {
                BLOCKS.add(p.immutable());
            }
        }
        if (label != null && !label.isEmpty()) {
            sourceLabel = label;
        }
        recomputeBoundsAndExposed();
        version++;
    }

    public static void removeAll(Collection<BlockPos> positions) {
        if (positions == null || positions.isEmpty() || BLOCKS.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (BlockPos p : positions) {
            if (p != null && BLOCKS.remove(p)) {
                changed = true;
            }
        }
        if (changed) {
            recomputeBoundsAndExposed();
            version++;
        }
    }

    public static void clear() {
        if (BLOCKS.isEmpty() && bounds == null && sourceLabel.isEmpty()) {
            return;
        }
        BLOCKS.clear();
        bounds = null;
        sourceLabel = "";
        exposedBlocksCache = List.of();
        version++;
    }

    private static void recomputeBoundsAndExposed() {
        if (BLOCKS.isEmpty()) {
            bounds = null;
            sourceLabel = "";
            exposedBlocksCache = List.of();
            return;
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : BLOCKS) {
            if (p.getX() < minX) minX = p.getX();
            if (p.getY() < minY) minY = p.getY();
            if (p.getZ() < minZ) minZ = p.getZ();
            if (p.getX() > maxX) maxX = p.getX();
            if (p.getY() > maxY) maxY = p.getY();
            if (p.getZ() > maxZ) maxZ = p.getZ();
        }
        bounds = new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);

        List<BlockPos> exposed = new ArrayList<>(Math.min(BLOCKS.size(), 2048));
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        for (BlockPos p : BLOCKS) {
            int x = p.getX(), y = p.getY(), z = p.getZ();
            boolean covered = BLOCKS.contains(nb.set(x + 1, y, z))
                    && BLOCKS.contains(nb.set(x - 1, y, z))
                    && BLOCKS.contains(nb.set(x, y + 1, z))
                    && BLOCKS.contains(nb.set(x, y - 1, z))
                    && BLOCKS.contains(nb.set(x, y, z + 1))
                    && BLOCKS.contains(nb.set(x, y, z - 1));
            if (!covered) {
                exposed.add(p);
            }
        }
        exposedBlocksCache = List.copyOf(exposed);
    }
}
