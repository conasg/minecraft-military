package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Somebody standing in a vehicle tilts with it, so they look, reach and shoot from there, and along where they see their cross. */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @Inject(method = "getViewVector", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$lookTilted(float partialTick, CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        OnFoot place = OnFoot.of(self);
        if (place != null) {
            cir.setReturnValue(Conv.mc(place.look(self.getViewYRot(partialTick), self.getViewXRot(partialTick), partialTick)));
        }
    }

    @Inject(method = "getLookAngle", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$lookTilted(CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        OnFoot place = OnFoot.of(self);
        if (place != null) {
            cir.setReturnValue(Conv.mc(place.look(self.getYRot(), self.getXRot(), 1.0f)));
        }
    }

    @Inject(method = "getEyePosition()Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$eyesTilted(CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        OnFoot place = OnFoot.of(self);
        if (place != null) {
            cir.setReturnValue(Conv.mc(place.eye(1.0f, self.getEyeHeight())));
        }
    }

    @Inject(method = "getEyePosition(F)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$eyesTilted(float partialTick, CallbackInfoReturnable<Vec3> cir) {
        Entity self = (Entity) (Object) this;
        OnFoot place = OnFoot.of(self);
        if (place != null) {
            cir.setReturnValue(Conv.mc(place.eye(partialTick, self.getEyeHeight())));
        }
    }

    /** Arms and legs of somebody thrown against a wall may reach into it a little. */
    @Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$breatheWhereTheyFell(CallbackInfoReturnable<Boolean> cir) {
        if (Ragdolls.is((Entity) (Object) this)) {
            cir.setReturnValue(false);
        }
    }

    /** A strong blast throws people off their feet instead of pushing them along. */
    @Inject(method = "pushFromExplosion", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$throwOver(Vec3 push, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && Ragdolls.blast(player, push)) {
            ci.cancel();
        }
    }
}
