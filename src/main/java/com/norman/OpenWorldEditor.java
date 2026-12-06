package com.norman;

import com.mojang.logging.LogUtils;
import com.norman.openworldeditor.engine.session.ServerEditorSessions;
import com.norman.openworldeditor.engine.world.ChunkLightSyncScheduler;
import com.norman.openworldeditor.engine.world.EditTaskScheduler;
import com.norman.openworldeditor.engine.world.ServerTelemetryManager;
import com.norman.openworldeditor.gametest.WorldEditGameTests;
import com.norman.openworldeditor.network.NeoForgeNetwork;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(OpenWorldEditor.MODID)
public class OpenWorldEditor {
    public static final String MODID = "openworldeditor";
    public static final Logger LOGGER = LogUtils.getLogger();

    public OpenWorldEditor(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(NeoForgeNetwork::register);
        WorldEditGameTests.register(modEventBus);
        ServerEditorSessions.register();
        EditTaskScheduler.register();
        ChunkLightSyncScheduler.register();
        ServerTelemetryManager.register();
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }
}
