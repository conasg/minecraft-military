package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ClusterPattern;
import com.conasg.modernwarfare.core.warhead.MineWarhead;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.charge.ChargeEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.random.RandomGenerator;

/** Opens a shell full of mines. */
public final class MineEffects {

    /** Opened on the ground they are not thrown harder than from this height. */
    private static final double LEAST = 6;

    private MineEffects() {
    }

    /** They come down right below: the shell is fired over its target, and a small parachute would take its speed off them. */
    public static void scatter(ServerLevel level, double x, double y, double z, int mines, double spread) {
        double height = y - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        Vec3 from = new Vec3(x, y, z);
        long until = level.getGameTime() + MineWarhead.LASTS;
        ClusterPattern.open(com.conasg.modernwarfare.core.math.Vec3.ZERO, Math.max(LEAST, height), mines, spread, RandomGenerator.getDefault())
                .forEach(way -> ChargeEntity.scatter(level, from, Conv.mc(way), until));
        OverpressureBridge.openCluster(level, x, y, z);
        BlastEffects.impactSound(level, x, y, z, ModernWarfareSounds.IMPACT_CLUSTER,
                ModernWarfareSounds.IMPACT_CLUSTER_VOLUME, ModernWarfareSounds.IMPACT_CLUSTER_PITCH);
    }
}
