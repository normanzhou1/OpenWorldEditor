package com.norman;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Common configuration for OpenWorldEditor. */
public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue DISABLE_PLAYER_MOVEMENT_CHECK = BUILDER
            .comment("Disable vanilla player_movement_check on server start while the client-driven editor anchor is used.")
            .define("disablePlayerMovementCheck", true);

    static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }
}
