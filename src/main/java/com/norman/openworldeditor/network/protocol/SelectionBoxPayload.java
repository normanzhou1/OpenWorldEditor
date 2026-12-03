package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: atomically update the current selection box (e.g. from corner gizmo arrows).
 *
 * <p>Coordinates are inclusive block bounds validated on both sides against
 * {@link SelectionCornerPayload#MAX_COORDINATE} and ordered {@code min <= max}.
 */
public record SelectionBoxPayload(
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ) implements CustomPacketPayload {

    public SelectionBoxPayload {
        requireCoordinate("minX", minX);
        requireCoordinate("minY", minY);
        requireCoordinate("minZ", minZ);
        requireCoordinate("maxX", maxX);
        requireCoordinate("maxY", maxY);
        requireCoordinate("maxZ", maxZ);
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException(
                    "min must not exceed max, got " + minX + ".." + maxX + ", "
                            + minY + ".." + maxY + ", " + minZ + ".." + maxZ);
        }
    }

    private static void requireCoordinate(String axis, int value) {
        if (value < -SelectionCornerPayload.MAX_COORDINATE || value > SelectionCornerPayload.MAX_COORDINATE) {
            throw new IllegalArgumentException(axis + " is out of range: " + value);
        }
    }

    public static final Type<SelectionBoxPayload> TYPE = new Type<>(EditorProtocol.SELECTION_BOX);

    public static final StreamCodec<FriendlyByteBuf, SelectionBoxPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.minX());
                buffer.writeVarInt(payload.minY());
                buffer.writeVarInt(payload.minZ());
                buffer.writeVarInt(payload.maxX());
                buffer.writeVarInt(payload.maxY());
                buffer.writeVarInt(payload.maxZ());
            },
            buffer -> new SelectionBoxPayload(
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
