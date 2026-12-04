package com.norman.openworldeditor.network.protocol;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Client → server: fill the active selection box with {@link #stateId()} and optional compat data.
 */
public record FillSelectionPayload(BlockStateId stateId, byte[] compatData) implements CustomPacketPayload {

    public static final int MAX_ID_LENGTH = 128;
    public static final int MAX_PROPERTIES = 64;
    public static final int MAX_PROP_STRING_LENGTH = 64;
    public static final int MAX_COMPAT_BYTES = 4096;

    public FillSelectionPayload(BlockStateId stateId) {
        this(stateId, new byte[0]);
    }

    public FillSelectionPayload {
        Objects.requireNonNull(stateId, "stateId");
        compatData = compatData == null ? new byte[0] : compatData.clone();
        if (compatData.length > MAX_COMPAT_BYTES) {
            throw new IllegalArgumentException("compatData too large: " + compatData.length);
        }
        if (stateId.id().length() > MAX_ID_LENGTH) {
            throw new IllegalArgumentException("block id too long: " + stateId.id().length());
        }
        if (stateId.properties().size() > MAX_PROPERTIES) {
            throw new IllegalArgumentException("too many block properties: " + stateId.properties().size());
        }
        for (Map.Entry<String, String> e : stateId.properties().entrySet()) {
            if (e.getKey().length() > MAX_PROP_STRING_LENGTH || e.getValue().length() > MAX_PROP_STRING_LENGTH) {
                throw new IllegalArgumentException("property string too long in " + stateId.id());
            }
        }
    }

    public static final Type<FillSelectionPayload> TYPE = new Type<>(EditorProtocol.FILL_SELECTION);

    public static final StreamCodec<FriendlyByteBuf, FillSelectionPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                BlockStateId id = payload.stateId();
                buffer.writeUtf(id.id(), MAX_ID_LENGTH);
                buffer.writeVarInt(id.properties().size());
                for (Map.Entry<String, String> e : id.properties().entrySet()) {
                    buffer.writeUtf(e.getKey(), MAX_PROP_STRING_LENGTH);
                    buffer.writeUtf(e.getValue(), MAX_PROP_STRING_LENGTH);
                }
                buffer.writeByteArray(payload.compatData());
            },
            buffer -> {
                String blockId = buffer.readUtf(MAX_ID_LENGTH);
                int count = Math.max(0, Math.min(MAX_PROPERTIES, buffer.readVarInt()));
                TreeMap<String, String> props = new TreeMap<>();
                for (int i = 0; i < count; i++) {
                    String k = buffer.readUtf(MAX_PROP_STRING_LENGTH);
                    String v = buffer.readUtf(MAX_PROP_STRING_LENGTH);
                    props.put(k, v);
                }
                byte[] compatData = buffer.readByteArray(MAX_COMPAT_BYTES);
                return new FillSelectionPayload(BlockStateId.of(blockId, props), compatData);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
