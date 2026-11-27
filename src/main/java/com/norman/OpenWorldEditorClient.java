package com.norman;

import com.norman.client.EditorKeybinds;
import com.norman.client.ldlib.LdlibEditorSpike;
import com.norman.client.viewport.EditorCameraController;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Client entry point of the NeoForge port of the editor viewport.
 *
 * <p>The Fabric original used Fabric API for the key mapping and the client tick; here the same two
 * hooks are NeoForge events wired up in the constructor. Everything else (the viewport recipe, the
 * input controller, the engine camera) is plain vanilla-mixin code and was copied unchanged.
 */
// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = OpenWorldEditor.MODID, dist = Dist.CLIENT)
// You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
@EventBusSubscriber(modid = OpenWorldEditor.MODID, value = Dist.CLIENT)
public class OpenWorldEditorClient {
    public OpenWorldEditorClient(ModContainer container, IEventBus modEventBus) {
        // Allows NeoForge to create a config screen for this mod's configs.
        // The config screen is accessed by going to the Mods screen > clicking on your mod > clicking on config.
        // Do not forget to add translations for the config options in the en_us.json file.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);

        // Key mappings are registered on the mod bus; ticking the editor is a game-bus event.
        modEventBus.addListener(EditorKeybinds::register);
        NeoForge.EVENT_BUS.addListener(OpenWorldEditorClient::onClientTick);
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        // Some client setup code
        OpenWorldEditor.LOGGER.info("HELLO FROM CLIENT SETUP");
        OpenWorldEditor.LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
    }

    /** Drives the editor keybind edge detection and the free camera once per client tick. */
    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        EditorKeybinds.poll(client);
        EditorCameraController.tick(client);
        LdlibEditorSpike.tick(client);
    }
}
