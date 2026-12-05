package com.norman.openworldeditor.network.protocol;

import com.norman.openworldeditor.engine.core.volume.MirrorAxis;
import com.norman.openworldeditor.engine.core.volume.Rotation90;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Client -> server: commit a blueprint brush stroke (one or more tiled blueprint origins) as a
 * single atomic 2PC transaction.
 */
public record PlaceBlueprintStrokePayload(
        long[] packedOrigins,
        MirrorAxis mirror,
        Rotation90 rotation,
        boolean protectBlueprintAir,
        boolean forcePlace,
        boolean smartCopy,
        boolean usePlacementSlot) implements CustomPacketPayload {

    public static final int MAX_ORIGINS = 512;

    public PlaceBlueprintStrokePayload {
        Objects.requireNonNull(packedOrigins, "packedOrigins");
        if (packedOrigins.length == 0 || packedOrigins.length > MAX_ORIGINS) {
            throw new IllegalArgumentException("Invalid packedOrigins length: " + packedOrigins.length);
        }
        packedOrigins = packedOrigins.clone();
        Objects.requireNonNull(mirror, "mirror");
        Objects.requireNonNull(rotation, "rotation");
    }

    public static final Type<PlaceBlueprintStrokePayload> TYPE =
            new Type<>(EditorProtocol.PLACE_BLUEPRINT_STROKE);

    public static final StreamCodec<FriendlyByteBuf, PlaceBlueprintStrokePayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                buffer.writeVarInt(p.packedOrigins().length);
                for (long packed : p.packedOrigins()) {
                    buffer.writeLong(packed);
                }
                buffer.writeEnum(p.mirror());
                buffer.writeEnum(p.rotation());
                buffer.writeBoolean(p.protectBlueprintAir());
                buffer.writeBoolean(p.forcePlace());
                buffer.writeBoolean(p.smartCopy());
                buffer.writeBoolean(p.usePlacementSlot());
            },
            buffer -> {
                int count = Math.max(1, Math.min(MAX_ORIGINS, buffer.readVarInt()));
                long[] origins = new long[count];
                for (int i = 0; i < count; i++) {
                    origins[i] = buffer.readLong();
                }
                return new PlaceBlueprintStrokePayload(
                        origins,
                        buffer.readEnum(MirrorAxis.class),
                        buffer.readEnum(Rotation90.class),
                        buffer.readBoolean(),
                        buffer.readBoolean(),
                        buffer.readBoolean(),
                        buffer.readBoolean());
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
