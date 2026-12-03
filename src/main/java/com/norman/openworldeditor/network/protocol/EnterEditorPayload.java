package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: "I want to enter editor mode", carrying the client's protocol version.
 *
 * @param protocolVersion the client's {@link EditorProtocol#VERSION}
 */
public record EnterEditorPayload(int protocolVersion) implements CustomPacketPayload {

    public static final Type<EnterEditorPayload> TYPE = new Type<>(EditorProtocol.ENTER_EDITOR);

    public static final StreamCodec<FriendlyByteBuf, EnterEditorPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> buffer.writeVarInt(payload.protocolVersion()),
            buffer -> new EnterEditorPayload(buffer.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
