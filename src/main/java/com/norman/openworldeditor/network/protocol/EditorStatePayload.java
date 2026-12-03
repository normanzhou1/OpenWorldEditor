package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Server → client: the authoritative editor state for this player.
 *
 * <p>The client never decides whether it is editing; it mirrors this message. Every enter/exit and
 * every refusal (permission, capacity, protocol mismatch) is answered with one of these, so the
 * client cannot be left guessing.
 *
 * @param active    whether the server considers this player to be editing
 * @param dimension the dimension key of the session, empty when inactive
 */
public record EditorStatePayload(boolean active, String dimension) implements CustomPacketPayload {

    /** Longest dimension key the client accepts; keeps a hostile packet from allocating freely. */
    public static final int MAX_DIMENSION_LENGTH = 128;

    public static final EditorStatePayload INACTIVE = new EditorStatePayload(false, "");

    public EditorStatePayload {
        Objects.requireNonNull(dimension, "dimension");
        if (dimension.length() > MAX_DIMENSION_LENGTH) {
            throw new IllegalArgumentException("dimension key is too long: " + dimension.length());
        }
    }

    public static EditorStatePayload inactive() {
        return INACTIVE;
    }

    public static EditorStatePayload active(String dimension) {
        return new EditorStatePayload(true, dimension);
    }

    public static final Type<EditorStatePayload> TYPE = new Type<>(EditorProtocol.EDITOR_STATE);

    public static final StreamCodec<FriendlyByteBuf, EditorStatePayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeBoolean(payload.active());
                buffer.writeUtf(payload.dimension(), MAX_DIMENSION_LENGTH);
            },
            buffer -> new EditorStatePayload(buffer.readBoolean(), buffer.readUtf(MAX_DIMENSION_LENGTH)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
