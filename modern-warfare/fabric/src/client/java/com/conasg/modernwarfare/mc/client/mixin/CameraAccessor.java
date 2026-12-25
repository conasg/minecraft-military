package com.conasg.modernwarfare.mc.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Aims a camera that follows no entity. Must hold nothing but accessors, or the game will not start. */
@Mixin(Camera.class)
public interface CameraAccessor {

    @Accessor("initialized")
    void modernWarfare$setInitialized(boolean initialized);

    @Accessor("fov")
    void modernWarfare$setFov(float fov);

    @Invoker("setPosition")
    void modernWarfare$setPosition(Vec3 position);

    @Invoker("setRotation")
    void modernWarfare$setRotation(float yaw, float pitch);
}
