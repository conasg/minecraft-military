package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.vehicle.AirSight;
import com.conasg.modernwarfare.mc.client.vehicle.GunnerSight;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleDriver;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A driver's hands are on the wheel. Shader packs draw hands their own way, but both end up here. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsMixin {

    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$handsOnTheWheel(CallbackInfo ci) {
        if (VehicleDriver.isDriving() || GunnerSight.isOn() || AirSight.isArmed()) {
            ci.cancel();
        }
    }
}
