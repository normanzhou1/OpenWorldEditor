package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Client -> server: capture the active selection into the player's server clipboard.
 */
public record ClipboardCapturePayload(Mode mode, boolean smartCopy) implements CustomPacketPayload {

    public enum Mode {
        COPY,
        CUT,
        MOVE,
        EXPORT_SELECTION
    }

    public ClipboardCapturePayload {
        Objects.requireNonNull(mode, "mode");
    }

    public static final Type<ClipboardCapturePayload> TYPE = new Type<>(EditorProtocol.CLIPBOARD_CAPTURE);

    public static final StreamCodec<FriendlyByteBuf, ClipboardCapturePayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.mode.ordinal());
                buffer.writeBoolean(payload.smartCopy);
            },
            buffer -> {
                int ord = buffer.readVarInt();
                Mode[] values = Mode.values();
                Mode mode = (ord >= 0 && ord < values.length) ? values[ord] : Mode.COPY;
                boolean smartCopy = buffer.readBoolean();
                return new ClipboardCapturePayload(mode, smartCopy);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
