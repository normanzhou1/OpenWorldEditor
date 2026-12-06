package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: requests temporary player anchoring near {@code (x, y, z)} and opening the
 * block's native container GUI.
 */
public record OpenMachineGuiPayload(int x, int y, int z) implements CustomPacketPayload {

    public static final Type<OpenMachineGuiPayload> TYPE = new Type<>(EditorProtocol.OPEN_MACHINE_GUI);

    public static final StreamCodec<FriendlyByteBuf, OpenMachineGuiPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.x());
                buf.writeVarInt(p.y());
                buf.writeVarInt(p.z());
            },
            buf -> new OpenMachineGuiPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
