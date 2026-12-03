package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Client → server: replay an ordered list of committed block transactions (undo or redo).
 */
public record HistoryReplayPayload(boolean undo, long[] txIds) implements CustomPacketPayload {

    public static final int MAX_BATCH = 64;

    public HistoryReplayPayload {
        Objects.requireNonNull(txIds, "txIds");
        if (txIds.length == 0 || txIds.length > MAX_BATCH) {
            throw new IllegalArgumentException("txIds length must be in [1, " + MAX_BATCH + "], got " + txIds.length);
        }
        txIds = txIds.clone();
    }

    @Override
    public long[] txIds() {
        return txIds.clone();
    }

    public static final Type<HistoryReplayPayload> TYPE = new Type<>(EditorProtocol.HISTORY_REPLAY);

    public static final StreamCodec<FriendlyByteBuf, HistoryReplayPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBoolean(payload.undo());
                buffer.writeVarInt(payload.txIds.length);
                for (long txId : payload.txIds) {
                    buffer.writeVarLong(txId);
                }
            },
            buffer -> {
                boolean undo = buffer.readBoolean();
                int len = Math.max(1, Math.min(MAX_BATCH, buffer.readVarInt()));
                long[] ids = new long[len];
                for (int i = 0; i < len; i++) {
                    ids[i] = buffer.readVarLong();
                }
                return new HistoryReplayPayload(undo, ids);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
