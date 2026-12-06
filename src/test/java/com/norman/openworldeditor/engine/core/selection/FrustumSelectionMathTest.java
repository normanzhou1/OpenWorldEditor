package com.norman.openworldeditor.engine.core.selection;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrustumSelectionMathTest {

    @Test
    void frustumContainsBlocksInsideAndClipsBelowDatumPlane() {
        // Camera at (0, 20, 0) looking straight down (-Y) with 4 symmetric corner rays
        var frustum = new FrustumSelectionMath.Frustum(
                0.5, 20.0, 0.5,
                new double[]{-0.3, -1.0, -0.3},
                new double[]{0.3, -1.0, -0.3},
                new double[]{0.3, -1.0, 0.3},
                new double[]{-0.3, -1.0, 0.3},
                10,
                64.0);

        // Inside frustum and >= datumY (10)
        assertTrue(frustum.containsBlockCenter(0, 12, 0));
        assertTrue(frustum.containsBlockCenter(2, 10, 2));

        // Clipped below datumY (10)
        assertFalse(frustum.containsBlockCenter(0, 9, 0));

        // Outside frustum sides at y=12 (distance=8 -> half width ~ 2.4)
        assertFalse(frustum.containsBlockCenter(6, 12, 0));

        BlockBox scan = frustum.computeScanBounds(-64, 319, 128);
        assertTrue(scan.minY() >= 10);
        assertTrue(scan.contains(0, 12, 0));
    }

    @Test
    void frustumLookingUpClipsAboveDatumWhenEyeBelowDatum() {
        var frustum = new FrustumSelectionMath.Frustum(
                0.5, 5.0, 0.5,
                new double[]{-0.3, 1.0, -0.3},
                new double[]{0.3, 1.0, -0.3},
                new double[]{0.3, 1.0, 0.3},
                new double[]{-0.3, 1.0, 0.3},
                15,
                64.0);

        assertTrue(frustum.containsBlockCenter(0, 12, 0));
        assertFalse(frustum.containsBlockCenter(0, 16, 0));
    }
}
