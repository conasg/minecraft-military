package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.client.FpvController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Overrides the camera orientation while in FPV so the goggles look along the drone's
 * front/belly camera rather than the drone entity's body rotation.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow
    private Entity entity;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void ordnance$applyFpvOrientation(float partialTick, CallbackInfo ci) {
        if (FpvController.active() && entity instanceof DroneEntity) {
            setRotation(FpvController.cameraYaw(), FpvController.cameraPitch());
        }
    }
}
