package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.launch.LaunchGate;
import com.conasg.modernwarfare.mc.airdefense.GunCover;
import com.conasg.modernwarfare.mc.radar.ScopeBlip;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Stateless air-defence battle-management &amp; Weapon-Target Assignment (WTA) coordinator for
 * {@link PanelBlockEntity}. Handles linked weapon/EW site discovery, manual &amp; saturation track
 * engagement, asset callsign renaming, and per-site mode cycling.
 */
final class PanelAirDefenseCoordinator {

    private PanelAirDefenseCoordinator() {
    }

    static List<BatteryBlockEntity> linkedBatteries(ServerLevel server, List<BlockPos> wiredRadars) {
        List<BatteryBlockEntity> linked = new ArrayList<>();
        for (BatteryBlockEntity battery : BatteryBlockEntity.activeBatteries()) {
            if (battery.getLevel() == server && wiredRadars.stream().anyMatch(battery::isLinkedTo)) {
                linked.add(battery);
            }
        }
        return linked;
    }

    static List<CiwsBlockEntity> linkedCiws(ServerLevel server, List<BlockPos> wiredRadars) {
        List<CiwsBlockEntity> linked = new ArrayList<>();
        for (CiwsBlockEntity ciws : CiwsBlockEntity.activeCiws()) {
            if (ciws.getLevel() == server && wiredRadars.stream().anyMatch(ciws::isLinkedTo)) {
                linked.add(ciws);
            }
        }
        return linked;
    }

    static List<LaserTurretBlockEntity> linkedLasers(ServerLevel server, List<BlockPos> wiredRadars) {
        List<LaserTurretBlockEntity> linked = new ArrayList<>();
        for (LaserTurretBlockEntity laser : LaserTurretBlockEntity.activeLasers()) {
            if (laser.getLevel() == server && wiredRadars.stream().anyMatch(laser::isLinkedTo)) {
                linked.add(laser);
            }
        }
        return linked;
    }

    static List<JammerBlockEntity> linkedJammers(ServerLevel server, List<BlockPos> wiredRadars) {
        List<JammerBlockEntity> linked = new ArrayList<>();
        for (JammerBlockEntity jammer : JammerBlockEntity.activeJammers()) {
            if (jammer.getLevel() == server && wiredRadars.stream().anyMatch(jammer::isLinkedTo)) {
                linked.add(jammer);
            }
        }
        return linked;
    }

    static boolean engageTrack(ServerLevel server, List<BlockPos> wiredRadars,
                               List<RadarBlockEntity> radars, int trackId, @Nullable BlockPos preferredSite) {
        List<BatteryBlockEntity> batteries = linkedBatteries(server, wiredRadars);
        List<CiwsBlockEntity> ciwsList = linkedCiws(server, wiredRadars);
        List<LaserTurretBlockEntity> lasers = linkedLasers(server, wiredRadars);
        boolean launched = false;
        if (preferredSite != null) {
            for (BatteryBlockEntity battery : batteries) {
                if (battery.getBlockPos().equals(preferredSite)) {
                    launched = battery.engageTrackManually(server, radars, trackId, true);
                    break;
                }
            }
            if (!launched) {
                for (CiwsBlockEntity ciws : ciwsList) {
                    if (ciws.getBlockPos().equals(preferredSite)) {
                        launched = ciws.engageTrackManually(server, radars, trackId, true);
                        break;
                    }
                }
            }
            if (!launched) {
                for (LaserTurretBlockEntity laser : lasers) {
                    if (laser.getBlockPos().equals(preferredSite)) {
                        launched = laser.engageTrackManually(server, radars, trackId, true);
                        break;
                    }
                }
            }
        } else {
            launched = engageWithBest(server, radars, batteries, ciwsList, lasers, trackId);
        }
        return launched;
    }

