package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: clears the player's current selection (pending corner or box).
 */
public record ClearSelectionPayload() implements CustomPacketPayload {

    public static final ClearSelectionPayload INSTANCE = new ClearSelectionPayload();

    public static final Type<ClearSelectionPayload> TYPE = new Type<>(EditorProtocol.CLEAR_SELECTION);

    public static final StreamCodec<FriendlyByteBuf, ClearSelectionPayload> CODEC =
            StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
