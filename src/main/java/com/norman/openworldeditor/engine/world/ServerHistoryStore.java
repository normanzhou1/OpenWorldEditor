package com.norman.openworldeditor.engine.world;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory per-player store for committed {@link BlockEditRecord} snapshots.
 *
 * <p>Kept strictly in volatile server memory (never written to {@code SavedData}) and cleared on
 * logout, dimension change, or server shutdown to uphold the zero save-pollution rule.
 */
public final class ServerHistoryStore {

    public static final int MAX_RECORDS_PER_PLAYER = 64;
    public static final long MAX_BYTES_PER_PLAYER = 64L * 1024L * 1024L;

    private static final AtomicLong NEXT_TX_ID = new AtomicLong(1L);
    private static final Map<UUID, PlayerBucket> BY_PLAYER = new HashMap<>();

    private ServerHistoryStore() {
    }

    private static final class PlayerBucket {
        final LinkedHashMap<Long, BlockEditRecord> records = new LinkedHashMap<>();
        long totalBytes;
    }

    /** Generates a globally unique transaction id on the server. */
    public static long nextTxId() {
        return NEXT_TX_ID.getAndIncrement();
    }

    /** Stores {@code record} for {@code playerId}, evicting oldest records beyond capacity limits. */
    public static void put(UUID playerId, BlockEditRecord record) {
        PlayerBucket bucket = BY_PLAYER.computeIfAbsent(playerId, ignored -> new PlayerBucket());
        BlockEditRecord previous = bucket.records.put(record.txId(), record);
        if (previous != null) {
            bucket.totalBytes -= previous.approxBytes();
        }
        bucket.totalBytes += record.approxBytes();

        Iterator<Map.Entry<Long, BlockEditRecord>> it = bucket.records.entrySet().iterator();
        while (it.hasNext() && (bucket.records.size() > MAX_RECORDS_PER_PLAYER
                || (bucket.totalBytes > MAX_BYTES_PER_PLAYER && bucket.records.size() > 1))) {
            Map.Entry<Long, BlockEditRecord> oldest = it.next();
            bucket.totalBytes = Math.max(0L, bucket.totalBytes - oldest.getValue().approxBytes());
            it.remove();
        }
    }

    public static Optional<BlockEditRecord> find(UUID playerId, long txId) {
        PlayerBucket bucket = BY_PLAYER.get(playerId);
        if (bucket == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(bucket.records.get(txId));
    }

    public static void clearPlayer(UUID playerId) {
        BY_PLAYER.remove(playerId);
    }

    public static void clearAll() {
        BY_PLAYER.clear();
    }
}
