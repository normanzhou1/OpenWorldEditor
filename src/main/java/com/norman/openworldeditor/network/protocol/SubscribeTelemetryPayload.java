package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: subscribes or unsubscribes a machine coordinate for periodic read-only telemetry.
 */
public record SubscribeTelemetryPayload(
        boolean subscribe,
        boolean clearAll,
        int x,
        int y,
        int z) implements CustomPacketPayload {

    public static final Type<SubscribeTelemetryPayload> TYPE = new Type<>(EditorProtocol.SUBSCRIBE_TELEMETRY);

    public static final StreamCodec<FriendlyByteBuf, SubscribeTelemetryPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeBoolean(p.subscribe());
                buf.writeBoolean(p.clearAll());
                buf.writeVarInt(p.x());
                buf.writeVarInt(p.y());
                buf.writeVarInt(p.z());
            },
            buf -> new SubscribeTelemetryPayload(
                    buf.readBoolean(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