    static int engageAllHostiles(ServerLevel server, List<BlockPos> wiredRadars,
                                 List<RadarBlockEntity> radars, List<ScopeBlip> blips) {
        List<BatteryBlockEntity> batteries = linkedBatteries(server, wiredRadars);
        List<CiwsBlockEntity> ciwsList = linkedCiws(server, wiredRadars);
        List<LaserTurretBlockEntity> lasers = linkedLasers(server, wiredRadars);
        Set<Integer> engaged = new HashSet<>();
        for (BatteryBlockEntity battery : batteries) {
            engaged.addAll(battery.engagedTargetIds());
        }

        List<ScopeBlip> hostiles = new ArrayList<>();
        for (ScopeBlip blip : blips) {
            int id = (int) blip.id();
            if (!blip.friendly() && !blip.interceptor() && !blip.engaged() && !engaged.contains(id)) {
                hostiles.add(blip);
            }
        }
        hostiles.sort(Comparator.comparingDouble(PanelAirDefenseCoordinator::threatUrgencyScore));

        int launched = 0;
        for (ScopeBlip blip : hostiles) {
            int trackId = (int) blip.id();
            if (engaged.contains(trackId)) {
                continue;
            }
            if (engageWithBest(server, radars, batteries, ciwsList, lasers, trackId)) {
                engaged.add(trackId);
                launched++;
            }
        }
        return launched;
    }

    /**
     * Fires the most suitable weapon that can hit the track now. A gun or laser that is used is taken off its
     * list, because it can only shoot at one thing at a time.
     */
    private static boolean engageWithBest(ServerLevel server, List<RadarBlockEntity> radars,
                                          List<BatteryBlockEntity> batteries, List<CiwsBlockEntity> ciwsList,
                                          List<LaserTurretBlockEntity> lasers, int trackId) {
        Entity target = trackId >= 0 ? server.getEntity(trackId) : null;
        boolean gunsFirst = target != null && !radars.isEmpty()
                && radars.getFirst().weaponPriority().prefersGuns(GunCover.isSmall(target));
        return (gunsFirst && engageWithGun(server, radars, ciwsList, lasers, trackId))
                || engageWithMissile(server, radars, batteries, trackId)
                || (!gunsFirst && engageWithGun(server, radars, ciwsList, lasers, trackId));
    }

    private static boolean engageWithMissile(ServerLevel server, List<RadarBlockEntity> radars,
                                             List<BatteryBlockEntity> batteries, int trackId) {
        BatteryBlockEntity best = pickBestBattery(server, radars, batteries, trackId);
        return best != null && best.engageTrackManually(server, radars, trackId, false);
    }

    /** Laser first, since it uses no ammunition. */
    private static boolean engageWithGun(ServerLevel server, List<RadarBlockEntity> radars,
                                         List<CiwsBlockEntity> ciwsList, List<LaserTurretBlockEntity> lasers,
                                         int trackId) {
        LaserTurretBlockEntity laser = pickBestLaser(server, radars, lasers, trackId);
        if (laser != null && laser.engageTrackManually(server, radars, trackId, false)) {
            lasers.remove(laser);
            return true;
        }
        CiwsBlockEntity ciws = pickBestCiws(server, radars, ciwsList, trackId);
        if (ciws != null && ciws.engageTrackManually(server, radars, trackId, false)) {
            ciwsList.remove(ciws);
            return true;
        }
        return false;
    }

    static boolean renameAsset(ServerLevel server, List<BlockPos> wiredRadars, BlockPos assetPos, String callsign) {
        if (wiredRadars.contains(assetPos) && server.getBlockEntity(assetPos) instanceof RadarBlockEntity radar) {
            radar.setCallsign(callsign);
            return true;
        }
        for (BatteryBlockEntity battery : linkedBatteries(server, wiredRadars)) {
            if (battery.getBlockPos().equals(assetPos)) {
                battery.setCallsign(callsign);
                return true;
            }
        }
        for (CiwsBlockEntity ciws : linkedCiws(server, wiredRadars)) {
            if (ciws.getBlockPos().equals(assetPos)) {
                ciws.setCallsign(callsign);
                return true;
            }
        }
        for (LaserTurretBlockEntity laser : linkedLasers(server, wiredRadars)) {
            if (laser.getBlockPos().equals(assetPos)) {
                laser.setCallsign(callsign);
                return true;
            }
        }
        for (JammerBlockEntity jammer : linkedJammers(server, wiredRadars)) {
            if (jammer.getBlockPos().equals(assetPos)) {
                jammer.setCallsign(callsign);
                return true;
            }
        }
        return false;
    }

