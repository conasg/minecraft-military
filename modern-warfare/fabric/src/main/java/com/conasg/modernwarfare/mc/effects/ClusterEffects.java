package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ClusterPattern;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.mc.BombletEntity;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.random.RandomGenerator;

/** Opens a cluster warhead in the air. */
public final class ClusterEffects {

    private ClusterEffects() {
    }

    public static void apply(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double y = report.center().y();
        double z = report.center().z();
        double height = y - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        ClusterPattern.open(report.impactVelocity(), height, report.submunitions(), report.radius(), RandomGenerator.getDefault())
                .forEach(way -> BombletEntity.dropImpactFuzed(level, new Vec3(x, y, z), Conv.mc(way)));
        OverpressureBridge.openCluster(level, x, y, z);
        BlastEffects.impactSound(level, x, y, z, ModernWarfareSounds.IMPACT_CLUSTER,
                ModernWarfareSounds.IMPACT_CLUSTER_VOLUME, ModernWarfareSounds.IMPACT_CLUSTER_PITCH);
    }
}
