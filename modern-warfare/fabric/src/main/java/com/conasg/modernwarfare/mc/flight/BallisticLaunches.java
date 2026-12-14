package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.BallisticFlightManager;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/** Shared world setup for ballistic launchers, independent of their solving and ammo policy. */
public final class BallisticLaunches {

    private BallisticLaunches() {
    }

    /** Resolve a block target to its centre, raised to the terrain surface when it is buried. */
    public static Vec3 surfaceTarget(BlockPos target, TerrainSampler terrain) {
        double x = target.getX() + 0.5;
        double z = target.getZ() + 0.5;
        double surface = terrain.groundHeight(x, z);
        return new Vec3(x, Math.max(target.getY() + 0.5, surface), z);
    }

    /** Register, construct, configure, and spawn one visible ballistic mission entity. */
    public static BallisticMissileEntity spawn(
            ServerLevel level,
            net.minecraft.world.phys.Vec3 muzzle,
            BallisticSolver.Solution solution,
            Vec3 target,
            BallisticConfig config,
            Item round,
            Warhead warhead,
            TerrainSampler terrain,
            String iffCode
    ) {
        int missionId = BallisticFlightManager.get(level).register(iffCode);
        BallisticMissileEntity missile =
                new BallisticMissileEntity(ModernWarfareRegistries.BALLISTIC_MISSILE, level);
        missile.setPos(muzzle.x, muzzle.y, muzzle.z);
        missile.launchBallistic(missionId, solution, target, config, round, warhead, terrain);
        missile.setIffCode(iffCode);
        level.addFreshEntity(missile);
        return missile;
    }
}
