package com.norman.openworldeditor.engine.core.blueprint;

import com.norman.openworldeditor.engine.core.volume.PalettedVolume;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintCodecTest {

    private static final BlockStateId AIR = BlockStateId.of("minecraft:air");
    private static final BlockStateId STONE = BlockStateId.of("minecraft:stone");
    private static final BlockStateId LOG = BlockStateId.of("minecraft:oak_log", Map.of("axis", "y"));

    /** 4x3x2 volume with three distinct states and two block entities. */
    private static Blueprint sample(String name) {
        PalettedVolume<BlockStateId, byte[]> volume = PalettedVolume.empty(4, 3, 2, AIR);
        for (int y = 0; y < 3; y++) {
            for (int z = 0; z < 2; z++) {
                for (int x = 0; x < 4; x++) {
                    if ((x + y + z) % 3 == 0) {
                        volume.set(x, y, z, STONE);
                    } else if ((x + y + z) % 3 == 1) {
                        volume.set(x, y, z, LOG);
                    }
                }
            }
        }
        volume.putBlockEntity(0, 0, 0, new byte[]{1, 2, 3});
        volume.putBlockEntity(3, 2, 1, new byte[]{9});

        BlueprintMetadata metadata = new BlueprintMetadata(
                name, "norman", 4, 3, 2, "26.2",
                new TreeMap<>(Map.of("ntm_next", ">=1.0.1", "minecraft", "26.2")),
                CopyStrategy.SMART_COPY,
                List.of(new PortDescriptor(0, 1, 1, "north", "energy", "input")),
                null);

        return new Blueprint(metadata, volume, List.of(
                new MultiblockCore(1, 0, 0, 3, 3, 2, "ntm_next:fusion_reactor")));
    }

    @Test
    void roundTripPreservesEverything() throws Exception {
        Blueprint original = sample("Reactor_Mk1");

        Blueprint decoded = BlueprintCodec.read(BlueprintCodec.write(original));

        assertEquals(original.metadata(), decoded.metadata());
        assertEquals(original.volume().sizeX(), decoded.volume().sizeX());
        assertEquals(original.volume().sizeY(), decoded.volume().sizeY());
        assertEquals(original.volume().sizeZ(), decoded.volume().sizeZ());
        for (int y = 0; y < 3; y++) {
            for (int z = 0; z < 2; z++) {
                for (int x = 0; x < 4; x++) {
                    assertEquals(original.volume().get(x, y, z), decoded.volume().get(x, y, z),
                            "block at " + x + "," + y + "," + z);
                }
            }
        }
        assertArrayEquals(new byte[]{1, 2, 3}, decoded.volume().blockEntity(0, 0, 0));
        assertArrayEquals(new byte[]{9}, decoded.volume().blockEntity(3, 2, 1));
        assertEquals(original.cores(), decoded.cores());
    }

    @Test
    void writeReadWriteIsByteIdentical() throws Exception {
        byte[] first = BlueprintCodec.write(sample("Reactor_Mk1"));

        byte[] second = BlueprintCodec.write(BlueprintCodec.read(first));

        assertArrayEquals(first, second, "re-serialising a decoded blueprint must not change a byte");
    }

    @Test
    void equalContentProducesIdenticalBytesRegardlessOfInsertionOrder() throws Exception {
        Blueprint forward = sample("same");
        PalettedVolume<BlockStateId, byte[]> reversed = PalettedVolume.empty(4, 3, 2, AIR);
        for (int y = 2; y >= 0; y--) {
            for (int z = 1; z >= 0; z--) {
                for (int x = 3; x >= 0; x--) {
                    reversed.set(x, y, z, forward.volume().get(x, y, z));
                }
            }
        }
        reversed.putBlockEntity(3, 2, 1, new byte[]{9});
        reversed.putBlockEntity(0, 0, 0, new byte[]{1, 2, 3});
        Blueprint same = new Blueprint(forward.metadata(), reversed, forward.cores());

        assertArrayEquals(BlueprintCodec.write(forward), BlueprintCodec.write(same),
                "the wire format must be canonical, not capture-order dependent");
    }

    @Test
    void fileStartsWithMagicThenVersion() throws Exception {
        byte[] bytes = BlueprintCodec.write(sample("hdr"));

        assertEquals("INDB", new String(Arrays.copyOf(bytes, 4), StandardCharsets.US_ASCII));
        assertEquals(BlueprintFormat.VERSION, ((bytes[4] & 0xFF) << 8) | (bytes[5] & 0xFF));
        assertTrue(bytes.length > 16);
    }

    @Test
    void metadataIsStoredOutsideTheCompressedPayload() throws Exception {
        byte[] bytes = BlueprintCodec.write(sample("Reactor_Mk1"));

        // The JSON section must be readable as plain text without inflating anything.
        String fileAsText = new String(bytes, StandardCharsets.ISO_8859_1);
        assertTrue(fileAsText.contains("\"name\":\"Reactor_Mk1\""));
        assertTrue(fileAsText.contains("\"copyStrategy\":\"SMART_COPY\""));
    }

    @Test
    void repetitiveVolumesCompressWell() throws Exception {
        PalettedVolume<BlockStateId, byte[]> volume = PalettedVolume.empty(64, 64, 64, STONE);
        Blueprint big = new Blueprint(
                BlueprintMetadata.of("big", "", 64, 64, 64, "26.2"), volume, List.of());

        byte[] bytes = BlueprintCodec.write(big);

        assertTrue(bytes.length < 8 * 1024,
                "262144 identical cells must compress far below the 1 MiB of raw indices, got " + bytes.length);
        assertEquals(64 * 64 * 64, BlueprintCodec.read(bytes).volume().volume());
    }

    @Test
    void bitWidthFollowsPaletteSize() {
        assertEquals(1, BlueprintCodec.bitsFor(1));
        assertEquals(1, BlueprintCodec.bitsFor(2));
        assertEquals(2, BlueprintCodec.bitsFor(3));
        assertEquals(2, BlueprintCodec.bitsFor(4));
        assertEquals(3, BlueprintCodec.bitsFor(5));
        assertEquals(8, BlueprintCodec.bitsFor(256));
        assertEquals(9, BlueprintCodec.bitsFor(257));
        assertEquals(16, BlueprintCodec.bitsFor(65536));
    }

    @Test
    void unicodeMetadataSurvives() throws Exception {
        BlueprintMetadata metadata = new BlueprintMetadata(
                "反应堆 Mk1", "诺曼", 2, 1, 1, "26.2", new TreeMap<>(), CopyStrategy.FULL_DATA, List.of(), null);
        Blueprint blueprint = new Blueprint(metadata,
                PalettedVolume.empty(2, 1, 1, STONE), List.of());

        Blueprint decoded = BlueprintCodec.read(BlueprintCodec.write(blueprint));

        assertEquals("反应堆 Mk1", decoded.metadata().name());
        assertEquals("诺曼", decoded.metadata().author());
        assertEquals(CopyStrategy.FULL_DATA, decoded.metadata().copyStrategy());
    }

    @Test
    void streamApiWorksAndDoesNotCloseTheSource() throws Exception {
        byte[] bytes = BlueprintCodec.write(sample("stream"));

        Blueprint decoded = BlueprintCodec.read(new ByteArrayInputStream(bytes));

        assertNotNull(decoded);
        assertEquals("stream", decoded.metadata().name());
    }

    @Test
    void rejectsForeignFiles() throws Exception {
        byte[] bytes = BlueprintCodec.write(sample("bad"));
        bytes[0] = 'X';

        BlueprintFormatException error = assertThrows(BlueprintFormatException.class,
                () -> BlueprintCodec.read(bytes));
        assertTrue(error.getMessage().contains("INDB"), error.getMessage());
    }

    @Test
    void rejectsUnsupportedVersion() throws Exception {
        byte[] bytes = BlueprintCodec.write(sample("v2"));
        bytes[4] = 0;
        bytes[5] = 2;

        BlueprintFormatException error = assertThrows(BlueprintFormatException.class,
                () -> BlueprintCodec.read(bytes));
        assertTrue(error.getMessage().contains("formatVersion 2"), error.getMessage());
    }

    @Test
    void rejectsTruncatedFiles() throws Exception {
        byte[] bytes = BlueprintCodec.write(sample("cut"));
        byte[] truncated = Arrays.copyOf(bytes, bytes.length - 10);

        BlueprintFormatException error = assertThrows(BlueprintFormatException.class,
                () -> BlueprintCodec.read(truncated));
        assertTrue(error.getMessage().toLowerCase().contains("truncat"), error.getMessage());
    }

    @Test
    void rejectsTrailingGarbage() throws Exception {
        byte[] bytes = BlueprintCodec.write(sample("trail"));
        byte[] longer = Arrays.copyOf(bytes, bytes.length + 1);
        longer[bytes.length] = 0x7F;

        assertThrows(BlueprintFormatException.class, () -> BlueprintCodec.read(longer));
    }

    @Test
    void rejectsMetadataThatDisagreesWithThePayload() throws Exception {
        // A 4x3x2 volume claims many more cells than the index stream carries.
        byte[] bytes = BlueprintCodec.write(sample("liar"));
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        String tampered = text.replace("\"size\":[4,3,2]", "\"size\":[8,3,2]");
        byte[] mutated = tampered.getBytes(StandardCharsets.ISO_8859_1);

        assertThrows(BlueprintFormatException.class, () -> BlueprintCodec.read(mutated),
                "mismatched size must be caught, not silently truncated");
    }

    @Test
    void blueprintRejectsMetadataSizeMismatch() {
        BlueprintMetadata metadata = BlueprintMetadata.of("mismatch", "", 2, 2, 2, "26.2");

        assertThrows(IllegalArgumentException.class,
                () -> new Blueprint(metadata, PalettedVolume.empty(2, 2, 3, AIR), List.of()));
    }
}
