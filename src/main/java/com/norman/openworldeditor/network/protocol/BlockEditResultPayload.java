package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Server → client: outcome of a 2PC fill operation or history replay batch.
 */
public record BlockEditResultPayload(
        long txId,
        boolean success,
        boolean isReplay,
        int affectedBlocks,
        long approxBytes,
        String message) implements CustomPacketPayload {

    public static final int MAX_MESSAGE_LENGTH = 160;

    public BlockEditResultPayload {
        Objects.requireNonNull(message, "message");
        if (message.length() > MAX_MESSAGE_LENGTH) {
            message = message.substring(0, MAX_MESSAGE_LENGTH);
        }
    }

    public static final Type<BlockEditResultPayload> TYPE = new Type<>(EditorProtocol.BLOCK_EDIT_RESULT);

    public static final StreamCodec<FriendlyByteBuf, BlockEditResultPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarLong(payload.txId());
                buffer.writeBoolean(payload.success());
                buffer.writeBoolean(payload.isReplay());
                buffer.writeVarInt(payload.affectedBlocks());
                buffer.writeVarLong(payload.approxBytes());
                buffer.writeUtf(payload.message(), MAX_MESSAGE_LENGTH);
            },
            buffer -> new BlockEditResultPayload(
                    buffer.readVarLong(),
                    buffer.readBoolean(),
                    buffer.readBoolean(),
                    buffer.readVarInt(),
                    buffer.readVarLong(),
                    buffer.readUtf(MAX_MESSAGE_LENGTH)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
