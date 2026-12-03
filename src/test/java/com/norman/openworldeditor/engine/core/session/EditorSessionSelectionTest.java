package com.norman.openworldeditor.engine.core.session;

import com.norman.openworldeditor.engine.core.selection.BlockBox;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The session owns the selection state machine (the packet handler only forwards clicks), so this
 * test locks the wiring: a session starts with nothing selected, the first click is pending only,
 * and the second click produces the inclusive box.
 */
class EditorSessionSelectionTest {

    private static EditorSession newSession() {
        return new EditorSession(UUID.randomUUID(), "minecraft:overworld", 0L);
    }

    @Test
    void selectionStartsIdle() {
        EditorSession session = newSession();
        assertTrue(session.selection().isIdle());
        assertTrue(session.selection().pendingCorner().isEmpty());
        assertTrue(session.selection().box().isEmpty());
    }

    @Test
    void firstClickIsPendingAndSecondCompletesTheBox() {
        EditorSession session = newSession();
        assertFalse(session.selection().click(10, 64, -3));
        assertEquals(10, session.selection().pendingCorner().orElseThrow()[0]);
        assertTrue(session.selection().box().isEmpty());

        assertTrue(session.selection().click(-2, 70, 5));
        BlockBox box = session.selection().box().orElseThrow();
        assertEquals(-2, box.minX());
        assertEquals(13, box.sizeX());
        assertEquals(64, box.minY());
        assertEquals(7, box.sizeY());
        assertEquals(-3, box.minZ());
        assertEquals(9, box.sizeZ());
    }

    @Test
    void thirdClickStartsANewSelection() {
        EditorSession session = newSession();
        session.selection().click(0, 0, 0);
        session.selection().click(1, 1, 1);
        assertTrue(session.selection().box().isPresent());

        assertFalse(session.selection().click(5, 5, 5));
        assertTrue(session.selection().box().isEmpty());
        assertEquals(5, session.selection().pendingCorner().orElseThrow()[2]);
    }
}
