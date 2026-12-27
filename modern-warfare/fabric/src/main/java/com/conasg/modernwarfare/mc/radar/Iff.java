package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.TransponderItem;
import com.conasg.modernwarfare.mc.team.PlayerCommsAccess;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.survey.SurveyDrone;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Hardware-required IFF interrogation: tracks without an installed/equipped IFF transponder
 * (or on another team) read as unknown and remain engageable.
 */
public final class Iff {

    private Iff() {
    }

    public static boolean isFriendly(String installationCode, Entity e) {
        if (installationCode == null || installationCode.isEmpty()) {
            return false;
        }
        // Missiles squawk only if an IFF transponder was installed in the Assembly Bench.
        if (e instanceof CruiseMissileEntity missile) {
            return installationCode.equals(missile.iffCode());
        }
        // Drones squawk only if an IFF transponder was installed in the Assembly Bench.
        if (e instanceof DroneEntity drone) {
            return installationCode.equals(drone.iffCode());
        }
        // A player answers if they have an active IFF Transponder or Tactical Radio equipped.
        if (e instanceof Player player) {
            return answersPlayer(player, installationCode);
        }
        // A drone that flies itself answers for whoever sent it.
        SurveyDrone drone = e instanceof VehicleEntity vehicle ? vehicle.survey() : null;
        if (drone != null) {
            return installationCode.equals(drone.team());
        }
        // Vehicles/aircraft: friendly if a transponder-equipped friendly player crews it.
        for (Entity passenger : e.getIndirectPassengers()) {
            if (passenger instanceof Player player && answersPlayer(player, installationCode)) {
                return true;
            }
        }
        for (Player player : e.level().getEntitiesOfClass(Player.class, e.getBoundingBox().inflate(CREW_RADIUS))) {
            if (answersPlayer(player, installationCode)) {
                return true;
            }
        }
        return false;
    }

    /** How close a transponder-equipped player must be to a vehicle to count as its crew. */
    private static final double CREW_RADIUS = 6.0;

    private static boolean answersPlayer(Player player, String installationCode) {
        if (!PlayerCommsAccess.hasActiveTransponder(player)) {
            return false;
        }
        ItemStack comms = PlayerCommsAccess.activeCommsItem(player);
        if (comms.isEmpty()) {
            return false;
        }
        String playerTeam = TeamManager.teamIdOf(player);
        if (!playerTeam.isEmpty() && installationCode.equals(playerTeam)) {
            return true;
        }
        String legacyCode = TransponderItem.codeOf(comms);
        return !legacyCode.isEmpty() && installationCode.equals(legacyCode);
    }
}
