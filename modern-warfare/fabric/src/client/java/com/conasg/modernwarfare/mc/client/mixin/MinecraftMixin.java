package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.vehicle.GunnerSight;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleBayMarker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts mouse attack/use inputs while flying an FPV drone: left-click pulls the
 * drone's trigger instead of swinging, and right-click use is suppressed. While marking out a vehicle bay,
 * right-click picks a corner and left-click gives up.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Unique
    private static final int MARKER_CLICK_DELAY = 8;

    /** Held down, the game presses it again and again. */
    @Unique
    private static final int SIGHT_CLICK_DELAY = 12;

    @Shadow
    private int rightClickDelay;

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void ordnance$interceptAttack(CallbackInfoReturnable<Boolean> cir) {
        if (FpvController.active()) {
            FpvController.pullTrigger();
            cir.setReturnValue(false);
        } else if (VehicleBayMarker.active()) {
            VehicleBayMarker.stop();
            cir.setReturnValue(false);
        } else if (GunnerSight.isOn()) {
            cir.setReturnValue(false); // the sight looks at the button itself
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void ordnance$suppressContinueAttack(boolean leftClick, CallbackInfo ci) {
        if (FpvController.active() || GunnerSight.isOn()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ordnance$suppressUseItem(CallbackInfo ci) {
        if (FpvController.active()) {
            ci.cancel();
        } else if (VehicleBayMarker.active()) {
            // Held down, the game calls this several times a second.
            if (rightClickDelay == 0) {
                rightClickDelay = MARKER_CLICK_DELAY;
                VehicleBayMarker.click();
            }
            ci.cancel();
        } else if (rightClickDelay == 0 && GunnerSight.toggle()) {
            rightClickDelay = SIGHT_CLICK_DELAY;
            ci.cancel();
        } else if (GunnerSight.isOn()) {
            ci.cancel();
        }
    }
}
