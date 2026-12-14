package com.conasg.overpressure.mc.client.mixin;

import com.conasg.overpressure.mc.client.ClientTraumaState;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies damped high-frequency jolt & low-frequency blast rumble camera shake. */
@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow
    private float yRot;

    @Shadow
    private float xRot;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void overpressure$applyBlastShake(float partialTick, CallbackInfo ci) {
        if (ClientTraumaState.cameraShake() <= 0.004f) {
            return;
        }
        float yaw = yRot + ClientTraumaState.shakeYawOffset(partialTick);
        float pitch = Mth.clamp(xRot + ClientTraumaState.shakePitchOffset(partialTick), -90.0f, 90.0f);
        setRotation(yaw, pitch);
    }
}
