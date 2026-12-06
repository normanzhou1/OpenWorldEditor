package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server → client: authoritative save-global datum plane state for the current dimension.
 */
public record DatumStatePayload(boolean initialized, int datumY, boolean gridVisible) implements CustomPacketPayload {

    public static final Type<DatumStatePayload> TYPE = new Type<>(EditorProtocol.DATUM_STATE);

    public static final StreamCodec<FriendlyByteBuf, DatumStatePayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBoolean(payload.initialized());
                buffer.writeVarInt(payload.datumY());
                buffer.writeBoolean(payload.gridVisible());
            },
            buffer -> new DatumStatePayload(
                    buffer.readBoolean(),
                    buffer.readVarInt(),
                    buffer.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
