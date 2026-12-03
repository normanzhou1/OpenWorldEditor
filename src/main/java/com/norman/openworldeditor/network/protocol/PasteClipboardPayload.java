package com.norman.openworldeditor.network.protocol;

import com.norman.openworldeditor.engine.core.volume.MirrorAxis;
import com.norman.openworldeditor.engine.core.volume.Rotation90;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Objects;

/**
 * Client -> server: commit a transformed paste or atomic move from the player's server clipboard.
 */
public record PasteClipboardPayload(
        int destX,
        int destY,
        int destZ,
        MirrorAxis mirror,
        Rotation90 rotation,
        boolean pasteAir,
        boolean keepExisting,
        boolean smartCopy,
        boolean moveFromSource,
        boolean selectAfter) implements CustomPacketPayload {

    public PasteClipboardPayload {
        Objects.requireNonNull(mirror, "mirror");
        Objects.requireNonNull(rotation, "rotation");
    }

    public static final Type<PasteClipboardPayload> TYPE = new Type<>(EditorProtocol.PASTE_CLIPBOARD);

    public static final StreamCodec<FriendlyByteBuf, PasteClipboardPayload> CODEC = StreamCodec.of(
            (buffer, p) -> {
                buffer.writeVarInt(p.destX);
                buffer.writeVarInt(p.destY);
                buffer.writeVarInt(p.destZ);
                buffer.writeVarInt(p.mirror.ordinal());
                buffer.writeVarInt(p.rotation.ordinal());
                buffer.writeBoolean(p.pasteAir);
                buffer.writeBoolean(p.keepExisting);
                buffer.writeBoolean(p.smartCopy);
                buffer.writeBoolean(p.moveFromSource);
                buffer.writeBoolean(p.selectAfter);
            },
            buffer -> {
                int x = buffer.readVarInt();
                int y = buffer.readVarInt();
                int z = buffer.readVarInt();
                MirrorAxis[] mirrors = MirrorAxis.values();
                int mOrd = buffer.readVarInt();
                MirrorAxis mirror = (mOrd >= 0 && mOrd < mirrors.length) ? mirrors[mOrd] : MirrorAxis.NONE;
                Rotation90[] rots = Rotation90.values();
                int rOrd = buffer.readVarInt();
                Rotation90 rotation = (rOrd >= 0 && rOrd < rots.length) ? rots[rOrd] : Rotation90.NONE;
                boolean pasteAir = buffer.readBoolean();
                boolean keepExisting = buffer.readBoolean();
                boolean smartCopy = buffer.readBoolean();
                boolean moveFromSource = buffer.readBoolean();
                boolean selectAfter = buffer.readBoolean();
                return new PasteClipboardPayload(
                        x, y, z, mirror, rotation, pasteAir, keepExisting, smartCopy, moveFromSource, selectAfter);
            });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
