package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.mc.BombletEntity;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** Opens a cluster carrier into independently arcing, impact-fuzed bomblets. */
public final class ClusterEffects {

    private static final double SPRAY_MIN = 0.40;
    private static final double SPRAY_SPAN = 0.60;
    private static final double ELEVATION_MIN = Math.toRadians(15);
    private static final double ELEVATION_SPAN = Math.toRadians(70);

    private ClusterEffects() {
    }

    public static void apply(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double y = report.center().y();
        double z = report.center().z();
        RandomSource random = level.getRandom();
        for (int i = 0; i < report.submunitions(); i++) {
            double azimuth = random.nextDouble() * Math.PI * 2;
            double elevation = ELEVATION_MIN + random.nextDouble() * ELEVATION_SPAN;
            double speed = SPRAY_MIN + random.nextDouble() * SPRAY_SPAN;
            double horizontal = Math.cos(elevation) * speed;
            Vec3 velocity = new Vec3(Math.cos(azimuth) * horizontal, Math.sin(elevation) * speed,
                    Math.sin(azimuth) * horizontal);
            BombletEntity.dropImpactFuzed(level, new Vec3(x, y, z), velocity);
        }
        BlastEffects.impactSound(level, x, y, z, ModernWarfareSounds.IMPACT_CLUSTER,
                ModernWarfareSounds.IMPACT_CLUSTER_VOLUME, ModernWarfareSounds.IMPACT_CLUSTER_PITCH);
    }
}
