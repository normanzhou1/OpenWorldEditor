package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: leave editor mode. Carries no data; the server derives everything else from the
 * sending player.
 */
public record ExitEditorPayload() implements CustomPacketPayload {

    public static final ExitEditorPayload INSTANCE = new ExitEditorPayload();

    public static final Type<ExitEditorPayload> TYPE = new Type<>(EditorProtocol.EXIT_EDITOR);

    public static final StreamCodec<FriendlyByteBuf, ExitEditorPayload> CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
