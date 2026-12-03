package com.norman.openworldeditor.engine.core.session;

import com.norman.openworldeditor.engine.core.selection.CornerSelection;

import java.util.Objects;
import java.util.UUID;

/**
 * One player's active editor session, as tracked by the server.
 *
 * <p>The session is deliberately thin: it records <em>who</em> is editing, <em>where</em>, and
 * <em>when</em> they last did something. Selection contents, camera position and undo stacks are
 * owned by their own subsystems and will hang off this object as stage 1 progresses, so keeping the
 * identity/liveness concern separate now avoids a god object later.
 *
 * <p>Timestamps are server ticks, not wall-clock: everything that reads them runs on the server
 * thread, and ticks survive wall-clock jumps (lag spikes, paused single-player).
 */
public final class EditorSession {

    private final UUID playerId;
    private final String dimension;
    private final long openedAtTick;
    private long lastActivityTick;

    /** The player's selection state machine; owned by the session, edited only via packets. */
    private final CornerSelection selection = new CornerSelection();

    EditorSession(UUID playerId, String dimension, long openedAtTick) {
        this.playerId = Objects.requireNonNull(playerId, "playerId");
        this.dimension = requireDimension(dimension);
        if (openedAtTick < 0) {
            throw new IllegalArgumentException("openedAtTick must not be negative, got " + openedAtTick);
        }
        this.openedAtTick = openedAtTick;
        this.lastActivityTick = openedAtTick;
    }

    static String requireDimension(String dimension) {
        Objects.requireNonNull(dimension, "dimension");
        if (dimension.isBlank()) {
            throw new IllegalArgumentException("dimension must not be blank");
        }
        return dimension;
    }

    public UUID playerId() {
        return playerId;
    }

    /** The dimension key the session was opened in, e.g. {@code minecraft:overworld}. */
    public String dimension() {
        return dimension;
    }

    public long openedAtTick() {
        return openedAtTick;
    }

    public long lastActivityTick() {
        return lastActivityTick;
    }

    /** The two-corner selection state machine for this session. */
    public CornerSelection selection() {
        return selection;
    }

    /** Ticks since the last activity; never negative even if the clock appears to go backwards. */
    public long idleTicks(long nowTick) {
        return Math.max(0L, nowTick - lastActivityTick);
    }

    public boolean isIdle(long nowTick, long idleTimeoutTicks) {
        return idleTicks(nowTick) >= idleTimeoutTicks;
    }

    /**
     * Records activity. Monotonic on purpose: a tick counter that appears to move backwards must not
     * extend the session's life.
     */
    void touch(long tick) {
        if (tick > lastActivityTick) {
            lastActivityTick = tick;
        }
    }

    /** Whether this session belongs to {@code other} and the same dimension. */
    public boolean matches(UUID other, String otherDimension) {
        return playerId.equals(other) && dimension.equals(otherDimension);
    }

    @Override
    public String toString() {
        return "EditorSession[" + playerId + " in " + dimension + ", opened " + openedAtTick
                + ", last " + lastActivityTick + "]";
    }
}
