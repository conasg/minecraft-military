package com.conasg.modernwarfare.mc.mortar;

import com.conasg.modernwarfare.core.mortar.Spotter;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.conasg.modernwarfare.mc.radar.KnownLandSight;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Who of a team can tell where a round came down: with their own eyes, through a drone, or on a screen that shows a camera. */
final class Spotters {

    private Spotters() {
    }

    static boolean saw(ServerLevel level, String team, Vec3 hit) {
        var at = Conv.core(hit);
        KnownLandSight sight = new KnownLandSight(level);
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || !TeamManager.teamIdOf(player).equals(team)) {
                continue;
            }
            DroneEntity drone = FpvSessions.isPiloting(player) ? FpvSessions.sessionDrone(player) : null;
            Vec3 eye = drone == null ? player.getEyePosition() : drone.getEyePosition();
            // A pilot can look any way from the drone, and the server hears of it only now and then
            Vec3 look = drone == null ? player.getLookAngle() : hit.subtract(eye).normalize();
            if (Spotter.sees(Conv.core(eye), Conv.core(look), at, sight)
                    || FeedSessions.shows(player, view -> Spotter.sees(view.pos(), view.forward(), at, sight))) {
                return true;
            }
        }
        return false;
    }
}
