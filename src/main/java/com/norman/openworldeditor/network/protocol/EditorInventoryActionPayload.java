package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/**
 * Client → server: creative big-backpack / inventory action inside the editor so players can
 * stage items/upgrades/blueprints into their real inventory before opening a machine GUI.
 */
public record EditorInventoryActionPayload(
        Action action,
        int slotA,
        int slotB,
        ItemStack stack) implements CustomPacketPayload {

    public enum Action {
        GIVE_ITEM,
        SET_SLOT,
        SWAP_SLOTS,
        CLEAR_SLOT,
        CLEAR_BACKPACK
    }

    public EditorInventoryActionPayload {
        stack = stack == null ? ItemStack.EMPTY : stack.copy();
    }

    public static final Type<EditorInventoryActionPayload> TYPE =
            new Type<>(EditorProtocol.EDITOR_INVENTORY_ACTION);

    public static final StreamCodec<RegistryFriendlyByteBuf, EditorInventoryActionPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeEnum(p.action());
                buf.writeVarInt(p.slotA());
                buf.writeVarInt(p.slotB());
                ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.stack());
            },
            buf -> new EditorInventoryActionPayload(
                    buf.readEnum(Action.class),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
