package com.norman.openworldeditor.engine.core.session;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditorSessionRegistryTest {

    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    private static final UUID ALICE = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void openCreatesAndFindReturnsTheSameSession() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);

        assertEquals(OpenResult.OPENED, registry.open(ALICE, OVERWORLD, 0));
        assertTrue(registry.isOpen(ALICE));
        assertEquals(1, registry.size());

        EditorSession session = registry.find(ALICE).orElseThrow();
        assertEquals(ALICE, session.playerId());
        assertEquals(OVERWORLD, session.dimension());
        assertEquals(0, session.openedAtTick());
        assertEquals(0, session.lastActivityTick());
    }

    @Test
    void openingTwiceIsIdempotentAndOnlyRefreshesActivity() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);
        registry.open(ALICE, OVERWORLD, 10);
        EditorSession first = registry.find(ALICE).orElseThrow();

        assertEquals(OpenResult.ALREADY_OPEN, registry.open(ALICE, NETHER, 25));

        EditorSession again = registry.find(ALICE).orElseThrow();
        assertSame(first, again, "re-entering must not replace the session");
        assertEquals(OVERWORLD, again.dimension(), "re-entering must not silently move the session");
        assertEquals(10, again.openedAtTick(), "the original open tick is preserved");
        assertEquals(25, again.lastActivityTick(), "but activity is refreshed");
        assertEquals(1, registry.size());
    }

    @Test
    void closeRemovesOnlyThatPlayer() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);
        registry.open(ALICE, OVERWORLD, 0);
        registry.open(BOB, OVERWORLD, 0);

        assertTrue(registry.close(ALICE));
        assertFalse(registry.isOpen(ALICE));
        assertTrue(registry.isOpen(BOB));
        assertFalse(registry.close(ALICE), "closing twice reports nothing to do");
    }

    @Test
    void capacityIsEnforcedWithoutEvictingExistingSessions() {
        EditorSessionRegistry registry = new EditorSessionRegistry(1, 100);

        assertEquals(OpenResult.OPENED, registry.open(ALICE, OVERWORLD, 0));
        assertEquals(OpenResult.FULL, registry.open(BOB, OVERWORLD, 0));
        assertTrue(registry.isOpen(ALICE), "a refused second player must not evict the first");
        assertFalse(registry.isOpen(BOB));

        registry.close(ALICE);
        assertEquals(OpenResult.OPENED, registry.open(BOB, OVERWORLD, 0), "capacity frees up on close");
    }

    @Test
    void purgeIdleRemovesOnlyExpiredSessionsInOpenOrder() {
        EditorSessionRegistry registry = new EditorSessionRegistry(8, 100);
        registry.open(ALICE, OVERWORLD, 0);
        registry.open(BOB, OVERWORLD, 50);

        assertTrue(registry.purgeIdle(99).isEmpty(), "nothing may expire before the timeout");

        List<EditorSession> expired = registry.purgeIdle(100);
        assertEquals(1, expired.size());
        assertEquals(ALICE, expired.get(0).playerId());
        assertFalse(registry.isOpen(ALICE));
        assertTrue(registry.isOpen(BOB));

        assertEquals(1, registry.size());
    }

    @Test
    void activityPostponesExpiry() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);
        registry.open(ALICE, OVERWORLD, 0);

        assertTrue(registry.touch(ALICE, 60));
        assertTrue(registry.purgeIdle(100).isEmpty(), "the session was active 40 ticks ago");
        assertEquals(1, registry.purgeIdle(160).size());
    }

    @Test
    void touchingAnUnknownPlayerIsANoOp() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);

        assertFalse(registry.touch(BOB, 10));
        assertTrue(registry.isEmpty());
    }

    @Test
    void activityNeverMovesBackwards() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);
        registry.open(ALICE, OVERWORLD, 50);
        registry.touch(ALICE, 40);

        assertEquals(50, registry.find(ALICE).orElseThrow().lastActivityTick(),
                "a tick counter that appears to go backwards must not revive the session");
    }

    @Test
    void idleTicksAreClampedAtZero() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);
        registry.open(ALICE, OVERWORLD, 80);
        EditorSession session = registry.find(ALICE).orElseThrow();

        assertEquals(0, session.idleTicks(70));
        assertEquals(20, session.idleTicks(100));
        assertFalse(session.isIdle(100, 100), "idle must reach the timeout to count as expired");
        assertTrue(session.isIdle(180, 100));
    }

    @Test
    void sessionsViewIsUnmodifiable() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);
        registry.open(ALICE, OVERWORLD, 0);

        assertThrows(UnsupportedOperationException.class, () -> registry.sessions().clear());
    }

    @Test
    void clearReturnsEverythingAndEmptiesTheRegistry() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);
        registry.open(ALICE, OVERWORLD, 0);
        registry.open(BOB, OVERWORLD, 1);

        List<EditorSession> removed = registry.clear();

        assertEquals(2, removed.size());
        assertTrue(registry.isEmpty());
    }

    @Test
    void invalidArgumentsAreRejected() {
        EditorSessionRegistry registry = new EditorSessionRegistry(4, 100);

        assertThrows(NullPointerException.class, () -> registry.open(null, OVERWORLD, 0));
        assertThrows(IllegalArgumentException.class, () -> registry.open(ALICE, " ", 0));
        assertThrows(IllegalArgumentException.class, () -> registry.open(ALICE, OVERWORLD, -1));
        assertThrows(IllegalArgumentException.class, () -> new EditorSessionRegistry(0, 100));
        assertThrows(IllegalArgumentException.class, () -> new EditorSessionRegistry(4, 0));
    }

    @Test
    void defaultRegistryUsesDocumentedLimits() {
        EditorSessionRegistry registry = EditorSessionRegistry.createDefault();

        assertEquals(EditorSessionRegistry.DEFAULT_MAX_SESSIONS, registry.maxSessions());
        assertEquals(EditorSessionRegistry.DEFAULT_IDLE_TIMEOUT_TICKS, registry.idleTimeoutTicks());
        assertEquals(20L * 60L * 10L, registry.idleTimeoutTicks(), "ten minutes at 20 tick/s");
    }
}
