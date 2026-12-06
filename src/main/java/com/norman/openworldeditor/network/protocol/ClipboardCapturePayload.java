package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Client -> server: capture the active selection into the player's server clipboard.
 */
public record ClipboardCapturePayload(Mode mode, boolean smartCopy, long[] sparsePositions) implements CustomPacketPayload {

    public static final int MAX_SPARSE_POSITIONS = 65536;

    public enum Mode {
        COPY,
        CUT,
        MOVE,
        EXPORT_SELECTION
    }

    public ClipboardCapturePayload(Mode mode, boolean smartCopy) {
        this(mode, smartCopy, new long[0]);
    }

    public ClipboardCapturePayload {
        Objects.requireNonNull(mode, "mode");
        sparsePositions = sparsePositions == null ? new long[0] : sparsePositions;
    }

    public static final Type<ClipboardCapturePayload> TYPE = new Type<>(EditorProtocol.CLIPBOARD_CAPTURE);

    public static final StreamCodec<FriendlyByteBuf, ClipboardCapturePayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeVarInt(payload.mode.ordinal());
                buffer.writeBoolean(payload.smartCopy);
                int len = Math.min(payload.sparsePositions.length, MAX_SPARSE_POSITIONS);
                buffer.writeVarInt(len);
                for (int i = 0; i < len; i++) {
                    buffer.writeLong(payload.sparsePositions[i]);
                }
            },
            buffer -> {
                int ord = buffer.readVarInt();
                Mode[] values = Mode.values();
                Mode mode = (ord >= 0 && ord < values.length) ? values[ord] : Mode.COPY;
                boolean smartCopy = buffer.readBoolean();
                int len = Math.max(0, Math.min(MAX_SPARSE_POSITIONS, buffer.readVarInt()));
                long[] sparse = new long[len];
                for (int i = 0; i < len; i++) {
                    sparse[i] = buffer.readLong();
                }
                return new ClipboardCapturePayload(mode, smartCopy, sparse);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
