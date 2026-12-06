package com.norman.client.viewport;

import com.norman.openworldeditor.engine.core.mesh.BlockFace;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client-side 16³ chunk mesh baker producing Blaze3D-ready textured/tinted quad geometry for any
 * {@link PalettedVolume} without using native OpenGL.
 */
public final class BlueprintPreviewMesh {

    public static final int CHUNK_SIZE = 16;
    public static final int INCREMENTAL_THRESHOLD_CELLS = 1024;
    public static final long DEFAULT_SLICE_NANOS = 2_000_000L;
    public static final int DEFAULT_SLICE_BLOCKS = 1024;
    private static final int GHOST_ALPHA = 0x94; // ~58% opacity
    private static final Direction[] DIRECTIONS = Direction.values();

    public record BakedChunk(
            int chunkX,
            int chunkY,
            int chunkZ,
            float minX,
            float minY,
            float minZ,
            float maxX,
            float maxY,
            float maxZ,
            float[] positions,
            float[] uvs,
            float[] normals,
            int[] colors) {

        public int vertexCount() {
            return colors.length;
        }
    }

    private final List<BakedChunk> chunks;
    private final int quadCount;

    private BlueprintPreviewMesh(List<BakedChunk> chunks, int quadCount) {
        this.chunks = chunks;
        this.quadCount = quadCount;
    }

    public List<BakedChunk> chunks() {
        return chunks;
    }

    public int quadCount() {
        return quadCount;
    }

    public boolean isEmpty() {
        return quadCount == 0 || chunks.isEmpty();
    }

    /** Bakes {@code volume} into sorted 16³ {@link BakedChunk} buffers using MC 26.2 block models. */
    public static BlueprintPreviewMesh bake(Minecraft client, PalettedVolume<BlockState, ?> volume) {
        if (client == null || volume == null) {
            return new BlueprintPreviewMesh(List.of(), 0);
        }
        IncrementalBaker baker = new IncrementalBaker(client, volume);
        baker.step(Long.MAX_VALUE / 4, Integer.MAX_VALUE);
        return baker.completedMesh();
    }

    /**
     * Time-sliced incremental 16³ mesh baker that processes large volumes across frames under a
     * nanosecond + block budget without stalling the render thread.
     */
    public static final class IncrementalBaker {

        private final BlockStateModelSet modelSet;
        private final BlockColors blockColors;
        private final PalettedVolume<BlockState, ?> volume;
        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;
        private final int chunkCountX;
        private final int chunkCountZ;
        private final int totalCells;
        private final Map<Long, Builder> builders = new LinkedHashMap<>();
        private final List<BlockStateModelPart> parts = new ArrayList<>(4);

        private int cursor;
        private int totalQuads;
        private BlueprintPreviewMesh cachedCompleted;
        private BlueprintPreviewMesh lastSnapshot;
        private int lastSnapshotCursor = -1;

        public IncrementalBaker(Minecraft client, PalettedVolume<BlockState, ?> volume) {
            this.modelSet = client.getModelManager().getBlockStateModelSet();
            this.blockColors = client.getBlockColors();
            this.volume = volume;
            this.sizeX = volume.sizeX();
            this.sizeY = volume.sizeY();
            this.sizeZ = volume.sizeZ();
            this.chunkCountX = (sizeX + CHUNK_SIZE - 1) / CHUNK_SIZE;
            this.chunkCountZ = (sizeZ + CHUNK_SIZE - 1) / CHUNK_SIZE;
            this.totalCells = sizeX * sizeY * sizeZ;
        }

        public boolean isComplete() {
            return cursor >= totalCells;
        }

        /** Advances baking within {@code maxNanos} and {@code maxBlocks} budgets. */
        public void step(long maxNanos, int maxBlocks) {
            if (isComplete()) {
                return;
            }
            long deadline = maxNanos >= Long.MAX_VALUE / 8 ? Long.MAX_VALUE : System.nanoTime() + maxNanos;
            int processed = 0;
            int layerStride = sizeX * sizeZ;
            while (cursor < totalCells && processed < maxBlocks) {
                int y = cursor / layerStride;
                int rem = cursor - y * layerStride;
                int z = rem / sizeX;
                int x = rem - z * sizeX;
                bakeCell(x, y, z);
                cursor++;
                processed++;
                if ((processed & 63) == 0 && System.nanoTime() >= deadline) {
                    break;
                }
            }
        }

