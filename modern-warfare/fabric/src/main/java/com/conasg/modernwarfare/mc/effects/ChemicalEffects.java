package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ChemicalAgent;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Optional;

/** Builds the coherent, dissipating cloud field for chemical warheads. */
public final class ChemicalEffects {

    private static final double PUFF_DENSITY = 0.8;
    private static final float CORE_FRACTION = 0.5f;
    private static final float PUFF_MAX = 5.0f;
    private static final float PUFF_MIN = 2.5f;
    private static final int DURATION = 320;
    private static final int COLOUR_BLISTER = 0xb6c423;
    private static final int COLOUR_NERVE = 0x7a2f9c;

    private ChemicalEffects() {
    }

    public static void apply(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double z = report.center().z();
        BlastEffects.impactSound(level, x, report.center().y(), z, ModernWarfareSounds.IMPACT_CHEMICAL,
                ModernWarfareSounds.IMPACT_CHEMICAL_VOLUME, ModernWarfareSounds.IMPACT_CHEMICAL_PITCH);
        // Release true 3D door-seeping, terrain-hugging volumetric chemical gas via Overpressure
        // (CBRN suits tagged #overpressure:radiation_protective automatically protect against exposure).
        OverpressureBridge.releaseChemicalPlume(level, report);
    }

    private static void spawnCloud(ServerLevel level, double x, double z,
                                   float radius, int duration, int colour, boolean nerve) {
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
        AreaEffectCloud cloud = new AreaEffectCloud(level, x, surfaceY + 0.3, z);
        cloud.setRadius(radius);
        cloud.setRadiusOnUse(-0.05f);
        cloud.setRadiusPerTick(-radius / duration);
        cloud.setWaitTime(5);
        cloud.setDuration(duration);
        cloud.setPotionContents(new PotionContents(Optional.empty(), Optional.of(colour),
                nerve ? nerveEffects() : blisterEffects(), Optional.empty()));
        level.addFreshEntity(cloud);
    }

    private static List<MobEffectInstance> blisterEffects() {
        return List.of(
                new MobEffectInstance(MobEffects.POISON, 120, 1),
                new MobEffectInstance(MobEffects.SLOWNESS, 160, 1),
                new MobEffectInstance(MobEffects.WEAKNESS, 160, 0),
                new MobEffectInstance(MobEffects.MINING_FATIGUE, 160, 1),
                new MobEffectInstance(MobEffects.NAUSEA, 160, 0),
                new MobEffectInstance(MobEffects.BLINDNESS, 120, 0));
    }

    private static List<MobEffectInstance> nerveEffects() {
        return List.of(
                new MobEffectInstance(MobEffects.WITHER, 200, 1),
                new MobEffectInstance(MobEffects.SLOWNESS, 160, 1),
                new MobEffectInstance(MobEffects.WEAKNESS, 160, 0),
                new MobEffectInstance(MobEffects.MINING_FATIGUE, 160, 1),
                new MobEffectInstance(MobEffects.NAUSEA, 160, 0));
    }
}
