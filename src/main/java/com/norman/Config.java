package com.norman;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Common configuration for OpenWorldEditor. */
public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue DISABLE_PLAYER_MOVEMENT_CHECK = BUILDER
            .comment("Temporarily disable vanilla player_movement_check while at least one editor session is active, and restore the previous value after sessions close.")
            .define("disablePlayerMovementCheck", true);

    static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }
}
