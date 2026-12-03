package com.norman.openworldeditor.engine.core.session;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-side registry of open editor sessions, keyed by player.
 *
 * <p>Pure bookkeeping with no Minecraft dependency, so the lifecycle rules — capacity, idle expiry,
 * re-entering, monotonic activity — are unit tested instead of only being observable by running a
 * server.
 *
 * <p>The registry is <strong>not thread-safe</strong> and does not need to be: every caller
 * (tick handler, packet handler, disconnect handler) runs on the server thread. Concurrent access
 * would need an explicit redesign, not a {@code synchronized} patch.
 *
 * <p>Permissions are intentionally not modelled here. Whether a player may edit belongs to the
 * server layer, which decides before it calls {@link #open}.
 */
public final class EditorSessionRegistry {

    /** Enough for a busy server without letting a misbehaving client pin unbounded memory. */
    public static final int DEFAULT_MAX_SESSIONS = 64;

    /** Ten minutes of inactivity on a 20 tick/s server. */
    public static final long DEFAULT_IDLE_TIMEOUT_TICKS = 20L * 60L * 10L;

    private final Map<UUID, EditorSession> sessions = new LinkedHashMap<>();
    private final int maxSessions;
    private final long idleTimeoutTicks;

    public EditorSessionRegistry(int maxSessions, long idleTimeoutTicks) {
        if (maxSessions < 1) {
            throw new IllegalArgumentException("maxSessions must be >= 1, got " + maxSessions);
        }
        if (idleTimeoutTicks < 1) {
            throw new IllegalArgumentException("idleTimeoutTicks must be >= 1, got " + idleTimeoutTicks);
        }
        this.maxSessions = maxSessions;
        this.idleTimeoutTicks = idleTimeoutTicks;
    }

    public static EditorSessionRegistry createDefault() {
        return new EditorSessionRegistry(DEFAULT_MAX_SESSIONS, DEFAULT_IDLE_TIMEOUT_TICKS);
    }

    public int maxSessions() {
        return maxSessions;
    }

    public long idleTimeoutTicks() {
        return idleTimeoutTicks;
    }

    /**
     * Opens a session for {@code playerId}, or refreshes an existing one.
     *
     * <p>Re-entering is idempotent: the existing session is kept (its dimension is <em>not</em>
     * updated) and simply counts as activity, so a client that resends "enter" cannot reset state
     * or evade the idle timeout.
     */
    public OpenResult open(UUID playerId, String dimension, long tick) {
        Objects.requireNonNull(playerId, "playerId");
        EditorSession.requireDimension(dimension);
        if (tick < 0) {
            throw new IllegalArgumentException("tick must not be negative, got " + tick);
        }

        EditorSession existing = sessions.get(playerId);
        if (existing != null) {
            existing.touch(tick);
            return OpenResult.ALREADY_OPEN;
        }
        if (sessions.size() >= maxSessions) {
            return OpenResult.FULL;
        }
        sessions.put(playerId, new EditorSession(playerId, dimension, tick));
        return OpenResult.OPENED;
    }

    /** Closes the session, returning whether there was one. */
    public boolean close(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return sessions.remove(playerId) != null;
    }

    public Optional<EditorSession> find(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return Optional.ofNullable(sessions.get(playerId));
    }

    public boolean isOpen(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return sessions.containsKey(playerId);
    }

    /** Records activity; returns false when the player has no session. */
    public boolean touch(UUID playerId, long tick) {
        Objects.requireNonNull(playerId, "playerId");
        EditorSession session = sessions.get(playerId);
        if (session == null) {
            return false;
        }
        session.touch(tick);
        return true;
    }

    /**
     * Removes every session idle for at least {@link #idleTimeoutTicks()} at {@code nowTick}.
     *
     * @return the removed sessions, in the order they were opened
     */
    public List<EditorSession> purgeIdle(long nowTick) {
        List<EditorSession> expired = new ArrayList<>();
        var iterator = sessions.values().iterator();
        while (iterator.hasNext()) {
            EditorSession session = iterator.next();
            if (session.isIdle(nowTick, idleTimeoutTicks)) {
                expired.add(session);
                iterator.remove();
            }
        }
        return expired;
    }

    public int size() {
        return sessions.size();
    }

    public boolean isEmpty() {
        return sessions.isEmpty();
    }

    /** Read-only view in open order. */
    public Collection<EditorSession> sessions() {
        return Collections.unmodifiableCollection(sessions.values());
    }

    /** Removes everything, e.g. when the server stops. */
    public List<EditorSession> clear() {
        List<EditorSession> removed = new ArrayList<>(sessions.values());
        sessions.clear();
        return removed;
    }
}
