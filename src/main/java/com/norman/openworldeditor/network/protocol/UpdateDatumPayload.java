package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: updates and persists the save-global datum plane height and visibility.
 */
public record UpdateDatumPayload(int datumY, boolean gridVisible) implements CustomPacketPayload {

    public static final Type<UpdateDatumPayload> TYPE = new Type<>(EditorProtocol.UPDATE_DATUM);

    public static final StreamCodec<FriendlyByteBuf, UpdateDatumPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.datumY());
                buffer.writeBoolean(payload.gridVisible());
            },
            buffer -> new UpdateDatumPayload(
                    buffer.readVarInt(),
                    buffer.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
