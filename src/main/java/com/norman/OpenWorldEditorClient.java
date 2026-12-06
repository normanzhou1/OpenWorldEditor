package com.norman;

import com.norman.client.EditorClientNetwork;
import com.norman.client.EditorKeybinds;
import com.norman.client.EmbeddedMachineGuiHost;
import com.norman.client.ldlib.EditorSession;
import com.norman.client.ldlib.LdlibImeBridge;
import com.norman.client.viewport.BlueprintPreviewRenderer;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.EditorSelectionRenderer;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Client entry point of the NeoForge port of OpenWorldEditor.
 */
@Mod(value = OpenWorldEditor.MODID, dist = Dist.CLIENT)
public class OpenWorldEditorClient {
    public OpenWorldEditorClient(ModContainer container, IEventBus modEventBus) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        EditorClientNetwork.register();
        EmbeddedMachineGuiHost.register();

        // The editor keys are polled on the game bus; there is no KeyMapping to register because
        // right shift has to keep working while the editor screen (a screen) is open.
        NeoForge.EVENT_BUS.addListener(OpenWorldEditorClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(OpenWorldEditorClient::onClientLoggingOut);
        NeoForge.EVENT_BUS.addListener(EditorSelectionRenderer::onExtractLevelRenderState);
        NeoForge.EVENT_BUS.addListener(BlueprintPreviewRenderer::onSubmitCustomGeometry);
        NeoForge.EVENT_BUS.addListener(LdlibImeBridge::onScreenPreedit);
        NeoForge.EVENT_BUS.addListener(LdlibImeBridge::onScreenRenderPost);
    }

    /** Drives the editor keys, the editor window lifetime and the free camera once per client tick. */
    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        EditorSession.tick(client);
        EditorKeybinds.poll(client);
        EditorCameraController.tick(client);
    }

    private static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        EditorSession.onDisconnectOrLevelChange(Minecraft.getInstance());
    }
}
