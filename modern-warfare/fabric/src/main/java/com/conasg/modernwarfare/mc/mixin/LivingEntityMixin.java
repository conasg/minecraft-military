package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.grenade.FlashbangStun;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * A vehicle's walls protect whoever is inside. The game would hit them as if they sat in the open. Also keeps creatures
 * still while a flashbang has them blinded.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @WrapMethod(method = "hurtServer")
    private boolean modernWarfare$shelterInVehicles(ServerLevel level, DamageSource source, float amount, Operation<Boolean> original) {
        float left = VehicleEntity.reaching(level, (LivingEntity) (Object) this, source, amount);
        return (left > 0 || amount <= 0) && original.call(level, source, left);
    }

    @ModifyReturnValue(method = "isImmobile", at = @At("RETURN"))
    private boolean modernWarfare$standBlinded(boolean immobile) {
        return immobile || FlashbangStun.isStunned((LivingEntity) (Object) this);
    }
}