        public BlueprintPreviewMesh snapshotMesh() {
            if (isComplete()) {
                return completedMesh();
            }
            if (lastSnapshot != null && lastSnapshotCursor == cursor) {
                return lastSnapshot;
            }
            lastSnapshot = buildMeshSnapshot();
            lastSnapshotCursor = cursor;
            return lastSnapshot;
        }

        public BlueprintPreviewMesh completedMesh() {
            if (cachedCompleted == null) {
                cachedCompleted = buildMeshSnapshot();
            }
            return cachedCompleted;
        }

        private void bakeCell(int x, int y, int z) {
            BlockState state = volume.get(x, y, z);
            if (state == null || state.isAir()) {
                return;
            }
            int cx = x / CHUNK_SIZE;
            int cy = y / CHUNK_SIZE;
            int cz = z / CHUNK_SIZE;
            long key = ((long) cy * chunkCountZ + cz) * chunkCountX + cx;
            Builder builder = null;

            BlockStateModel model = modelSet.get(state);
            boolean invisible = state.getRenderShape() == RenderShape.INVISIBLE;
            boolean emittedAnyQuad = false;
            if (!invisible) {
                parts.clear();
                RandomSource rand = RandomSource.create(mixSeed(x, y, z));
                model.collectParts(BlockAndTintGetter.EMPTY, BlockPos.ZERO, state, rand, parts);

                for (BlockStateModelPart part : parts) {
                    for (Direction dir : DIRECTIONS) {
                        if (isNeighborOccluding(volume, sizeX, sizeY, sizeZ, x, y, z, dir)) {
                            continue;
                        }
                        List<BakedQuad> quads = part.getQuads(dir);
                        for (BakedQuad quad : quads) {
                            if (!isBlockAtlasQuad(quad)) {
                                continue;
                            }
                            if (builder == null) {
                                builder = builders.computeIfAbsent(key, ignored -> new Builder());
                            }
                            builder.addBakedQuad(x, y, z, quad, state, blockColors);
                            totalQuads++;
                            emittedAnyQuad = true;
                        }
                    }
                    List<BakedQuad> unculled = part.getQuads(null);
                    for (BakedQuad quad : unculled) {
                        if (!isBlockAtlasQuad(quad)) {
                            continue;
                        }
                        if (builder == null) {
                            builder = builders.computeIfAbsent(key, ignored -> new Builder());
                        }
                        builder.addBakedQuad(x, y, z, quad, state, blockColors);
                        totalQuads++;
                        emittedAnyQuad = true;
                    }
                }
            }

            // Special-rendered blocks (chests, signs, banners) have empty model parts; emit a
            // tinted translucent fallback cube using their particle sprite, skipping invisible
            // non-BE blocks (multiblock dummy cells, barriers, structure_void) and missingno.
            if (!emittedAnyQuad && (!invisible || state.hasBlockEntity())) {
                TextureAtlasSprite sprite = model
                        .particleMaterial(BlockAndTintGetter.EMPTY, BlockPos.ZERO, state)
                        .sprite();
                if (sprite != null
                        && sprite.atlasLocation().equals(TextureAtlas.LOCATION_BLOCKS)
                        && sprite.contents() != null
                        && !MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name())) {
                    for (BlockFace face : BlockFace.values()) {
                        int nx = x + face.dx();
                        int ny = y + face.dy();
                        int nz = z + face.dz();
                        boolean outside = nx < 0 || ny < 0 || nz < 0
                                || nx >= sizeX || ny >= sizeY || nz >= sizeZ;
                        if (!outside && isCellOccluding(volume.get(nx, ny, nz))) {
                            continue;
                        }
                        if (builder == null) {
                            builder = builders.computeIfAbsent(key, ignored -> new Builder());
                        }
                        builder.addFallbackFace(x, y, z, face, sprite);
                        totalQuads++;
                    }
                }
            }
        }

