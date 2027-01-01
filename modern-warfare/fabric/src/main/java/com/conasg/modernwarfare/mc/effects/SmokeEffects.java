package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ClusterPattern;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.random.RandomGenerator;

/** Opens a smoke shell. */
public final class SmokeEffects {

    /** Opened on the ground they are not thrown harder than from this height. */
    private static final double LEAST = 6;

    private SmokeEffects() {
    }

    /** A single canister stays in its shell and smokes where that struck. */
    public static void open(ServerLevel level, double x, double y, double z, int canisters, double spread) {
        BlastEffects.impactSound(level, x, y, z, ModernWarfareSounds.SMOKE_SHELL_OPENS, ModernWarfareSounds.SMOKE_SHELL_VOLUME, 1f);
        if (canisters <= 1) {
            GrenadeEntity.canister(level, new Vec3(x, y + 0.3, z), Vec3.ZERO);
            return;
        }
        double height = y - level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        Vec3 from = new Vec3(x, y, z);
        ClusterPattern.open(com.conasg.modernwarfare.core.math.Vec3.ZERO, Math.max(LEAST, height), canisters, spread, RandomGenerator.getDefault())
                .forEach(way -> GrenadeEntity.canister(level, from, Conv.mc(way)));
        OverpressureBridge.openShell(level, x, y, z);
    }
}
