package com.norman.openworldeditor.network.protocol;

import com.norman.openworldeditor.engine.core.blueprint.BlockStateId;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.engine.core.world.FoundationFillMode;
import com.norman.openworldeditor.engine.core.world.PlanarizeOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Client -> server: execute a 2PC datum-plane foundation planarize transaction over an inclusive
 * world {@link BlockBox}.
 */
public record PlanarizePayload(
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        BlockStateId foundationState,
        int datumY,
        FoundationFillMode fillMode,
        int pillarSpacing,
        boolean clearAbove,
        boolean fillBelow,
        boolean protectStructures,
        boolean stopAtSolidGround) implements CustomPacketPayload {

    public PlanarizePayload {
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new IllegalArgumentException("Inverted planarize bounds");
        }
        Objects.requireNonNull(foundationState, "foundationState");
        if (foundationState.id().length() > FillSelectionPayload.MAX_ID_LENGTH) {
            throw new IllegalArgumentException("block id too long: " + foundationState.id().length());
        }
        if (foundationState.properties().size() > FillSelectionPayload.MAX_PROPERTIES) {
            throw new IllegalArgumentException("too many block properties");
        }
        for (Map.Entry<String, String> e : foundationState.properties().entrySet()) {
            if (e.getKey().length() > FillSelectionPayload.MAX_PROP_STRING_LENGTH
                    || e.getValue().length() > FillSelectionPayload.MAX_PROP_STRING_LENGTH) {
                throw new IllegalArgumentException("property string too long");
            }
        }
        Objects.requireNonNull(fillMode, "fillMode");
        if (pillarSpacing < PlanarizeOptions.MIN_PILLAR_SPACING
                || pillarSpacing > PlanarizeOptions.MAX_PILLAR_SPACING) {
            throw new IllegalArgumentException("pillarSpacing out of range: " + pillarSpacing);
        }
    }

    public BlockBox region() {
        return new BlockBox(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public PlanarizeOptions options() {
        return new PlanarizeOptions(
                datumY, fillMode, pillarSpacing, clearAbove, fillBelow, protectStructures, stopAtSolidGround);
    }

    public static final Type<PlanarizePayload> TYPE = new Type<>(EditorProtocol.PLANARIZE);

    public static final StreamCodec<FriendlyByteBuf, PlanarizePayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                buffer.writeVarInt(p.minX);
                buffer.writeVarInt(p.minY);
                buffer.writeVarInt(p.minZ);
                buffer.writeVarInt(p.maxX);
                buffer.writeVarInt(p.maxY);
                buffer.writeVarInt(p.maxZ);
                BlockStateId id = p.foundationState();
                buffer.writeUtf(id.id(), FillSelectionPayload.MAX_ID_LENGTH);
                buffer.writeVarInt(id.properties().size());
                for (Map.Entry<String, String> e : id.properties().entrySet()) {
                    buffer.writeUtf(e.getKey(), FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                    buffer.writeUtf(e.getValue(), FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                }
                buffer.writeVarInt(p.datumY);
                buffer.writeVarInt(p.fillMode.ordinal());
                buffer.writeVarInt(p.pillarSpacing);
                buffer.writeBoolean(p.clearAbove);
                buffer.writeBoolean(p.fillBelow);
                buffer.writeBoolean(p.protectStructures);
                buffer.writeBoolean(p.stopAtSolidGround);
            },
            buffer -> {
                int minX = buffer.readVarInt();
                int minY = buffer.readVarInt();
                int minZ = buffer.readVarInt();
                int maxX = buffer.readVarInt();
                int maxY = buffer.readVarInt();
                int maxZ = buffer.readVarInt();
                String blockId = buffer.readUtf(FillSelectionPayload.MAX_ID_LENGTH);
                int count = Math.max(0, Math.min(FillSelectionPayload.MAX_PROPERTIES, buffer.readVarInt()));
                TreeMap<String, String> props = new TreeMap<>();
                for (int i = 0; i < count; i++) {
                    String k = buffer.readUtf(FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                    String v = buffer.readUtf(FillSelectionPayload.MAX_PROP_STRING_LENGTH);
                    props.put(k, v);
                }
                int datumY = buffer.readVarInt();
                int modeOrd = buffer.readVarInt();
                FoundationFillMode[] modes = FoundationFillMode.values();
                FoundationFillMode mode = (modeOrd >= 0 && modeOrd < modes.length)
                        ? modes[modeOrd]
                        : FoundationFillMode.SOLID;
                int spacing = Math.max(PlanarizeOptions.MIN_PILLAR_SPACING,
                        Math.min(PlanarizeOptions.MAX_PILLAR_SPACING, buffer.readVarInt()));
                boolean clearAbove = buffer.readBoolean();
                boolean fillBelow = buffer.readBoolean();
                boolean protectStructures = buffer.readBoolean();
                boolean stopAtSolidGround = buffer.readBoolean();
                return new PlanarizePayload(
                        minX, minY, minZ, maxX, maxY, maxZ,
                        BlockStateId.of(blockId, props),
                        datumY, mode, spacing,
                        clearAbove, fillBelow, protectStructures, stopAtSolidGround);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