        private BlueprintPreviewMesh buildMeshSnapshot() {
            List<BakedChunk> baked = new ArrayList<>(builders.size());
            for (Map.Entry<Long, Builder> e : builders.entrySet()) {
                long key = e.getKey();
                int cx = (int) (key % chunkCountX);
                long rest = key / chunkCountX;
                int cz = (int) (rest % chunkCountZ);
                int cy = (int) (rest / chunkCountZ);
                baked.add(e.getValue().build(cx, cy, cz));
            }
            baked.sort((a, b) -> {
                int byY = Integer.compare(a.chunkY, b.chunkY);
                if (byY != 0) {
                    return byY;
                }
                int byZ = Integer.compare(a.chunkZ, b.chunkZ);
                return byZ != 0 ? byZ : Integer.compare(a.chunkX, b.chunkX);
            });
            return new BlueprintPreviewMesh(List.copyOf(baked), totalQuads);
        }
    }

    private static boolean isNeighborOccluding(
            PalettedVolume<BlockState, ?> volume,
            int sizeX, int sizeY, int sizeZ,
            int x, int y, int z, Direction dir) {
        int nx = x + dir.getStepX();
        int ny = y + dir.getStepY();
        int nz = z + dir.getStepZ();
        if (nx < 0 || ny < 0 || nz < 0 || nx >= sizeX || ny >= sizeY || nz >= sizeZ) {
            return false;
        }
        return isCellOccluding(volume.get(nx, ny, nz));
    }

    private static boolean isCellOccluding(BlockState state) {
        return state != null
                && !state.isAir()
                && state.getRenderShape() != RenderShape.INVISIBLE
                && state.isSolidRender();
    }

    private static boolean isBlockAtlasQuad(BakedQuad quad) {
        return quad != null
                && quad.materialInfo() != null
                && quad.materialInfo().sprite() != null
                && quad.materialInfo().sprite().atlasLocation().equals(TextureAtlas.LOCATION_BLOCKS);
    }

    private static long mixSeed(int x, int y, int z) {
        long h = (long) x * 3129871L ^ (long) z * 116129781L ^ (long) y;
        return h * h * 42317861L + h * 11L;
    }

    private static float faceShade(Direction dir) {
        if (dir == null) {
            return 0.9f;
        }
        return switch (dir) {
            case UP -> 1.0f;
            case DOWN -> 0.55f;
            case NORTH, SOUTH -> 0.8f;
            case EAST, WEST -> 0.68f;
        };
    }

    private static final class Builder {
        private float[] positions = new float[256 * 3];
        private float[] uvs = new float[256 * 2];
        private float[] normals = new float[256 * 3];
        private int[] colors = new int[256];
        private int count;
        private float minX = Float.POSITIVE_INFINITY;
        private float minY = Float.POSITIVE_INFINITY;
        private float minZ = Float.POSITIVE_INFINITY;
        private float maxX = Float.NEGATIVE_INFINITY;
        private float maxY = Float.NEGATIVE_INFINITY;
        private float maxZ = Float.NEGATIVE_INFINITY;

        private void expandBounds(float vx, float vy, float vz) {
            if (vx < minX) minX = vx;
            if (vy < minY) minY = vy;
            if (vz < minZ) minZ = vz;
            if (vx > maxX) maxX = vx;
            if (vy > maxY) maxY = vy;
            if (vz > maxZ) maxZ = vz;
        }

        void addBakedQuad(
                int bx, int by, int bz,
                BakedQuad quad,
                BlockState state,
                BlockColors blockColors) {
            int tintRgb = 0xFFFFFF;
            if (quad.materialInfo().isTinted()) {
                BlockTintSource src = blockColors.getTintSource(state, quad.materialInfo().tintIndex());
                if (src != null) {
                    tintRgb = src.color(state) & 0x00FFFFFF;
                }
            }
            float shade = quad.materialInfo().shade() ? faceShade(quad.direction()) : 1.0f;
            int rBase = Math.round(((tintRgb >> 16) & 0xFF) * shade);
            int gBase = Math.round(((tintRgb >> 8) & 0xFF) * shade);
            int bBase = Math.round((tintRgb & 0xFF) * shade);
            int argb = (GHOST_ALPHA << 24) | (rBase << 16) | (gBase << 8) | bBase;

            Vector3fc nVec = quad.direction().getUnitVec3f();
            float nx = nVec.x();
            float ny = nVec.y();
            float nz = nVec.z();

            ensureCapacity(4);
            for (int v = 0; v < 4; v++) {
                Vector3fc p = quad.position(v);
                long uv = quad.packedUV(v);
                int c = quad.bakedColors().color(v);
                int vertexColor = applyTint(argb, c);
                int idx3 = count * 3;
                int idx2 = count * 2;
                float vx = bx + p.x();
                float vy = by + p.y();
                float vz = bz + p.z();
                expandBounds(vx, vy, vz);
                positions[idx3] = vx;
                positions[idx3 + 1] = vy;
                positions[idx3 + 2] = vz;
                uvs[idx2] = UVPair.unpackU(uv);
                uvs[idx2 + 1] = UVPair.unpackV(uv);
                normals[idx3] = nx;
                normals[idx3 + 1] = ny;
                normals[idx3 + 2] = nz;
                colors[count] = vertexColor;
                count++;
            }
        }

        void addFallbackFace(int bx, int by, int bz, BlockFace face, TextureAtlasSprite sprite) {
            Direction mcDir = switch (face) {
                case NORTH -> Direction.NORTH;
                case SOUTH -> Direction.SOUTH;
                case WEST -> Direction.WEST;
                case EAST -> Direction.EAST;
                case DOWN -> Direction.DOWN;
                case UP -> Direction.UP;
            };
            float shade = faceShade(mcDir);
            int ch = Math.round(255 * shade);
            int argb = (GHOST_ALPHA << 24) | (ch << 16) | (ch << 8) | ch;
            float u0 = sprite.getU0();
            float u1 = sprite.getU1();
            float v0 = sprite.getV0();
            float v1 = sprite.getV1();
            float[] cu = {u0, u1, u1, u0};
            float[] cv = {v1, v1, v0, v0};

            ensureCapacity(4);
            for (int c = 0; c < 4; c++) {
                int idx3 = count * 3;
                int idx2 = count * 2;
                float vx = bx + face.cornerComponent(c, 0);
                float vy = by + face.cornerComponent(c, 1);
                float vz = bz + face.cornerComponent(c, 2);
                expandBounds(vx, vy, vz);
                positions[idx3] = vx;
                positions[idx3 + 1] = vy;
                positions[idx3 + 2] = vz;
                uvs[idx2] = cu[c];
                uvs[idx2 + 1] = cv[c];
                normals[idx3] = face.normalX();
                normals[idx3 + 1] = face.normalY();
                normals[idx3 + 2] = face.normalZ();
                colors[count] = argb;
                count++;
            }
        }

        private static int applyTint(int baseArgb, int quadColor) {
            if (quadColor == -1) {
                return baseArgb;
            }
            int a = (baseArgb >>> 24) & 0xFF;
            int r = (((baseArgb >>> 16) & 0xFF) * ((quadColor >>> 16) & 0xFF)) / 255;
            int g = (((baseArgb >>> 8) & 0xFF) * ((quadColor >>> 8) & 0xFF)) / 255;
            int b = ((baseArgb & 0xFF) * (quadColor & 0xFF)) / 255;
            return (a << 24) | (r << 16) | (g << 8) | b;
        }

        private void ensureCapacity(int extra) {
            if (count + extra <= colors.length) {
                return;
            }
            int next = Math.max(count + extra, colors.length * 2);
            positions = Arrays.copyOf(positions, next * 3);
            uvs = Arrays.copyOf(uvs, next * 2);
            normals = Arrays.copyOf(normals, next * 3);
            colors = Arrays.copyOf(colors, next);
        }

        BakedChunk build(int cx, int cy, int cz) {
            float bMinX = count == 0 ? 0f : minX;
            float bMinY = count == 0 ? 0f : minY;
            float bMinZ = count == 0 ? 0f : minZ;
            float bMaxX = count == 0 ? 0f : maxX;
            float bMaxY = count == 0 ? 0f : maxY;
            float bMaxZ = count == 0 ? 0f : maxZ;
            return new BakedChunk(
                    cx, cy, cz,
                    bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ,
                    Arrays.copyOf(positions, count * 3),
                    Arrays.copyOf(uvs, count * 2),
                    Arrays.copyOf(normals, count * 3),
                    Arrays.copyOf(colors, count));
        }
    }
}
