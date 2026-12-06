package com.norman.openworldeditor.network.protocol;

import com.norman.openworldeditor.engine.core.telemetry.MachineTelemetry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * Server → client: pushes a read-only {@link MachineTelemetry} snapshot for a subscribed machine.
 */
public record MachineTelemetryPayload(
        int x,
        int y,
        int z,
        boolean valid,
        MachineTelemetry telemetry) implements CustomPacketPayload {

    public static MachineTelemetryPayload invalid(int x, int y, int z) {
        return new MachineTelemetryPayload(x, y, z, false, null);
    }

    public static final Type<MachineTelemetryPayload> TYPE = new Type<>(EditorProtocol.MACHINE_TELEMETRY);

    public static final StreamCodec<FriendlyByteBuf, MachineTelemetryPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.x());
                buf.writeVarInt(p.y());
                buf.writeVarInt(p.z());
                buf.writeBoolean(p.valid() && p.telemetry() != null);
                if (p.valid() && p.telemetry() != null) {
                    writeTelemetry(buf, p.telemetry());
                }
            },
            buf -> {
                int x = buf.readVarInt();
                int y = buf.readVarInt();
                int z = buf.readVarInt();
                boolean valid = buf.readBoolean();
                MachineTelemetry t = valid ? readTelemetry(buf) : null;
                return new MachineTelemetryPayload(x, y, z, valid, t);
            });

    private static void writeTelemetry(FriendlyByteBuf buf, MachineTelemetry t) {
        buf.writeVarInt(t.x());
        buf.writeVarInt(t.y());
        buf.writeVarInt(t.z());
        buf.writeUtf(t.blockId(), 128);
        buf.writeUtf(t.displayName(), 128);
        buf.writeBoolean(t.hasGui());
        buf.writeBoolean(t.active());
        buf.writeVarInt(t.progress());
        buf.writeVarInt(t.maxProgress());
        buf.writeUtf(t.recipeLabel(), 128);
        buf.writeBoolean(t.energy() != null);
        if (t.energy() != null) {
            buf.writeVarLong(t.energy().stored());
            buf.writeVarLong(t.energy().capacity());
            buf.writeUtf(t.energy().unit(), 16);
        }
        buf.writeVarInt(t.fluids().size());
        for (var f : t.fluids()) {
            buf.writeUtf(f.fluidName(), 96);
            buf.writeVarInt(f.amount());
            buf.writeVarInt(f.capacity());
            buf.writeInt(f.colorArgb());
        }
        buf.writeVarInt(t.items().size());
        for (var item : t.items()) {
            buf.writeUtf(item.itemId(), 128);
            buf.writeUtf(item.displayName(), 128);
            buf.writeVarInt(item.count());
        }
    }

    private static MachineTelemetry readTelemetry(FriendlyByteBuf buf) {
        int tx = buf.readVarInt();
        int ty = buf.readVarInt();
        int tz = buf.readVarInt();
        String blockId = buf.readUtf(128);
        String displayName = buf.readUtf(128);
        boolean hasGui = buf.readBoolean();
        boolean active = buf.readBoolean();
        int progress = buf.readVarInt();
        int maxProgress = buf.readVarInt();
        String recipeLabel = buf.readUtf(128);
        MachineTelemetry.EnergyInfo energy = null;
        if (buf.readBoolean()) {
            energy = new MachineTelemetry.EnergyInfo(buf.readVarLong(), buf.readVarLong(), buf.readUtf(16));
        }
        int fluidCount = Math.min(16, buf.readVarInt());
        List<MachineTelemetry.FluidTankInfo> fluids = new ArrayList<>(fluidCount);
        for (int i = 0; i < fluidCount; i++) {
            fluids.add(new MachineTelemetry.FluidTankInfo(
                    buf.readUtf(96), buf.readVarInt(), buf.readVarInt(), buf.readInt()));
        }
        int itemCount = Math.min(36, buf.readVarInt());
        List<MachineTelemetry.ItemSlotInfo> items = new ArrayList<>(itemCount);
        for (int i = 0; i < itemCount; i++) {
            items.add(new MachineTelemetry.ItemSlotInfo(
                    buf.readUtf(128), buf.readUtf(128), buf.readVarInt()));
        }
        return new MachineTelemetry(
                tx, ty, tz, blockId, displayName, hasGui, active, progress, maxProgress, recipeLabel,
                energy, fluids, items);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
