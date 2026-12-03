package com.norman.client;

import com.norman.client.ldlib.EditorSession;
import com.norman.openworldeditor.engine.core.selection.BlockBox;
import com.norman.openworldeditor.network.NeoForgeNetwork;
import com.norman.openworldeditor.network.protocol.ClearSelectionPayload;
import com.norman.openworldeditor.network.protocol.EditorProtocol;
import com.norman.openworldeditor.network.protocol.EnterEditorPayload;
import com.norman.openworldeditor.network.protocol.ExitEditorPayload;
import com.norman.openworldeditor.network.protocol.SelectionBoxPayload;
import com.norman.openworldeditor.network.protocol.SelectionCornerPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Client-side network bridge for editor protocol v2.
 */
public final class EditorClientNetwork {

    private EditorClientNetwork() {
    }

    /** Connects the common network listener to the client-side {@link EditorSession}. */
    public static void register() {
        NeoForgeNetwork.setClientEditorStateListener(
                payload -> EditorSession.onServerState(Minecraft.getInstance(), payload));
    }

    /** Sends an enter-editor handshake carrying {@link EditorProtocol#VERSION}. */
    public static void requestEnter() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new EnterEditorPayload(EditorProtocol.VERSION));
    }

    /** Notifies the server that this client is leaving editor mode. */
    public static void sendExit() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(ExitEditorPayload.INSTANCE);
    }

    /** Offers a picked block coordinate as the next selection corner. */
    public static void sendSelectionCorner(BlockPos pos) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new SelectionCornerPayload(pos.getX(), pos.getY(), pos.getZ()));
    }

    /** Submits an updated inclusive selection box from corner gizmo adjustments. */
    public static void sendSelectionBox(BlockBox box) {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(new SelectionBoxPayload(
                box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ()));
    }

    /** Clears the server-side selection state. */
    public static void clearSelection() {
        if (Minecraft.getInstance().getConnection() == null) {
            return;
        }
        ClientPacketDistributor.sendToServer(ClearSelectionPayload.INSTANCE);
    }
}
