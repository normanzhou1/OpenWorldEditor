package com.norman.openworldeditor.engine.core.mesh;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Bakes a {@link PalettedVolume} into per-chunk triangle meshes.
 *
 * <p>Two problems this solves, both from the requirement document (§3.3.2):
 *
 * <ul>
 *   <li><strong>Draw-call explosion</strong> — 10,000 blocks rendered one by one is tens of
 *       thousands of draw calls per frame. Here they become a handful of static meshes that the
 *       render thread only translates and rotates.</li>
 *   <li><strong>Hidden geometry</strong> — a face that touches an opaque neighbour is never emitted,
 *       so a solid 16³ chunk costs 6·16² quads instead of 6·16³, and its interior costs nothing.</li>
 * </ul>
 *
 * <p>Output is deterministic: cells are visited in volume order and chunks are sorted by
 * {@code (chunkY, chunkZ, chunkX)}, so the same volume always produces byte-identical buffers.
 * Coordinates are volume-local; the renderer applies the world origin as a matrix.
 */
public final class PreviewMesher {

    /** Edge length of one preview chunk, in blocks. */
    public static final int CHUNK_SIZE = 16;

    private PreviewMesher() {
    }

    /** One chunk's triangles, ready for a single vertex buffer. */
    public record ChunkMesh(int chunkX, int chunkY, int chunkZ,
                            float[] positions, float[] normals, int[] indices) {

        public ChunkMesh {
            Objects.requireNonNull(positions, "positions");
            Objects.requireNonNull(normals, "normals");
            Objects.requireNonNull(indices, "indices");
            if (positions.length % 3 != 0) {
                throw new IllegalArgumentException("positions must be xyz triples");
            }
            if (normals.length != positions.length) {
                throw new IllegalArgumentException("one normal per position is required");
            }
            if (indices.length % 3 != 0) {
                throw new IllegalArgumentException("indices must be triangles");
            }
        }

        public int vertexCount() {
            return positions.length / 3;
        }

        public int triangleCount() {
            return indices.length / 3;
        }
    }

    /** The whole bake result. */
    public record PreviewMesh(List<ChunkMesh> chunks, int quadCount) {

        public PreviewMesh {
            chunks = List.copyOf(Objects.requireNonNull(chunks, "chunks"));
        }

        public boolean isEmpty() {
            return quadCount == 0;
        }

        public long vertexCount() {
            return chunks.stream().mapToLong(ChunkMesh::vertexCount).sum();
        }
    }

    /**
     * Bakes the volume.
     *
     * @param occlusion decides which neighbours hide a face
     */
    public static PreviewMesh build(PalettedVolume<BlockStateId, ?> volume, OcclusionPredicate occlusion) {
        Objects.requireNonNull(volume, "volume");
        Objects.requireNonNull(occlusion, "occlusion");

        int sizeX = volume.sizeX();
        int sizeY = volume.sizeY();
        int sizeZ = volume.sizeZ();
        int chunkCountX = ceilDiv(sizeX);
        int chunkCountY = ceilDiv(sizeY);
        int chunkCountZ = ceilDiv(sizeZ);

        Map<Long, Accumulator> acc = new LinkedHashMap<>();
        int quads = 0;

        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    BlockStateId state = volume.get(x, y, z);
                    if (state == null || state.isAir()) {
                        continue;
                    }
                    int chunkX = x / CHUNK_SIZE;
                    int chunkY = y / CHUNK_SIZE;
                    int chunkZ = z / CHUNK_SIZE;
                    long key = ((long) chunkY * chunkCountZ + chunkZ) * chunkCountX + chunkX;
                    Accumulator target = null;

                    for (BlockFace face : BlockFace.values()) {
                        int nx = x + face.dx();
                        int ny = y + face.dy();
                        int nz = z + face.dz();
                        boolean outside = nx < 0 || ny < 0 || nz < 0
                                || nx >= sizeX || ny >= sizeY || nz >= sizeZ;
                        if (!outside && occlusion.occludes(volume.get(nx, ny, nz))) {
                            continue;
                        }
                        if (target == null) {
                            target = acc.computeIfAbsent(key, ignored -> new Accumulator());
                        }
                        target.addQuad(face, x, y, z);
                        quads++;
                    }
                }
            }
        }

        List<ChunkMesh> chunks = new ArrayList<>(acc.size());
        for (Map.Entry<Long, Accumulator> entry : acc.entrySet()) {
            long key = entry.getKey();
            int chunkX = (int) (key % chunkCountX);
            long rest = key / chunkCountX;
            int chunkZ = (int) (rest % chunkCountZ);
            int chunkY = (int) (rest / chunkCountZ);
            chunks.add(entry.getValue().toChunk(chunkX, chunkY, chunkZ));
        }
        chunks.sort((a, b) -> {
            int byY = Integer.compare(a.chunkY(), b.chunkY());
            if (byY != 0) {
                return byY;
            }
            int byZ = Integer.compare(a.chunkZ(), b.chunkZ());
            return byZ != 0 ? byZ : Integer.compare(a.chunkX(), b.chunkX());
        });

        return new PreviewMesh(chunks, quads);
    }

    static int ceilDiv(int value) {
        return (value + CHUNK_SIZE - 1) / CHUNK_SIZE;
    }

    /** Growable primitive buffers: 4 vertices and 6 indices per quad. */
    private static final class Accumulator {

        private float[] positions = new float[6 * 4 * 3];
        private float[] normals = new float[6 * 4 * 3];
        private int[] indices = new int[6 * 6];
        private int positionSize;
        private int indexSize;

        void addQuad(BlockFace face, int x, int y, int z) {
            int base = positionSize / 3;
            for (int corner = 0; corner < 4; corner++) {
                ensurePositionCapacity();
                positions[positionSize++] = x + face.cornerComponent(corner, 0);
                positions[positionSize++] = y + face.cornerComponent(corner, 1);
                positions[positionSize++] = z + face.cornerComponent(corner, 2);
                normals[positionSize - 3] = face.normalX();
                normals[positionSize - 2] = face.normalY();
                normals[positionSize - 1] = face.normalZ();
            }
            ensureIndexCapacity();
            indices[indexSize++] = base;
            indices[indexSize++] = base + 1;
            indices[indexSize++] = base + 2;
            indices[indexSize++] = base;
            indices[indexSize++] = base + 2;
            indices[indexSize++] = base + 3;
        }

        private void ensurePositionCapacity() {
            if (positionSize + 3 <= positions.length) {
                return;
            }
            positions = Arrays.copyOf(positions, positions.length * 2);
            normals = Arrays.copyOf(normals, normals.length * 2);
        }

        private void ensureIndexCapacity() {
            if (indexSize + 6 <= indices.length) {
                return;
            }
            indices = Arrays.copyOf(indices, indices.length * 2);
        }

        ChunkMesh toChunk(int chunkX, int chunkY, int chunkZ) {
            return new ChunkMesh(chunkX, chunkY, chunkZ,
                    Arrays.copyOf(positions, positionSize),
                    Arrays.copyOf(normals, positionSize),
                    Arrays.copyOf(indices, indexSize));
        }
    }
}
