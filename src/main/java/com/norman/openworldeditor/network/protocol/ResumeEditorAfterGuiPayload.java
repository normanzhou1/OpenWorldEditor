package com.norman.openworldeditor.network.protocol;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → server: notifies the server that the player closed the native machine GUI and the
 * editor is resuming, restoring the player's anchored pose.
 */
public final class ResumeEditorAfterGuiPayload implements CustomPacketPayload {

    public static final ResumeEditorAfterGuiPayload INSTANCE = new ResumeEditorAfterGuiPayload();
    public static final Type<ResumeEditorAfterGuiPayload> TYPE = new Type<>(EditorProtocol.RESUME_EDITOR_AFTER_GUI);
    public static final StreamCodec<FriendlyByteBuf, ResumeEditorAfterGuiPayload> CODEC =
            StreamCodec.unit(INSTANCE);

    private ResumeEditorAfterGuiPayload() {
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
