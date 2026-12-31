package com.conasg.modernwarfare.mc.airdefense;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Chooses what a SAM battery fires at: the big threats first, then whatever can be met soonest. Threats that
 * the guns should handle are left alone.
 */
public final class SamTargeting {

    /**
     * A small threat must stay out of the guns' reach this long before it gets a missile, so that one
     * swerve does not cost a rocket.
     */
    private static final int PATIENCE_TICKS = 20;

    /** Small threats the guns will not get, and when that was first so. */
    private final Map<Integer, Long> uncoveredSince = new HashMap<>();

    public Optional<Engagement> select(ServerLevel level, List<RadarBlockEntity> radars,
                                       BatteryBlockEntity battery, MissileConfig config,
                                       BatteryInstallation installation) {
        Set<Integer> engaged = installation.engagedThreats();
        Set<Integer> considered = new HashSet<>();
        List<Engagement> options = new ArrayList<>();
        for (RadarBlockEntity radar : radars) {
            for (Track track : radar.tracks()) {
                Entity threat = level.getEntity((int) track.id());
                if (threat == null || !threat.isAlive() || !considered.add(threat.getId())
                        || (threat instanceof CruiseMissileEntity missile && (missile.isInterceptor() || missile.isCrippled()))
                        || (threat instanceof DroneEntity drone && drone.isCrippled())
                        || radar.isFriendly(threat.getId()) || engaged.contains(threat.getId())) {
                    continue;
                }
                battery.solveIntercept(threat, config)
                        .ifPresent(solution -> options.add(new Engagement(radar, threat, solution)));
            }
        }
        uncoveredSince.keySet().retainAll(considered);
        if (options.isEmpty()) {
            return Optional.empty();
        }
        options.sort(Comparator.comparing((Engagement e) -> GunCover.isSmall(e.threat))
                .thenComparingDouble(e -> e.solution.time()));
        GunCover guns = new GunCover(level, radars);
        for (Engagement option : options) {
            if (!isLeftToGuns(level, guns, option.threat)
                    && !installation.hasBetterShot(level, option.threat, option.solution.time(), config)) {
                return Optional.of(option);
            }
        }
        return Optional.empty();
    }

    private boolean isLeftToGuns(ServerLevel level, GunCover guns, Entity threat) {
        if (guns.isEmpty() || !guns.prefersGuns(threat)) {
            return false;
        }
        if (guns.takes(threat)) {
            uncoveredSince.remove(threat.getId());
            return true;
        }
        long now = level.getGameTime();
        return now - uncoveredSince.computeIfAbsent(threat.getId(), id -> now) < PATIENCE_TICKS;
    }

    public record Engagement(RadarBlockEntity radar, Entity threat, InterceptSolver.Solution solution) {
    }
}
