package com.norman.openworldeditor.engine.core.camera;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CameraSmoothingMathTest {

    @Test
    void expAlphaBoundsAndFrameRateIndependence() {
        assertEquals(0.0, CameraSmoothingMath.expAlpha(0.0, 0.045));
        assertEquals(1.0, CameraSmoothingMath.expAlpha(0.016, 0.0));

        // Two 10ms steps must equal one 20ms step for exponential decay.
        double a10 = CameraSmoothingMath.expAlpha(0.010, 0.045);
        double a20 = CameraSmoothingMath.expAlpha(0.020, 0.045);
        double remAfterTwo10 = (1.0 - a10) * (1.0 - a10);
        double remAfterOne20 = 1.0 - a20;
        assertEquals(remAfterOne20, remAfterTwo10, 1.0e-12);
    }

    @Test
    void consumeBudgetSnapsTinyResidualAndConservesTotal() {
        double remaining = 3.0;
        double moved = 0.0;
        for (int i = 0; i < 60; i++) {
            double step = CameraSmoothingMath.consumeBudget(remaining, 0.016, 0.045);
            moved += step;
            remaining -= step;
        }
        assertEquals(3.0, moved, 1.0e-9);
        assertEquals(0.0, remaining, 1.0e-9);
        assertEquals(5.0e-5, CameraSmoothingMath.consumeBudget(5.0e-5, 0.001, 0.045));
    }

    @Test
    void approachAxisUsesAsymmetricTimeConstants() {
        double accel = CameraSmoothingMath.approachAxis(0.0, 10.0, 0.016, 0.055, 0.050);
        double decel = CameraSmoothingMath.approachAxis(10.0, 0.0, 0.016, 0.055, 0.050);
        assertTrue(accel > 0.0 && accel < 10.0);
        assertTrue(decel > 0.0 && decel < 10.0);
        // Deceleration tau (0.050) is faster than acceleration tau (0.055), so 10->0 moves further than 0->10.
        assertTrue((10.0 - decel) > accel);
    }
}