    static boolean cycleSiteMode(ServerLevel server, List<BlockPos> wiredRadars, BlockPos assetPos) {
        for (BatteryBlockEntity battery : linkedBatteries(server, wiredRadars)) {
            if (battery.getBlockPos().equals(assetPos)) {
                battery.setSiteMode(battery.siteMode().next());
                return true;
            }
        }
        for (CiwsBlockEntity ciws : linkedCiws(server, wiredRadars)) {
            if (ciws.getBlockPos().equals(assetPos)) {
                ciws.setSiteMode(ciws.siteMode().next());
                return true;
            }
        }
        for (LaserTurretBlockEntity laser : linkedLasers(server, wiredRadars)) {
            if (laser.getBlockPos().equals(assetPos)) {
                laser.setSiteMode(laser.siteMode().next());
                return true;
            }
        }
        for (JammerBlockEntity jammer : linkedJammers(server, wiredRadars)) {
            if (jammer.getBlockPos().equals(assetPos)) {
                jammer.setSiteMode(jammer.siteMode().next());
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static CiwsBlockEntity pickBestCiws(ServerLevel server, List<RadarBlockEntity> radars,
                                                List<CiwsBlockEntity> ciwsList, int trackId) {
        CiwsBlockEntity best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (CiwsBlockEntity ciws : ciwsList) {
            double d = ciws.manualEngagementScore(server, radars, trackId, false);
            if (d < bestDist) {
                bestDist = d;
                best = ciws;
            }
        }
        return best;
    }

    @Nullable
    private static LaserTurretBlockEntity pickBestLaser(ServerLevel server, List<RadarBlockEntity> radars,
                                                        List<LaserTurretBlockEntity> lasers, int trackId) {
        LaserTurretBlockEntity best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        for (LaserTurretBlockEntity laser : lasers) {
            double d = laser.manualEngagementScore(server, radars, trackId, false);
            if (d < bestDist) {
                bestDist = d;
                best = laser;
            }
        }
        return best;
    }

    @Nullable
    private static BatteryBlockEntity pickBestBattery(ServerLevel server, List<RadarBlockEntity> radars,
                                                      List<BatteryBlockEntity> batteries, int trackId) {
        BatteryBlockEntity best = null;
        LaunchGate.Outlook bestOutlook = LaunchGate.Outlook.FAILED;
        double bestScore = Double.POSITIVE_INFINITY;
        for (BatteryBlockEntity battery : batteries) {
            double t = battery.manualInterceptTime(server, radars, trackId, false);
            if (!Double.isFinite(t)) {
                continue;
            }
            double score = t + (battery.readyToEngage() ? 0.0 : 12.0);
            LaunchGate.Outlook outlook = battery.doors().outlook(server);
            int behind = outlook.compareTo(bestOutlook);
            if (behind < 0 || (behind == 0 && score < bestScore)) {
                bestOutlook = outlook;
                bestScore = score;
                best = battery;
            }
        }
        return best;
    }

    /** Lower score = higher priority: closing speed / TTI first, with ballistic tracks weighted urgently. */
    static double threatUrgencyScore(ScopeBlip blip) {
        double dist = Math.hypot(blip.dx(), blip.dz());
        double closing = dist > 1.0 ? -(blip.dx() * blip.vx() + blip.dz() * blip.vz()) / dist : 0.0;
        double base = closing > 2.0 ? (dist / closing) : (1000.0 + dist);
        return blip.id() < 0 ? base * 0.75 : base;
    }
}
