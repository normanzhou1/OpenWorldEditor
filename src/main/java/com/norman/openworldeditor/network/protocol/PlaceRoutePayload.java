package com.norman.openworldeditor.network.protocol;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Client -> server: place a sparse list of blocks where each position references an entry in a
 * compact {@link BlockStateId} palette (used by {@code PipeRouteTool} for directional belts and
 * corner bends) in a single atomic 2PC transaction.
 */
public record PlaceRoutePayload(
        List<BlockStateId> palette,
        int[] stateIndices,
        byte[] compatData,
        long[] packedPositions,
        boolean forcePlace,
        String summary) implements CustomPacketPayload {

    public static final int MAX_PALETTE = 64;
    public static final int MAX_POSITIONS = PlaceBlocksPayload.MAX_POSITIONS;
    public static final int MAX_SUMMARY_LENGTH = PlaceBlocksPayload.MAX_SUMMARY_LENGTH;

    public PlaceRoutePayload {
        Objects.requireNonNull(palette, "palette");
        if (palette.isEmpty() || palette.size() > MAX_PALETTE) {
            throw new IllegalArgumentException("Invalid route palette size: " + palette.size());
        }
        List<BlockStateId> copyPalette = new ArrayList<>(palette.size());
        for (BlockStateId id : palette) {
            Objects.requireNonNull(id, "palette entry");
            if (id.id().length() > FillSelectionPayload.MAX_ID_LENGTH) {
                throw new IllegalArgumentException("block id too long: " + id.id().length());
            }
            if (id.properties().size() > FillSelectionPayload.MAX_PROPERTIES) {
                throw new IllegalArgumentException("too many block properties: " + id.properties().size());
            }
            for (Map.Entry<String, String> e : id.properties().entrySet()) {
                if (e.getKey().length() > FillSelectionPayload.MAX_PROP_STRING_LENGTH
                        || e.getValue().length() > FillSelectionPayload.MAX_PROP_STRING_LENGTH) {
                    throw new IllegalArgumentException("property string too long in " + id.id());
                }
            }
            copyPalette.add(id);
        }
        palette = List.copyOf(copyPalette);

        Objects.requireNonNull(packedPositions, "packedPositions");
        if (packedPositions.length == 0 || packedPositions.length > MAX_POSITIONS) {
            throw new IllegalArgumentException("Invalid packedPositions length: " + packedPositions.length);
        }
        packedPositions = packedPositions.clone();

        Objects.requireNonNull(stateIndices, "stateIndices");
        if (stateIndices.length != packedPositions.length) {
            throw new IllegalArgumentException(
                    "stateIndices length " + stateIndices.length + " != positions " + packedPositions.length);
        }
        int[] cleanIndices = stateIndices.clone();
        for (int idx : cleanIndices) {
            if (idx < 0 || idx >= palette.size()) {
                throw new IllegalArgumentException("Palette index out of range: " + idx);
            }
        }
        stateIndices = cleanIndices;

        compatData = compatData == null ? new byte[0] : compatData.clone();
        if (compatData.length > FillSelectionPayload.MAX_COMPAT_BYTES) {
            throw new IllegalArgumentException("compatData too large: " + compatData.length);
        }
        summary = summary == null ? "" : (summary.length() > MAX_SUMMARY_LENGTH
                ? summary.substring(0, MAX_SUMMARY_LENGTH)
                : summary);
    }

    public static final Type<PlaceRoutePayload> TYPE = new Type<>(EditorProtocol.PLACE_ROUTE);

    public static final StreamCodec<FriendlyByteBuf, PlaceRoutePayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                buffer.writeVarInt(p.palette().size());
                for (BlockStateId id : p.palette()) {
                    buffer.writeUtf(id.id(), FillSelectionPayload.MAX_ID_LENGTH);
                    buffer.writeVarInt(id.properties().size());
                    for (Map.Entry<String, String> e : id.properties().entrySet()) {
                        buffer.writeUtf(e.getKey(), FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                        buffer.writeUtf(e.getValue(), FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                    }
                }
                buffer.writeVarInt(p.packedPositions().length);
                for (int i = 0; i < p.packedPositions().length; i++) {
                    buffer.writeLong(p.packedPositions()[i]);
                    buffer.writeVarInt(p.stateIndices()[i]);
                }
                buffer.writeByteArray(p.compatData());
                buffer.writeBoolean(p.forcePlace());
                buffer.writeUtf(p.summary(), MAX_SUMMARY_LENGTH);
            },
            buffer -> {
                int paletteCount = Math.max(1, Math.min(MAX_PALETTE, buffer.readVarInt()));
                List<BlockStateId> palette = new ArrayList<>(paletteCount);
                for (int i = 0; i < paletteCount; i++) {
                    String blockId = buffer.readUtf(FillSelectionPayload.MAX_ID_LENGTH);
                    int propCount = Math.max(0, Math.min(FillSelectionPayload.MAX_PROPERTIES, buffer.readVarInt()));
                    TreeMap<String, String> props = new TreeMap<>();
                    for (int j = 0; j < propCount; j++) {
                        String k = buffer.readUtf(FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                        String v = buffer.readUtf(FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                        props.put(k, v);
                    }
                    palette.add(BlockStateId.of(blockId, props));
                }
                int posCount = Math.max(1, Math.min(MAX_POSITIONS, buffer.readVarInt()));
                long[] packedPositions = new long[posCount];
                int[] stateIndices = new int[posCount];
                for (int i = 0; i < posCount; i++) {
                    packedPositions[i] = buffer.readLong();
                    stateIndices[i] = buffer.readVarInt();
                }
                byte[] compatData = buffer.readByteArray(FillSelectionPayload.MAX_COMPAT_BYTES);
                boolean forcePlace = buffer.readBoolean();
                String summary = buffer.readUtf(MAX_SUMMARY_LENGTH);
                return new PlaceRoutePayload(palette, stateIndices, compatData, packedPositions, forcePlace, summary);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
