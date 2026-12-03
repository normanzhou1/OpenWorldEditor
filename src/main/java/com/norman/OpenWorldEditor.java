package com.norman;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

@Mod(OpenWorldEditor.MODID)
public class OpenWorldEditor {
    public static final String MODID = "openworldeditor";
    public static final Logger LOGGER = LogUtils.getLogger();

    public OpenWorldEditor(IEventBus modEventBus, ModContainer modContainer) {
        NeoForge.EVENT_BUS.register(this);
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    /**
     * The editor camera drags the player entity along as its chunk-loading anchor and teleports it back
     * when the editor closes, both of which are large, instant position jumps. Vanilla answers those
     * with "moved too quickly", teleports the player straight back and makes the editor camera look
     * broken (player never follows; pose restore is undone), so the check can be disabled while the
     * client-driven editor anchor is active.
     *
     * <p>Set through the {@link GameRules} API on purpose: 26.2 uses snake_case rule ids, and the old
     * {@code gamerule playerMovementCheck false} command fails with "Incorrect argument" while only
     * logging at INFO.
     */
    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        if (!Config.DISABLE_PLAYER_MOVEMENT_CHECK.getAsBoolean()) {
            return;
        }
        MinecraftServer server = event.getServer();
        server.getGameRules().set(GameRules.PLAYER_MOVEMENT_CHECK, false, server);
        LOGGER.info("Editor viewport: player_movement_check is now {}",
                server.getGameRules().get(GameRules.PLAYER_MOVEMENT_CHECK));
    }
}
