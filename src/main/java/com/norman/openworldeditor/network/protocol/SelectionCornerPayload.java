package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: "the crosshair hit this block, use it as a selection corner".
 *
 * <p>The client only reports the block it is pointing at; which corner (first or second) it becomes
 * is decided by the server-side {@code CornerSelection} state machine. Keeping the state machine
 * authoritative means a duplicated or reordered packet can never corrupt the selection into
 * something the client believes but the server does not.
 *
 * @param x block X
 * @param y block Y
 * @param z block Z
 */
public record SelectionCornerPayload(int x, int y, int z) implements CustomPacketPayload {

    /** Vanilla's own coordinate bound; anything outside cannot be a real block and is rejected. */
    public static final int MAX_COORDINATE = 30_000_000;

    public SelectionCornerPayload {
        requireCoordinate("x", x);
        requireCoordinate("y", y);
        requireCoordinate("z", z);
    }

    private static void requireCoordinate(String axis, int value) {
        if (value < -MAX_COORDINATE || value > MAX_COORDINATE) {
            throw new IllegalArgumentException(axis + " is out of range: " + value);
        }
    }

    public static final Type<SelectionCornerPayload> TYPE = new Type<>(EditorProtocol.SELECTION_CORNER);

    public static final StreamCodec<FriendlyByteBuf, SelectionCornerPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.x());
                buffer.writeVarInt(payload.y());
                buffer.writeVarInt(payload.z());
            },
            buffer -> new SelectionCornerPayload(
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
