package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Server -> client: chunked {@code .indbp} blueprint transfer to populate the client's 16³ ghost
 * preview and local blueprint exporter.
 */
public record ClipboardSyncPayload(
        int transferId,
        int chunkIndex,
        int chunkCount,
        int originX,
        int originY,
        int originZ,
        boolean moveMode,
        boolean exportOnly,
        String name,
        byte[] data) implements CustomPacketPayload {

    public static final int MAX_CHUNK_BYTES = 24_576;
    public static final int MAX_NAME_LENGTH = 128;

    public ClipboardSyncPayload {
        if (chunkCount < 1 || chunkIndex < 0 || chunkIndex >= chunkCount) {
            throw new IllegalArgumentException("Invalid chunk index " + chunkIndex + "/" + chunkCount);
        }
        name = name == null ? "" : (name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name);
        Objects.requireNonNull(data, "data");
        if (data.length > MAX_CHUNK_BYTES) {
            throw new IllegalArgumentException("Chunk exceeds " + MAX_CHUNK_BYTES + " bytes: " + data.length);
        }
    }

    public static final Type<ClipboardSyncPayload> TYPE = new Type<>(EditorProtocol.CLIPBOARD_SYNC);

    public static final StreamCodec<FriendlyByteBuf, ClipboardSyncPayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                buffer.writeVarInt(p.transferId);
                buffer.writeVarInt(p.chunkIndex);
                buffer.writeVarInt(p.chunkCount);
                buffer.writeVarInt(p.originX);
                buffer.writeVarInt(p.originY);
                buffer.writeVarInt(p.originZ);
                buffer.writeBoolean(p.moveMode);
                buffer.writeBoolean(p.exportOnly);
                buffer.writeUtf(p.name, MAX_NAME_LENGTH);
                buffer.writeVarInt(p.data.length);
                buffer.writeBytes(p.data);
            },
            buffer -> {
                int transferId = buffer.readVarInt();
                int chunkIndex = buffer.readVarInt();
                int chunkCount = buffer.readVarInt();
                int ox = buffer.readVarInt();
                int oy = buffer.readVarInt();
                int oz = buffer.readVarInt();
                boolean moveMode = buffer.readBoolean();
                boolean exportOnly = buffer.readBoolean();
                String name = buffer.readUtf(MAX_NAME_LENGTH);
                int len = Math.max(0, Math.min(MAX_CHUNK_BYTES, buffer.readVarInt()));
                byte[] data = new byte[len];
                buffer.readBytes(data);
                return new ClipboardSyncPayload(
                        transferId, chunkIndex, chunkCount, ox, oy, oz, moveMode, exportOnly, name, data);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
