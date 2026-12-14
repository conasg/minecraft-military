package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvController;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts mouse attack/use inputs while flying an FPV drone: left-click queues a
 * bomber payload release instead of swinging, and right-click use is suppressed.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void ordnance$interceptAttack(CallbackInfoReturnable<Boolean> cir) {
        if (FpvController.active()) {
            FpvController.queueDrop();
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void ordnance$suppressContinueAttack(boolean leftClick, CallbackInfo ci) {
        if (FpvController.active()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void ordnance$suppressUseItem(CallbackInfo ci) {
        if (FpvController.active()) {
            ci.cancel();
        }
    }
}
