package com.norman.openworldeditor.engine.core.mesh;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreviewMesherTest {

    private static final BlockStateId AIR = BlockStateId.of("minecraft:air");
    private static final BlockStateId STONE = BlockStateId.of("minecraft:stone");

    private static final OcclusionPredicate OPAQUE = state -> state != null && !state.isAir();

    private static PalettedVolume<BlockStateId, String> volume(int sizeX, int sizeY, int sizeZ) {
        return PalettedVolume.empty(sizeX, sizeY, sizeZ, AIR);
    }

    @Test
    void airProducesNothing() {
        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume(4, 4, 4), OPAQUE);

        assertTrue(mesh.isEmpty());
        assertEquals(0, mesh.chunks().size());
    }

    @Test
    void singleBlockEmitsSixQuads() {
        PalettedVolume<BlockStateId, String> volume = volume(1, 1, 1);
        volume.set(0, 0, 0, STONE);

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OPAQUE);

        assertEquals(6, mesh.quadCount());
        assertEquals(1, mesh.chunks().size());
        PreviewMesher.ChunkMesh chunk = mesh.chunks().get(0);
        assertEquals(24, chunk.vertexCount());
        assertEquals(36, chunk.indices().length);
        assertEquals(12, chunk.triangleCount());
    }

    @Test
    void adjacentBlocksCullTheSharedFace() {
        PalettedVolume<BlockStateId, String> volume = volume(2, 1, 1);
        volume.set(0, 0, 0, STONE);
        volume.set(1, 0, 0, STONE);

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OPAQUE);

        assertEquals(10, mesh.quadCount(), "12 faces minus the two touching the shared plane");
    }

    @Test
    void fullyEnclosedFacesAreCulled() {
        PalettedVolume<BlockStateId, String> volume = volume(2, 2, 2);
        for (int y = 0; y < 2; y++) {
            for (int z = 0; z < 2; z++) {
                for (int x = 0; x < 2; x++) {
                    volume.set(x, y, z, STONE);
                }
            }
        }

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OPAQUE);

        assertEquals(24, mesh.quadCount(), "each of the 8 blocks keeps exactly 3 exposed faces");
    }

    @Test
    void aNeverOccludingPredicateKeepsEveryFace() {
        PalettedVolume<BlockStateId, String> volume = volume(2, 1, 1);
        volume.set(0, 0, 0, STONE);
        volume.set(1, 0, 0, STONE);

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OcclusionPredicate.NEVER);

        assertEquals(12, mesh.quadCount());
    }

    @Test
    void transparentNeighboursDoNotCull() {
        PalettedVolume<BlockStateId, String> volume = volume(2, 1, 1);
        volume.set(0, 0, 0, STONE);
        volume.set(1, 0, 0, BlockStateId.of("minecraft:glass"));

        // glass is not opaque: the stone face towards it must survive, and glass renders its own six.
        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume,
                state -> state != null && state.id().equals("minecraft:stone"));

        assertEquals(11, mesh.quadCount(), "stone keeps its 6 faces; glass keeps 5 because its west face touches opaque stone");
    }

    @Test
    void chunkBoundariesSplitTheMesh() {
        PalettedVolume<BlockStateId, String> volume = volume(32, 1, 1);
        for (int x = 0; x < 32; x++) {
            volume.set(x, 0, 0, STONE);
        }

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OPAQUE);

        assertEquals(2, mesh.chunks().size());
        assertEquals(0, mesh.chunks().get(0).chunkX());
        assertEquals(1, mesh.chunks().get(1).chunkX());
        assertEquals(32 * 6 - 2 * 31, mesh.quadCount(), "only the 31 internal shared faces disappear");
    }

    @Test
    void chunkCoordinatesFollowBlockPositions() {
        PalettedVolume<BlockStateId, String> volume = volume(20, 20, 20);
        volume.set(17, 0, 0, STONE);
        volume.set(0, 17, 0, STONE);

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OPAQUE);

        assertEquals(2, mesh.chunks().size());
        List<PreviewMesher.ChunkMesh> chunks = mesh.chunks();
        assertTrue(chunks.stream().anyMatch(c -> c.chunkX() == 1 && c.chunkY() == 0));
        assertTrue(chunks.stream().anyMatch(c -> c.chunkX() == 0 && c.chunkY() == 1));
    }

    @Test
    void indicesAreWithinTheVertexBuffer() {
        PalettedVolume<BlockStateId, String> volume = volume(2, 2, 2);
        for (int y = 0; y < 2; y++) {
            for (int z = 0; z < 2; z++) {
                for (int x = 0; x < 2; x++) {
                    volume.set(x, y, z, STONE);
                }
            }
        }

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OPAQUE);

        for (PreviewMesher.ChunkMesh chunk : mesh.chunks()) {
            for (int index : chunk.indices()) {
                assertTrue(index >= 0 && index < chunk.vertexCount(),
                        "index " + index + " out of range for " + chunk.vertexCount() + " vertices");
            }
            assertEquals(chunk.vertexCount(), chunk.positions().length / 3);
            assertEquals(chunk.positions().length, chunk.normals().length);
        }
    }

    @Test
    void everyQuadWindsCounterClockwiseAroundItsNormal() {
        PalettedVolume<BlockStateId, String> volume = volume(2, 2, 2);
        volume.set(0, 0, 0, STONE);

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OPAQUE);

        for (PreviewMesher.ChunkMesh chunk : mesh.chunks()) {
            float[] positions = chunk.positions();
            float[] normals = chunk.normals();
            int[] indices = chunk.indices();
            for (int triangle = 0; triangle < indices.length; triangle += 3) {
                int a = indices[triangle] * 3;
                int b = indices[triangle + 1] * 3;
                int c = indices[triangle + 2] * 3;

                float e1x = positions[b] - positions[a];
                float e1y = positions[b + 1] - positions[a + 1];
                float e1z = positions[b + 2] - positions[a + 2];
                float e2x = positions[c] - positions[b];
                float e2y = positions[c + 1] - positions[b + 1];
                float e2z = positions[c + 2] - positions[b + 2];

                float cx = e1y * e2z - e1z * e2y;
                float cy = e1z * e2x - e1x * e2z;
                float cz = e1x * e2y - e1y * e2x;

                float dot = cx * normals[a] + cy * normals[a + 1] + cz * normals[a + 2];
                assertTrue(dot > 0.0f, "triangle " + (triangle / 3) + " is wound the wrong way (dot=" + dot + ")");
            }
        }
    }

    @Test
    void outputIsDeterministic() {
        PalettedVolume<BlockStateId, String> volume = volume(17, 3, 17);
        for (int y = 0; y < 3; y++) {
            for (int z = 0; z < 17; z++) {
                for (int x = 0; x < 17; x++) {
                    if ((x + y + z) % 3 == 0) {
                        volume.set(x, y, z, STONE);
                    }
                }
            }
        }

        PreviewMesher.PreviewMesh first = PreviewMesher.build(volume, OPAQUE);
        PreviewMesher.PreviewMesh second = PreviewMesher.build(volume, OPAQUE);

        assertEquals(first.quadCount(), second.quadCount());
        assertEquals(first.chunks().size(), second.chunks().size());
        for (int i = 0; i < first.chunks().size(); i++) {
            assertArrayEquals(first.chunks().get(i).positions(), second.chunks().get(i).positions());
            assertArrayEquals(first.chunks().get(i).indices(), second.chunks().get(i).indices());
        }
    }

    @Test
    void aLargeSolidVolumeStaysCheap() {
        PalettedVolume<BlockStateId, String> volume = volume(16, 16, 16);
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    volume.set(x, y, z, STONE);
                }
            }
        }

        PreviewMesher.PreviewMesh mesh = PreviewMesher.build(volume, OPAQUE);

        assertEquals(1, mesh.chunks().size());
        assertEquals(6 * 16 * 16, mesh.quadCount(), "only the shell is emitted: 1536 quads, not 24576 faces");
        assertFalse(mesh.isEmpty());
    }
}
