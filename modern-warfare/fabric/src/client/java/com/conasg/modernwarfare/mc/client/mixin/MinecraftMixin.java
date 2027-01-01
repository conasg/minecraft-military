package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.client.body.BodyView;
import com.conasg.modernwarfare.mc.client.medic.LastView;
import com.conasg.modernwarfare.mc.client.mortar.MortarSight;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import com.conasg.modernwarfare.mc.client.vehicle.AirSight;
import com.conasg.modernwarfare.mc.client.vehicle.CockpitHands;
import com.conasg.modernwarfare.mc.client.vehicle.GunnerSight;
import com.conasg.modernwarfare.mc.client.vehicle.LoaderHands;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleBayMarker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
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


    @Shadow
    private int rightClickDelay;

    @Shadow
    @Final
    public Options options;

    /** Somebody wounded can only look and wait. */
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void modernWarfare$doNothing(CallbackInfo ci) {
        if (LastView.isOn()) {
            for (KeyMapping key : new KeyMapping[] {options.keyInventory, options.keyDrop, options.keySwapOffhand, options.keyUse, options.keyAttack, options.keyPickItem}) {
                while (key.consumeClick()) { // forget it
                }
            }
            for (KeyMapping key : options.keyHotbarSlots) {
                while (key.consumeClick()) { // forget it
                }
            }
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void ordnance$interceptAttack(CallbackInfoReturnable<Boolean> cir) {
        if (RagdollView.isOwn()) {
            cir.setReturnValue(false);
        } else if (FpvController.active()) {
            FpvController.pullTrigger();
            cir.setReturnValue(false);
        } else if (VehicleBayMarker.active()) {
            VehicleBayMarker.stop();
            cir.setReturnValue(false);
        } else if (GunnerSight.isOn()) {
            GunnerSight.pull();
            cir.setReturnValue(false);
        } else if (AirSight.isArmed()) {
            AirSight.pull();
            cir.setReturnValue(false);
        } else if (LoaderHands.isAtWork() || GunHands.hasTrigger() || MortarSight.isOn()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void ordnance$suppressContinueAttack(boolean leftClick, CallbackInfo ci) {
        if (RagdollView.isOwn() || FpvController.active() || GunnerSight.isOn() || AirSight.isArmed() || LoaderHands.isAtWork() || GunHands.hasTrigger() || MortarSight.isOn()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ordnance$suppressUseItem(CallbackInfo ci) {
        if (RagdollView.isOwn() || FpvController.active() || MortarSight.press()) {
            ci.cancel();
        } else if (BodyView.press()) {
            rightClickDelay = MARKER_CLICK_DELAY;
            ci.cancel();
        } else if (VehicleBayMarker.active()) {
            // Held down, the game calls this several times a second.
            if (rightClickDelay == 0) {
                rightClickDelay = MARKER_CLICK_DELAY;
                VehicleBayMarker.click();
            }
            ci.cancel();
        } else if (!GunnerSight.isOn() && CockpitHands.press()) {
            ci.cancel();
        } else if (AirSight.toggle()) {
            ci.cancel();
        } else if (GunnerSight.toggle()) {
            ci.cancel();
        } else if (GunnerSight.isOn()) {
            ci.cancel();
        }
    }
}
