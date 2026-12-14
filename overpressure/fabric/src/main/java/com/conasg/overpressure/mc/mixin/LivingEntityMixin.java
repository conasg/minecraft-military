package com.conasg.overpressure.mc.mixin;

import com.conasg.overpressure.mc.radiation.OverpressureEffects;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents milk buckets (and generic {@code removeAllEffects()} clears) from curing
 * {@code overpressure:irradiated} — Potassium Iodide tablets are strictly required to stop it.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Shadow
    @Nullable
    public abstract MobEffectInstance getEffect(Holder<MobEffect> effect);

    @Shadow
    public abstract boolean addEffect(MobEffectInstance instance);

    @Shadow
    public abstract boolean isAlive();

    @Unique
    @Nullable
    private MobEffectInstance overpressure$savedIrradiated;

    @Inject(method = "removeAllEffects", at = @At("HEAD"))
    private void overpressure$preserveIrradiatedBeforeClear(CallbackInfoReturnable<Boolean> cir) {
        if (this.isAlive()) {
            MobEffectInstance active = this.getEffect(OverpressureEffects.IRRADIATED);
            this.overpressure$savedIrradiated = active != null ? new MobEffectInstance(active) : null;
        } else {
            this.overpressure$savedIrradiated = null;
        }
    }

    @Inject(method = "removeAllEffects", at = @At("RETURN"))
    private void overpressure$restoreIrradiatedAfterClear(CallbackInfoReturnable<Boolean> cir) {
        if (this.overpressure$savedIrradiated != null && this.isAlive()) {
            this.addEffect(this.overpressure$savedIrradiated);
            this.overpressure$savedIrradiated = null;
        }
    }
}
