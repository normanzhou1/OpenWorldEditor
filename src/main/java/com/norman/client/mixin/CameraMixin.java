package com.norman.client.mixin;

import com.norman.client.viewport.CameraAccess;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Turns a bare {@code Camera} into a usable view camera. Vanilla only ever prepares the single main
 * camera through {@code Camera.update}; everything it needs (pose, projection, culling frustum,
 * environment attribute probe) is private, so a second camera has to be assembled here.
 */
@Mixin(Camera.class)
public abstract class CameraMixin implements CameraAccess {

    @Shadow
    private Level level;

    @Shadow
    private Entity entity;

    @Shadow
    private float fov;

    @Shadow
    private float hudFov;

    @Shadow
    private float depthFar;

    @Shadow
    private boolean initialized;

    @Shadow
    private Frustum cullFrustum;

    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Invoker("setupPerspective")
    protected abstract void owe$invokeSetupPerspective(float zNear, float zFar, float fov, float width, float height);

    @Invoker("createProjectionMatrixForCulling")
    protected abstract Matrix4f owe$invokeCreateProjectionMatrixForCulling();

    @Override
    public void owe$prepare(
            ClientLevel newLevel,
            Entity newEntity,
            Vec3 position,
            float yaw,
            float pitch,
            float newFov,
            float newDepthFar,
            float width,
            float height) {
        this.level = newLevel;
        this.entity = newEntity;
        this.fov = newFov;
        this.hudFov = newFov;
        this.depthFar = newDepthFar;
        this.initialized = true;
        setPosition(position);
        setRotation(yaw, pitch);

        Camera self = (Camera) (Object) this;
        // Sky/fog/cloud colours and light come from the environment attributes at the camera position.
        self.attributeProbe().tick(newLevel, position);

        // Vanilla's near plane; the projection aspect ratio comes from the viewport target, which is
        // the whole point of rendering the world again instead of squeezing the main image.
        owe$invokeSetupPerspective(0.05f, newDepthFar, newFov, width, height);

        Matrix4f viewRotation = self.getViewRotationMatrix(new Matrix4f());
        this.cullFrustum = new Frustum(viewRotation, owe$invokeCreateProjectionMatrixForCulling());
        this.cullFrustum.prepare(position.x, position.y, position.z);
    }
}
