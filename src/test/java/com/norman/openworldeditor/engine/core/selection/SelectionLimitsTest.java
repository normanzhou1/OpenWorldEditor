package com.norman.openworldeditor.engine.core.selection;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SelectionLimitsTest {

    @Test
    void defaultLimitsAcceptATypicalMachine() {
        SelectionLimits limits = SelectionLimits.DEFAULT;

        assertTrue(limits.accepts(BlockBox.between(0, 0, 0, 31, 20, 31)));
    }

    @Test
    void volumeLimitIsReported() {
        SelectionLimits limits = SelectionLimits.DEFAULT;
        // 200 x 200 x 200 = 8,000,000 blocks; every axis is below the 512 limit.
        BlockBox tooBig = BlockBox.between(0, 0, 0, 199, 199, 199);

        Optional<String> reason = limits.validate(tooBig);

        assertTrue(reason.isPresent());
        assertTrue(reason.get().contains("8000000"), reason.get());
        assertTrue(reason.get().contains("limit is 1000000"), reason.get());
        assertFalse(limits.accepts(tooBig));
    }

    @Test
    void axisLimitIsReportedBeforeVolume() {
        SelectionLimits limits = SelectionLimits.DEFAULT;
        BlockBox longAndThin = BlockBox.between(0, 0, 0, 600, 0, 0);

        Optional<String> reason = limits.validate(longAndThin);

        assertTrue(reason.isPresent());
        assertTrue(reason.get().contains("along X"), reason.get());
        assertTrue(reason.get().contains("601"), reason.get());
    }

    @Test
    void exactlyAtTheLimitIsAccepted() {
        SelectionLimits limits = new SelectionLimits(1000, 10);

        assertTrue(limits.accepts(BlockBox.between(0, 0, 0, 9, 9, 9)));
        assertEquals(1000L, BlockBox.between(0, 0, 0, 9, 9, 9).volume());
    }

    @Test
    void oneBlockOverTheLimitIsRejected() {
        SelectionLimits limits = new SelectionLimits(999, 10);

        assertFalse(limits.accepts(BlockBox.between(0, 0, 0, 9, 9, 9)));
    }

    @Test
    void invalidLimitsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new SelectionLimits(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new SelectionLimits(10, 0));
    }
}
