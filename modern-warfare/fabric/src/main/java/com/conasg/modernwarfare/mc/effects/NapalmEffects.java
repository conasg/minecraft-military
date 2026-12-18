package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ImpactReport;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/** Applies the patchy radial fire field and entity ignition of a napalm impact. */
public final class NapalmEffects {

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
}
