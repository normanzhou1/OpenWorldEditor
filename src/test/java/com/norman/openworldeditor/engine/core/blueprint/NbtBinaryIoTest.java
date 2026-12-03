package com.norman.openworldeditor.engine.core.blueprint;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NbtBinaryIoTest {

    @Test
    void roundTripsAllTwelveTagTypesWithUnicodeUncompressedAndGzipped() throws IOException {
        NbtTag.CompoundTag nested = new NbtTag.CompoundTag();
        nested.putString("中文键", "反应堆核心");
        nested.putInt("power", 9001);

        NbtTag.CompoundTag root = new NbtTag.CompoundTag();
        root.putByte("b", (byte) -42);
        root.put("sh", new NbtTag.ShortTag((short) 12345));
        root.putInt("i", -987654);
        root.putLong("l", 123456789012345L);
        root.put("f", new NbtTag.FloatTag(3.25f));
        root.put("d", new NbtTag.DoubleTag(-99.125));
        root.put("ba", new NbtTag.ByteArrayTag(new byte[]{1, 2, -3, 127}));
        root.putString("str", "锅炉房测试_UTF8");
        root.put("list", new NbtTag.ListTag(NbtTag.ID_STRING, List.of(
                new NbtTag.StringTag("alpha"), new NbtTag.StringTag("β"))));
        root.put("compound", nested);
        root.put("ia", new NbtTag.IntArrayTag(new int[]{10, -20, 30}));
        root.put("la", new NbtTag.LongArrayTag(new long[]{1L << 50, -1L}));

        byte[] raw = NbtBinaryIo.writeUncompressed(root);
        NbtTag.CompoundTag readRaw = NbtBinaryIo.readAuto(raw);
        assertEquals(root, readRaw);

        byte[] gzipped = NbtBinaryIo.writeCompressed(root);
        assertTrue(NbtBinaryIo.isGzip(gzipped));
        NbtTag.CompoundTag readGz = NbtBinaryIo.readAuto(gzipped);
        assertEquals(root, readGz);
        assertEquals("反应堆核心", readGz.getCompound("compound").getString("中文键", ""));
        assertArrayEquals(new long[]{1L << 50, -1L}, readGz.getLongArray("la"));
    }

    @Test
    void rejectsMalformedOrOversizedPayloads() throws IOException {
        assertThrows(BlueprintFormatException.class, () -> NbtBinaryIo.readAuto(new byte[]{1}));
        assertThrows(BlueprintFormatException.class, () -> NbtBinaryIo.readAuto(new byte[]{NbtTag.ID_INT, 0, 0, 0, 1}));

        // Construct an uncompressed root with an invalid negative array length
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(baos)) {
            gz.write(new byte[]{
                    NbtTag.ID_COMPOUND, 0, 0,
                    NbtTag.ID_BYTE_ARRAY, 0, 1, 'a',
                    (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF
            });
        }
        assertNotNull(assertThrows(BlueprintFormatException.class,
                () -> NbtBinaryIo.readAuto(baos.toByteArray())));
    }
}
