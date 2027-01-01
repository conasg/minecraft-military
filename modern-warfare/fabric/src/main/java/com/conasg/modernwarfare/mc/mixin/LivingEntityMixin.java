package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.grenade.FlashbangStun;
import com.conasg.modernwarfare.mc.medic.Wounds;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.team.VanillaTeamMirror;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.waypoints.WaypointTransmitter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/**
 * A vehicle's walls protect whoever is inside. The game would hit them as if they sat in the open. Also keeps creatures
 * still while a flashbang has them blinded.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    /** Legs move for the steps somebody takes over the floor of a vehicle, and not for how far it carries them. */
    @ModifyVariable(method = "updateWalkAnimation", at = @At("HEAD"), argsOnly = true)
    private float modernWarfare$walkInVehicle(float distance) {
        OnFoot place = OnFoot.of((LivingEntity) (Object) this);
        return place == null ? distance : place.steps();
    }

    @WrapMethod(method = "hurtServer")
    private boolean modernWarfare$shelterInVehicles(ServerLevel level, DamageSource source, float amount, Operation<Boolean> original) {
        float left = VehicleEntity.reaching(level, (LivingEntity) (Object) this, source, amount);
        return (left > 0 || amount <= 0) && original.call(level, source, left);
    }

    /** The locator bar only points at teammates, or it would give away every enemy. */
    @ModifyReturnValue(method = "makeWaypointConnectionWith", at = @At("RETURN"))
    private Optional<WaypointTransmitter.Connection> modernWarfare$pointAtFriends(Optional<WaypointTransmitter.Connection> connection,
                                                                                  @Local(argsOnly = true) ServerPlayer viewer) {
        return (Object) this instanceof Player player && !VanillaTeamMirror.areTeammates(player, viewer) ? Optional.empty() : connection;
    }

    @ModifyReturnValue(method = "isImmobile", at = @At("RETURN"))
    private boolean modernWarfare$standBlinded(boolean immobile) {
        return immobile || Ragdolls.is((LivingEntity) (Object) this) || FlashbangStun.isStunned((LivingEntity) (Object) this);
    }

    /** Whoever fell is moved by their body and by nothing else. */
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$fall(Vec3 input, CallbackInfo ci) {
        if (Ragdolls.is((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }

    /** Creatures leave somebody alone who no longer moves. */
    @ModifyReturnValue(method = "canBeSeenAsEnemy", at = @At("RETURN"))
    private boolean modernWarfare$leaveTheWounded(boolean seen) {
        return seen && !Wounds.is((LivingEntity) (Object) this);
    }

    @ModifyReturnValue(method = "isPushable", at = @At("RETURN"))
    private boolean modernWarfare$stepOverTheFallen(boolean pushable) {
        return pushable && !Ragdolls.is((LivingEntity) (Object) this);
    }

    /** The body stays where it fell until they come back to life. The game would take it away after a second. */
    @Inject(method = "tickDeath", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$leaveTheBody(CallbackInfo ci) {
        if (Ragdolls.is((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }
}
