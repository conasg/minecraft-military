package com.conasg.overpressure.mc.radiation;

import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

/**
 * Registers Overpressure's radiological status effects:
 * <ul>
 *   <li>{@link #IRRADIATED}: Acute prompt nuclear irradiation (Wither-like lethal DoT applied ONLY
 *       by direct LOS nuclear blast flash — especially neutron weapons). Cannot be cleared by milk;
 *       only Potassium Iodide tablets cure it.</li>
 *   <li>{@link #RADIATION_RESISTANCE}: Potassium Iodide effect reducing direct radiation block tick
 *       damage by 55% (stacking multiplicatively with CBRN armor).</li>
 * </ul>
 */
public final class OverpressureEffects {

    public static final Holder<MobEffect> IRRADIATED = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Overpressure.id("irradiated"),
            new IrradiatedEffect()
    );

    public static final Holder<MobEffect> RADIATION_RESISTANCE = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT,
            Overpressure.id("radiation_resistance"),
            new RadiationResistanceEffect()
    );

    private OverpressureEffects() {}

    public static void register() {
        // Static initializers register both MobEffects.
    }

    private static final class IrradiatedEffect extends MobEffect {
        IrradiatedEffect() {
            super(MobEffectCategory.HARMFUL, 0x5A8F29); // sickly dark irradiated green
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            // Mirrors Wither tick cadence: amp 0 -> every 40t (2s), amp 1 -> 20t (1s), amp 2+ -> 12t
            int interval = Math.max(10, 40 >> Math.min(2, amplifier));
            return duration % interval == 0;
        }

        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
            // Wither-style lethal DoT (can kill; milk won't clear it — only Potassium Iodide cures it!)
            entity.hurtServer(level, level.damageSources().wither(), 1.0f + amplifier * 0.5f);
            return true;
        }
    }

    private static final class RadiationResistanceEffect extends MobEffect {
        RadiationResistanceEffect() {
            super(MobEffectCategory.BENEFICIAL, 0x4FC3F7);
        }
    }
}
