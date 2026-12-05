package com.norman.openworldeditor.network.protocol;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Client -> server: place a sparse list of blocks (placement tool brush or pipe route segment)
 * in one atomic 2PC transaction.
 */
public record PlaceBlocksPayload(
        BlockStateId stateId,
        byte[] compatData,
        long[] packedPositions,
        boolean forcePlace,
        String summary) implements CustomPacketPayload {

    public static final int MAX_POSITIONS = 65_536;
    public static final int MAX_SUMMARY_LENGTH = 64;

    public PlaceBlocksPayload {
        Objects.requireNonNull(stateId, "stateId");
        compatData = compatData == null ? new byte[0] : compatData.clone();
        if (compatData.length > FillSelectionPayload.MAX_COMPAT_BYTES) {
            throw new IllegalArgumentException("compatData too large: " + compatData.length);
        }
        Objects.requireNonNull(packedPositions, "packedPositions");
        if (packedPositions.length == 0 || packedPositions.length > MAX_POSITIONS) {
            throw new IllegalArgumentException("Invalid packedPositions length: " + packedPositions.length);
        }
        packedPositions = packedPositions.clone();
        if (stateId.id().length() > FillSelectionPayload.MAX_ID_LENGTH) {
            throw new IllegalArgumentException("block id too long: " + stateId.id().length());
        }
        if (stateId.properties().size() > FillSelectionPayload.MAX_PROPERTIES) {
            throw new IllegalArgumentException("too many block properties: " + stateId.properties().size());
        }
        for (Map.Entry<String, String> e : stateId.properties().entrySet()) {
            if (e.getKey().length() > FillSelectionPayload.MAX_PROP_STRING_LENGTH
                    || e.getValue().length() > FillSelectionPayload.MAX_PROP_STRING_LENGTH) {
                throw new IllegalArgumentException("property string too long in " + stateId.id());
            }
        }
        summary = summary == null ? "" : (summary.length() > MAX_SUMMARY_LENGTH
                ? summary.substring(0, MAX_SUMMARY_LENGTH)
                : summary);
    }

    public static final Type<PlaceBlocksPayload> TYPE = new Type<>(EditorProtocol.PLACE_BLOCKS);

    public static final StreamCodec<FriendlyByteBuf, PlaceBlocksPayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                BlockStateId id = p.stateId();
                buffer.writeUtf(id.id(), FillSelectionPayload.MAX_ID_LENGTH);
                buffer.writeVarInt(id.properties().size());
                for (Map.Entry<String, String> e : id.properties().entrySet()) {
                    buffer.writeUtf(e.getKey(), FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                    buffer.writeUtf(e.getValue(), FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                }
                buffer.writeByteArray(p.compatData());
                buffer.writeVarInt(p.packedPositions().length);
                for (long packed : p.packedPositions()) {
                    buffer.writeLong(packed);
                }
                buffer.writeBoolean(p.forcePlace());
                buffer.writeUtf(p.summary(), MAX_SUMMARY_LENGTH);
            },
            buffer -> {
                String blockId = buffer.readUtf(FillSelectionPayload.MAX_ID_LENGTH);
                int propCount = Math.max(0, Math.min(FillSelectionPayload.MAX_PROPERTIES, buffer.readVarInt()));
                TreeMap<String, String> props = new TreeMap<>();
                for (int i = 0; i < propCount; i++) {
                    String k = buffer.readUtf(FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                    String v = buffer.readUtf(FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                    props.put(k, v);
                }
                byte[] compatData = buffer.readByteArray(FillSelectionPayload.MAX_COMPAT_BYTES);
                int posCount = Math.max(1, Math.min(MAX_POSITIONS, buffer.readVarInt()));
                long[] packedPositions = new long[posCount];
                for (int i = 0; i < posCount; i++) {
                    packedPositions[i] = buffer.readLong();
                }
                boolean forcePlace = buffer.readBoolean();
                String summary = buffer.readUtf(MAX_SUMMARY_LENGTH);
                return new PlaceBlocksPayload(
                        BlockStateId.of(blockId, props),
                        compatData,
                        packedPositions,
                        forcePlace,
                        summary);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
