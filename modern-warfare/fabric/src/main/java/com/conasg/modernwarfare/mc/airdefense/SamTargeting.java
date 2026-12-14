package com.conasg.modernwarfare.mc.airdefense;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Selects the first catchable hostile from a fused radar picture for a SAM battery. */
public final class SamTargeting {

    private SamTargeting() {
    }

    public static Optional<Engagement> select(ServerLevel level, List<RadarBlockEntity> radars,
                                              Vec3 muzzle, MissileConfig config,
                                              BatteryInstallation installation) {
        Set<Integer> engaged = installation.engagedThreats();
        Set<Integer> considered = new HashSet<>();
        for (RadarBlockEntity radar : radars) {
            for (Track track : radar.tracks()) {
                Entity threat = level.getEntity((int) track.id());
                if (threat == null || !threat.isAlive() || !considered.add(threat.getId())
                        || (threat instanceof CruiseMissileEntity missile && (missile.isInterceptor() || missile.isCrippled()))
                        || (threat instanceof com.conasg.modernwarfare.mc.DroneEntity drone && drone.isCrippled())
                        || radar.isFriendly(threat.getId()) || engaged.contains(threat.getId())) {
                    continue;
                }

                Optional<InterceptSolver.Solution> solution = InterceptSolver.solve(
                        Conv.core(muzzle), config.terminalSpeed(), Conv.core(threat.position()),
                        Conv.core(threat.getDeltaMovement().scale(20.0)));
                if (solution.isEmpty() || solution.get().time() > config.maxFlightTime()
                        || installation.hasBetterShot(threat, solution.get().time(), config)) {
                    continue;
                }
                return Optional.of(new Engagement(radar, threat, solution.get()));
            }
        }
        return Optional.empty();
    }

    public record Engagement(RadarBlockEntity radar, Entity threat, InterceptSolver.Solution solution) {
    }
}
