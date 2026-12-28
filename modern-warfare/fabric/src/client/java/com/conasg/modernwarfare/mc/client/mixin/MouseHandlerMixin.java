package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.client.mortar.MortarSight;
import com.conasg.modernwarfare.mc.client.vehicle.GunnerSight;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** At a gunner's sight and at a scope the wheel zooms, and the mouse moves the view as slowly as the zoom calls for. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$zoomSight(long window, double across, double along, CallbackInfo ci) {
        if (minecraft.gui.screen() == null && minecraft.gui.overlay() == null && (MortarSight.scroll(along) || GunnerSight.scroll(along) || GunHands.scroll(along))) {
            ci.cancel();
        }
    }

    @Inject(method = "turnPlayer", at = @At("HEAD"))
    private void modernWarfare$recoil(double seconds, CallbackInfo ci) {
        if (minecraft.player != null) {
            GunHands.frame(minecraft.player);
        }
    }

    @WrapOperation(method = "turnPlayer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void modernWarfare$steadySight(LocalPlayer player, double across, double up, Operation<Void> turn) {
        double slower = GunnerSight.magnification();
        turn.call(player, across / slower, up / slower);
    }
}
