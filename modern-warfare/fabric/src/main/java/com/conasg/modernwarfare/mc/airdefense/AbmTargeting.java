package com.conasg.modernwarfare.mc.airdefense;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.ColdLaunch;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.mc.BallisticFlightManager;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Selects the first catchable hostile ballistic mission from a fused radar picture. */
public final class AbmTargeting {

    private AbmTargeting() {
    }

    public static Optional<Engagement> select(ServerLevel level, List<RadarBlockEntity> radars,
                                              Set<Integer> engaged, net.minecraft.world.phys.Vec3 muzzle,
                                              MissileConfig config, double minimumRange,
                                              BallisticFlightManager missions) {
        for (RadarBlockEntity radar : radars) {
            for (Track track : radar.tracks()) {
                int missionId = (int) track.id();
                if (missionId >= 0 || !missions.isLive(missionId)
                        || radar.isFriendly(missionId) || engaged.contains(missionId)) {
                    continue;
                }
                Vec3 threatPosition = missions.positionOf(missionId);
                Vec3 threatVelocity = missions.velocityOf(missionId);
                if (threatPosition == null || threatVelocity == null) {
                    continue;
                }
                Optional<InterceptSolver.Solution> solution = ColdLaunch.solve(
                        Conv.core(muzzle), config, minimumRange, threatPosition, threatVelocity,
                        missions.accelerationOf(missionId));
                if (solution.isEmpty()
                        || solution.get().point().y() <= level.getMinY()) {
                    continue;
                }
                return Optional.of(new Engagement(radar, missionId, solution.get()));
            }
        }
        return Optional.empty();
    }

    public record Engagement(RadarBlockEntity radar, int missionId, InterceptSolver.Solution solution) {
    }
}
