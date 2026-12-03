package com.norman.openworldeditor.engine.core.blueprint;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockStateIdTest {

    @Test
    void canonicalKeyRendersSortedProperties() {
        BlockStateId state = BlockStateId.of("minecraft:oak_log", Map.of(
                "axis", "y",
                "waterlogged", "false"));

        assertEquals("minecraft:oak_log[axis=y,waterlogged=false]", state.canonicalKey());
        assertEquals(state.canonicalKey(), state.toString());
    }

    @Test
    void canonicalKeyIsOrderIndependent() {
        BlockStateId first = BlockStateId.of("x:y", Map.of("a", "1", "b", "2"));
        BlockStateId second = BlockStateId.of("x:y", Map.of("b", "2", "a", "1"));

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertEquals(first.canonicalKey(), second.canonicalKey());
    }

    @Test
    void stateWithoutPropertiesRendersAsBareId() {
        assertEquals("minecraft:stone", BlockStateId.of("minecraft:stone").canonicalKey());
    }

    @Test
    void detectsAir() {
        assertTrue(BlockStateId.of("minecraft:air").isAir());
        assertFalse(BlockStateId.of("minecraft:stone").isAir());
        assertNotEquals(BlockStateId.of("minecraft:air"), BlockStateId.of("minecraft:stone"));
    }

    @Test
    void rejectsBlankIdsAndPropertyNames() {
        assertThrows(IllegalArgumentException.class, () -> BlockStateId.of("  "));
        assertThrows(IllegalArgumentException.class, () -> BlockStateId.of("minecraft:stone", Map.of(" ", "y")));
        assertThrows(NullPointerException.class, () -> new BlockStateId(null, new TreeMap<>()));
    }

    @Test
    void propertyMapIsUnmodifiable() {
        BlockStateId state = BlockStateId.of("minecraft:stone", Map.of("a", "1"));

        assertThrows(UnsupportedOperationException.class, () -> state.properties().put("b", "2"));
    }
}
