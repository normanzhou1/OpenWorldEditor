package com.norman.openworldeditor.engine.core.volume;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PalettedVolumeTest {

    @Test
    void indexIsRowMajorWithYOutermost() {
        PalettedVolume<String, String> volume = PalettedVolume.empty(3, 2, 4, "AIR");

        assertEquals(0, volume.index(0, 0, 0));
        // (y * sizeZ + z) * sizeX + x  ->  (1 * 4 + 2) * 3 + 1
        assertEquals(19, volume.index(1, 1, 2));
        assertEquals(3 * 2 * 4 - 1, volume.index(2, 1, 3));
        assertEquals(24, volume.volume());
    }

    @Test
    void untouchedCellsReadAsDefault() {
        PalettedVolume<String, String> volume = PalettedVolume.empty(2, 3, 2, "AIR");

        assertEquals("AIR", volume.defaultValue());
        assertEquals("AIR", volume.get(0, 0, 0));
        assertEquals("AIR", volume.get(1, 2, 1));
        assertEquals(1, volume.paletteSize());
    }

    @Test
    void paletteDeduplicatesEqualValues() {
        PalettedVolume<String, String> volume = PalettedVolume.empty(3, 1, 1, "AIR");

        volume.set(0, 0, 0, "STONE");
        volume.set(1, 0, 0, "STONE");
        assertEquals(2, volume.paletteSize(), "equal values must share one palette slot");

        volume.set(2, 0, 0, "DIRT");
        assertEquals(3, volume.paletteSize());

        // writing a value equal to the default must reuse slot 0, not grow the palette
        volume.set(2, 0, 0, new String("AIR"));
        assertEquals(3, volume.paletteSize());
        assertEquals("AIR", volume.get(2, 0, 0));
    }

    @Test
    void coordinatesOutsideTheVolumeAreRejected() {
        PalettedVolume<String, String> volume = PalettedVolume.empty(3, 2, 4, "AIR");

        assertThrows(IndexOutOfBoundsException.class, () -> volume.get(3, 0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> volume.get(0, 2, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> volume.set(0, 0, -1, "STONE"));
    }

    @Test
    void invalidSizesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> PalettedVolume.<String, String>empty(0, 1, 1, "AIR"));
        assertThrows(IllegalArgumentException.class, () -> PalettedVolume.<String, String>empty(1, -3, 1, "AIR"));
        assertThrows(IllegalArgumentException.class,
                () -> PalettedVolume.<String, String>empty(PalettedVolume.MAX_AXIS + 1, 1, 1, "AIR"));
        assertThrows(IllegalArgumentException.class,
                () -> PalettedVolume.<String, String>empty(PalettedVolume.MAX_AXIS, PalettedVolume.MAX_AXIS, 2, "AIR"),
                "a volume that cannot be indexed by int must be refused up front");
    }

    @Test
    void nullValuesAreRejected() {
        PalettedVolume<String, String> volume = PalettedVolume.empty(1, 1, 1, "AIR");

        assertThrows(NullPointerException.class, () -> volume.set(0, 0, 0, null));
        assertThrows(NullPointerException.class, () -> volume.putBlockEntity(0, 0, 0, null));
    }

    @Test
    void blockEntityPayloadsAreAddressedByPosition() {
        PalettedVolume<String, String> volume = PalettedVolume.empty(2, 2, 2, "AIR");

        volume.putBlockEntity(1, 0, 1, "{id:\"minecraft:chest\"}");
        assertTrue(volume.hasBlockEntity(1, 0, 1));
        assertEquals("{id:\"minecraft:chest\"}", volume.blockEntity(1, 0, 1));
        assertEquals(1, volume.blockEntityCount());
        assertFalse(volume.hasBlockEntity(0, 0, 1));

        assertEquals("{id:\"minecraft:chest\"}", volume.removeBlockEntity(1, 0, 1));
        assertNull(volume.blockEntity(1, 0, 1));
        assertEquals(0, volume.blockEntityCount());
    }

    @Test
    void copyIsIndependentOfTheOriginal() {
        PalettedVolume<String, String> volume = PalettedVolume.empty(2, 2, 2, "AIR");
        volume.set(0, 0, 0, "STONE");
        volume.putBlockEntity(0, 0, 0, "NBT");

        PalettedVolume<String, String> copy = volume.copy();
        assertNotNull(copy.blockEntity(0, 0, 0));
        assertEquals("STONE", copy.get(0, 0, 0));

        volume.set(0, 0, 0, "DIRT");
        volume.putBlockEntity(1, 1, 1, "OTHER");

        assertEquals("STONE", copy.get(0, 0, 0), "copy must not follow later writes");
        assertEquals("DIRT", volume.get(0, 0, 0));
        assertFalse(copy.hasBlockEntity(1, 1, 1));
        assertEquals(1, copy.blockEntityCount());
    }

    @Test
    void paletteViewIsUnmodifiable() {
        PalettedVolume<String, String> volume = PalettedVolume.empty(1, 1, 1, "AIR");

        assertThrows(UnsupportedOperationException.class, () -> volume.palette().add("STONE"));
        assertThrows(UnsupportedOperationException.class, () -> volume.blockEntities().clear());
    }
}
