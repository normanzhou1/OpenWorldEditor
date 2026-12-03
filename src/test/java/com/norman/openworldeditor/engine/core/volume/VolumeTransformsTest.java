package com.norman.openworldeditor.engine.core.volume;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

class VolumeTransformsTest {

    /** Every cell holds a unique value, so a single misplaced coordinate fails loudly. */
    private static PalettedVolume<String, String> filled(int sizeX, int sizeY, int sizeZ) {
        PalettedVolume<String, String> volume = PalettedVolume.empty(sizeX, sizeY, sizeZ, "AIR");
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    volume.set(x, y, z, "b" + x + "_" + y + "_" + z);
                }
            }
        }
        return volume;
    }

    private static void assertSameContent(PalettedVolume<String, String> expected,
                                          PalettedVolume<String, String> actual) {
        assertEquals(expected.sizeX(), actual.sizeX(), "sizeX");
        assertEquals(expected.sizeY(), actual.sizeY(), "sizeY");
        assertEquals(expected.sizeZ(), actual.sizeZ(), "sizeZ");
        for (int y = 0; y < expected.sizeY(); y++) {
            for (int z = 0; z < expected.sizeZ(); z++) {
                for (int x = 0; x < expected.sizeX(); x++) {
                    assertEquals(expected.get(x, y, z), actual.get(x, y, z),
                            "cell (" + x + ", " + y + ", " + z + ")");
                }
            }
        }
        assertEquals(expected.blockEntities(), actual.blockEntities(), "block entities");
    }

    @Test
    void quarterTurnsSwapTheHorizontalExtents() {
        PalettedVolume<String, String> source = filled(3, 2, 4);

        PalettedVolume<String, String> clockwise = VolumeTransforms.rotate(source, Rotation90.CLOCKWISE_90);
        assertEquals(4, clockwise.sizeX());
        assertEquals(2, clockwise.sizeY());
        assertEquals(3, clockwise.sizeZ());

        PalettedVolume<String, String> counterClockwise =
                VolumeTransforms.rotate(source, Rotation90.COUNTERCLOCKWISE_90);
        assertEquals(4, counterClockwise.sizeX());
        assertEquals(3, counterClockwise.sizeZ());

        PalettedVolume<String, String> halfTurn = VolumeTransforms.rotate(source, Rotation90.CLOCKWISE_180);
        assertEquals(3, halfTurn.sizeX());
        assertEquals(4, halfTurn.sizeZ());
    }

    @Test
    void clockwiseQuarterTurnMapsCoordinates() {
        PalettedVolume<String, String> source = filled(3, 2, 4);
        PalettedVolume<String, String> clockwise = VolumeTransforms.rotate(source, Rotation90.CLOCKWISE_90);

        // (x, y, z) -> (Sz-1-z, y, x)
        assertEquals(source.get(0, 0, 0), clockwise.get(3, 0, 0));
        assertEquals(source.get(2, 0, 3), clockwise.get(0, 0, 2));
        assertEquals(source.get(1, 1, 2), clockwise.get(1, 1, 1));
    }

    @Test
    void counterClockwiseQuarterTurnMapsCoordinates() {
        PalettedVolume<String, String> source = filled(3, 2, 4);
        PalettedVolume<String, String> counterClockwise =
                VolumeTransforms.rotate(source, Rotation90.COUNTERCLOCKWISE_90);

        // (x, y, z) -> (z, y, Sx-1-x)
        assertEquals(source.get(0, 0, 0), counterClockwise.get(0, 0, 2));
        assertEquals(source.get(2, 1, 3), counterClockwise.get(3, 1, 0));
    }

    @Test
    void halfTurnMapsBothHorizontally() {
        PalettedVolume<String, String> source = filled(3, 2, 4);
        PalettedVolume<String, String> halfTurn = VolumeTransforms.rotate(source, Rotation90.CLOCKWISE_180);

        // (x, y, z) -> (Sx-1-x, y, Sz-1-z)
        assertEquals(source.get(0, 0, 0), halfTurn.get(2, 0, 3));
        assertEquals(source.get(1, 1, 2), halfTurn.get(1, 1, 1));
    }

    @Test
    void fourQuarterTurnsRestoreTheOriginal() {
        PalettedVolume<String, String> source = filled(3, 2, 4);
        PalettedVolume<String, String> rotated = source;
        for (int i = 0; i < 4; i++) {
            rotated = VolumeTransforms.rotate(rotated, Rotation90.CLOCKWISE_90);
        }
        assertSameContent(source, rotated);
    }

    @Test
    void rotationAndItsInverseCancelOut() {
        PalettedVolume<String, String> source = filled(3, 2, 4);
        PalettedVolume<String, String> roundTrip = VolumeTransforms.rotate(
                VolumeTransforms.rotate(source, Rotation90.CLOCKWISE_90),
                Rotation90.COUNTERCLOCKWISE_90);
        assertSameContent(source, roundTrip);
    }

    @Test
    void leftRightMirrorFlipsZAndIsItsOwnInverse() {
        PalettedVolume<String, String> source = filled(3, 2, 4);

        PalettedVolume<String, String> mirrored = VolumeTransforms.mirror(source, MirrorAxis.LEFT_RIGHT);
        assertEquals(source.get(0, 0, 0), mirrored.get(0, 0, 3));
        assertEquals(source.get(2, 1, 1), mirrored.get(2, 1, 2));

        assertSameContent(source, VolumeTransforms.mirror(mirrored, MirrorAxis.LEFT_RIGHT));
    }

    @Test
    void frontBackMirrorFlipsX() {
        PalettedVolume<String, String> source = filled(3, 2, 4);

        PalettedVolume<String, String> mirrored = VolumeTransforms.mirror(source, MirrorAxis.FRONT_BACK);
        assertEquals(source.get(0, 1, 2), mirrored.get(2, 1, 2));
        assertEquals(3, mirrored.sizeX());
        assertEquals(4, mirrored.sizeZ());

        assertSameContent(source, VolumeTransforms.mirror(mirrored, MirrorAxis.FRONT_BACK));
    }

    @Test
    void blockEntitiesTravelWithTheirBlocks() {
        PalettedVolume<String, String> source = filled(3, 2, 4);
        source.putBlockEntity(0, 1, 0, "{id:\"minecraft:furnace\"}");
        source.putBlockEntity(2, 0, 3, "{id:\"minecraft:chest\"}");

        PalettedVolume<String, String> clockwise = VolumeTransforms.rotate(source, Rotation90.CLOCKWISE_90);

        assertEquals(2, clockwise.blockEntityCount());
        assertEquals("{id:\"minecraft:furnace\"}", clockwise.blockEntity(3, 1, 0),
                "x=0,z=0 must land on x=Sz-1=3, z=x=0");
        assertEquals("{id:\"minecraft:chest\"}", clockwise.blockEntity(0, 0, 2),
                "x=2,z=3 must land on x=0, z=2");
    }

    @Test
    void applyMirrorsBeforeRotating() {
        PalettedVolume<String, String> source = filled(2, 1, 3);

        PalettedVolume<String, String> transformed =
                VolumeTransforms.apply(source, MirrorAxis.FRONT_BACK, Rotation90.CLOCKWISE_90);

        // mirror FRONT_BACK: (x,y,z) -> (Sx-1-x, y, z) = (1-x, y, z)
        // then CW90 on a 2x1x3 volume: (x,y,z) -> (Sz-1-z, y, x) = (2-z, y, x)
        // composed: (x,y,z) -> (2-z, y, 1-x), extents become 3x1x2
        assertEquals(3, transformed.sizeX());
        assertEquals(1, transformed.sizeY());
        assertEquals(2, transformed.sizeZ());
        assertEquals(source.get(0, 0, 0), transformed.get(2, 0, 1));
        assertEquals(source.get(1, 0, 2), transformed.get(0, 0, 0));
    }

    @Test
    void identityTransformsReturnIndependentCopies() {
        PalettedVolume<String, String> source = filled(2, 2, 2);

        PalettedVolume<String, String> rotated = VolumeTransforms.rotate(source, Rotation90.NONE);
        PalettedVolume<String, String> mirrored = VolumeTransforms.mirror(source, MirrorAxis.NONE);

        assertNotSame(source, rotated);
        assertNotSame(source, mirrored);
        assertSameContent(source, rotated);
        assertSameContent(source, mirrored);

        rotated.set(0, 0, 0, "CHANGED");
        assertEquals("b0_0_0", source.get(0, 0, 0), "the copy must be independent");
    }
}
