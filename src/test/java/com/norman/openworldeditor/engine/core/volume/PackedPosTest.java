package com.norman.openworldeditor.engine.core.volume;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackedPosTest {

    @Test
    void roundTripsEveryCoordinate() {
        int[] samples = {0, 1, 2, 17, 1000, PackedPos.MAX_COORDINATE};
        for (int x : samples) {
            for (int y : samples) {
                for (int z : samples) {
                    long packed = PackedPos.pack(x, y, z);
                    assertEquals(x, PackedPos.unpackX(packed));
                    assertEquals(y, PackedPos.unpackY(packed));
                    assertEquals(z, PackedPos.unpackZ(packed));
                }
            }
        }
    }

    @Test
    void distinctCoordinatesProduceDistinctKeys() {
        assertEquals(0L, PackedPos.pack(0, 0, 0));
        assertEquals(1L << (PackedPos.BITS * 2), PackedPos.pack(1, 0, 0), "x occupies the high bits");
        assertEquals(1L << PackedPos.BITS, PackedPos.pack(0, 1, 0), "y occupies the middle bits");
        assertEquals(1L, PackedPos.pack(0, 0, 1), "z occupies the low bits");

        assertTrue(PackedPos.pack(1, 0, 0) > PackedPos.pack(0, 1, 0));
        assertTrue(PackedPos.pack(0, 1, 0) > PackedPos.pack(0, 0, 1));
    }

    @Test
    void rejectsNegativeAndOversizedCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> PackedPos.pack(-1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> PackedPos.pack(0, -1, 0));
        assertThrows(IllegalArgumentException.class, () -> PackedPos.pack(0, 0, -1));
        assertThrows(IllegalArgumentException.class,
                () -> PackedPos.pack(PackedPos.MAX_COORDINATE + 1, 0, 0));
    }
}
