package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Client -> server: upload a chunked {@code .indbp} file to become the player's active server
 * clipboard ready for paste.
 */
public record UploadBlueprintPayload(
        int transferId,
        int chunkIndex,
        int chunkCount,
        String name,
        byte[] data,
        boolean placementSlot) implements CustomPacketPayload {

    public UploadBlueprintPayload(
            int transferId,
            int chunkIndex,
            int chunkCount,
            String name,
            byte[] data) {
        this(transferId, chunkIndex, chunkCount, name, data, false);
    }

    public UploadBlueprintPayload {
        if (chunkCount < 1 || chunkIndex < 0 || chunkIndex >= chunkCount) {
            throw new IllegalArgumentException("Invalid chunk index " + chunkIndex + "/" + chunkCount);
        }
        name = name == null ? "" : (name.length() > ClipboardSyncPayload.MAX_NAME_LENGTH
                ? name.substring(0, ClipboardSyncPayload.MAX_NAME_LENGTH)
                : name);
        Objects.requireNonNull(data, "data");
        if (data.length > ClipboardSyncPayload.MAX_CHUNK_BYTES) {
            throw new IllegalArgumentException("Chunk exceeds max bytes: " + data.length);
        }
    }

    public static final Type<UploadBlueprintPayload> TYPE = new Type<>(EditorProtocol.UPLOAD_BLUEPRINT);

    public static final StreamCodec<FriendlyByteBuf, UploadBlueprintPayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                buffer.writeVarInt(p.transferId);
                buffer.writeVarInt(p.chunkIndex);
                buffer.writeVarInt(p.chunkCount);
                buffer.writeUtf(p.name, ClipboardSyncPayload.MAX_NAME_LENGTH);
                buffer.writeVarInt(p.data.length);
                buffer.writeBytes(p.data);
                buffer.writeBoolean(p.placementSlot);
            },
            buffer -> {
                int transferId = buffer.readVarInt();
                int chunkIndex = buffer.readVarInt();
                int chunkCount = buffer.readVarInt();
                String name = buffer.readUtf(ClipboardSyncPayload.MAX_NAME_LENGTH);
                int len = Math.max(0, Math.min(ClipboardSyncPayload.MAX_CHUNK_BYTES, buffer.readVarInt()));
                byte[] data = new byte[len];
                buffer.readBytes(data);
                boolean placementSlot = buffer.readBoolean();
                return new UploadBlueprintPayload(transferId, chunkIndex, chunkCount, name, data, placementSlot);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
