package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ImpactReport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Applies the patchy radial fire field and entity ignition of a napalm impact. */
public final class NapalmEffects {

    private static final float WHUMP = 1.0f;
    private static final double SOLID_CORE = 0.3;
    private static final double PATCH_FLOOR = 0.4;
    private static final int PATCH_SCALE = 3;

    private NapalmEffects() {
    }

    public static void apply(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double y = report.center().y();
        double z = report.center().z();
        BlockPos at = BlockPos.containing(x, y, z);
        // Delegate flash-splash fire coating (respecting shelters/roofs), oily black volumetric smoke,
        // and shockwave-delayed ignition acoustics to Overpressure!
        OverpressureBridge.detonateNapalm(level, report);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(report.radius()))) {
            entity.igniteForSeconds(8.0f);
        }
    }

    private static double smoothstep(double edge0, double edge1, double value) {
        double t = Mth.clamp((value - edge0) / (edge1 - edge0), 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }

    private static double fireNoise(int x, int z, int seed) {
        int cellX = Math.floorDiv(x, PATCH_SCALE);
        int cellZ = Math.floorDiv(z, PATCH_SCALE);
        int hash = cellX * 374761393 + cellZ * 668265263 + seed * 362437;
        hash = (hash ^ (hash >>> 13)) * 1274126177;
        hash ^= hash >>> 16;
        return (hash & 0xfffff) / (double) 0xfffff;
    }
}
