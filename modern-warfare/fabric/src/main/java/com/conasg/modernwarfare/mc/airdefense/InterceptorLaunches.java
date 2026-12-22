package com.conasg.modernwarfare.mc.airdefense;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.mc.BallisticFlightManager;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.MissionTargetSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Constructs and configures the two interceptor flight modes used by air-defence batteries. */
public final class InterceptorLaunches {

    private InterceptorLaunches() {
    }

    public static CruiseMissileEntity againstEntity(
            ServerLevel level,
            Vec3 muzzle,
            Entity threat,
            MissileConfig config,
            TerrainSampler terrain,
            InterceptorFuze fuze,
            String iffCode
    ) {
        CruiseMissileEntity interceptor = create(level, muzzle);
        interceptor.launchInterceptor(threat, config, new MarkerWarhead(), terrain, fuze);
        interceptor.setIffCode(iffCode);
        return interceptor;
    }

    public static CruiseMissileEntity againstMission(
            ServerLevel level,
            Vec3 muzzle,
            int missionId,
            BallisticFlightManager manager,
            MissileConfig config,
            TerrainSampler terrain,
            InterceptorFuze fuze,
            String iffCode
    ) {
        CruiseMissileEntity interceptor = create(level, muzzle);
        interceptor.launchMissionInterceptor(missionId,
                new MissionTargetSource(manager, missionId, manager.positionOf(missionId)),
                config, new MarkerWarhead(), terrain, fuze);
        interceptor.setIffCode(iffCode);
        return interceptor;
    }

    private static CruiseMissileEntity create(ServerLevel level, Vec3 muzzle) {
        CruiseMissileEntity interceptor =
                new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        interceptor.setPos(muzzle.x, muzzle.y, muzzle.z);
        return interceptor;
    }
}
