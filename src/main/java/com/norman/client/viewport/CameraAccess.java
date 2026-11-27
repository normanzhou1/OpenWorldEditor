package com.norman.client.viewport;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Implemented by the {@code Camera} mixin: everything needed to turn a bare {@code Camera} into a
 * usable view camera (Minecraft only ever prepares its own main camera).
 */
public interface CameraAccess {

    /**
     * Turns this camera into an independent view camera at {@code position}, looking along
     * {@code yaw}/{@code pitch}, with the given FOV, far plane and viewport pixel size.
     */
    void owe$prepare(
            ClientLevel level,
            Entity entity,
            Vec3 position,
            float yaw,
            float pitch,
            float fov,
            float depthFar,
            float width,
            float height);
}
