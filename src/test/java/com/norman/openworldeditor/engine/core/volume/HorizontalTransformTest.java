package com.norman.openworldeditor.engine.core.volume;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HorizontalTransformTest {

    @Test
    void fourClockwiseTurnsReturnIdentity() {
        HorizontalTransform t = HorizontalTransform.IDENTITY;
        for (int i = 0; i < 4; i++) {
            t = t.rotateCw90();
        }
        assertEquals(HorizontalTransform.IDENTITY, t);
        assertTrue(t.isIdentity());
    }

    @Test
    void mirrorXMatchesDirectWorldCoordinateFlipAfterRotation() {
        PalettedVolume<String, String> src = PalettedVolume.empty(3, 1, 2, "air");
        src.set(0, 0, 0, "marker");
        src.set(2, 0, 1, "corner");

        HorizontalTransform afterCw90 = HorizontalTransform.IDENTITY.rotateCw90();
        PalettedVolume<String, String> rotated = afterCw90.apply(src);
        PalettedVolume<String, String> directMirrorX = VolumeTransforms.mirror(rotated, MirrorAxis.FRONT_BACK);

        PalettedVolume<String, String> composed = afterCw90.mirrorWorldX().apply(src);
        assertEqualVolumes(directMirrorX, composed);
        assertEquals(HorizontalTransform.IDENTITY, afterCw90.mirrorWorldX().mirrorWorldX().rotateCcw90());
    }

    @Test
    void mirrorZMatchesDirectWorldCoordinateFlipAfterRotation() {
        PalettedVolume<String, String> src = PalettedVolume.empty(4, 2, 3, "air");
        src.set(1, 0, 0, "front");
        src.set(3, 1, 2, "back");

        HorizontalTransform base = HorizontalTransform.IDENTITY.rotateCw90().mirrorWorldX().rotateCcw90();
        PalettedVolume<String, String> applied = base.apply(src);
        PalettedVolume<String, String> directMirrorZ = VolumeTransforms.mirror(applied, MirrorAxis.LEFT_RIGHT);

        PalettedVolume<String, String> composed = base.mirrorWorldZ().apply(src);
        assertEqualVolumes(directMirrorZ, composed);
    }

    @Test
    void canonicalizesLeftRightMirror() {
        HorizontalTransform leftRight = HorizontalTransform.of(MirrorAxis.LEFT_RIGHT, Rotation90.CLOCKWISE_90);
        assertEquals(MirrorAxis.FRONT_BACK, leftRight.mirror());
        assertEquals(Rotation90.COUNTERCLOCKWISE_90, leftRight.rotation());
    }

    private static void assertEqualVolumes(PalettedVolume<String, String> a, PalettedVolume<String, String> b) {
        assertEquals(a.sizeX(), b.sizeX());
        assertEquals(a.sizeY(), b.sizeY());
        assertEquals(a.sizeZ(), b.sizeZ());
        for (int i = 0; i < a.volume(); i++) {
            assertEquals(a.valueAt(i), b.valueAt(i), "Mismatch at index " + i);
        }
    }
}
