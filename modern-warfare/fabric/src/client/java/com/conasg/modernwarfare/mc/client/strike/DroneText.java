package com.conasg.modernwarfare.mc.client.strike;

import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.strike.StrikePayloads;

import java.util.Locale;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.AMBER;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.CYAN;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.GREEN;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.RED;

/** How a combat drone is doing, in a word or two. */
final class DroneText {

    static final VehicleSpec SPEC = Vehicles.TB2;
    static final int LIVE = 0xFFE8EEE8;

    private DroneText() {
    }

    static String status(StrikePayloads.Drone drone) {
        if (drone.signal() == 0) {
            return "NO SIGNAL";
        }
        return switch (drone.phase()) {
            case PARKED -> !drone.ready() ? "DAMAGED" : drone.litres() <= 0 ? "NO FUEL" : "READY";
            case FLOWN -> drone.flying() ? "IN FLIGHT" : "ON RUNWAY";
            case HOLDING -> "CIRCLING";
            case RETURNING -> drone.low() ? "LOW FUEL, RETURNING" : "RETURNING";
        };
    }

    static int colour(StrikePayloads.Drone drone) {
        boolean waits = drone.signal() == 0 || (drone.phase() == com.conasg.modernwarfare.core.strike.StrikePilot.Phase.PARKED && (!drone.ready() || drone.litres() <= 0));
        return waits ? AMBER : drone.low() && drone.isAway() ? RED : drone.pilot().isEmpty() ? GREEN : CYAN;
    }

    static String fuel(StrikePayloads.Drone drone) {
        return String.format(Locale.ROOT, "%.0f / %.0f L", drone.litres(), SPEC.fuel().litres());
    }

    static String height(StrikePayloads.Drone drone) {
        return drone.above() < 0 ? "Y " + Math.round(drone.at().y) : Math.max(0, Math.round(drone.above())) + " m";
    }

    /** In two short lines, and whether it is good news. */
    static String[] answer(String what) {
        return switch (what) {
            case "dropped" -> new String[] {"BOMB RELEASED", "KEEP CAMERA ON TARGET", "good"};
            case "marked" -> new String[] {"MARKED", "SHARED WITH TEAM", "good"};
            case "returning" -> new String[] {"RETURNING", "CIRCLES THE RUNWAY", "good"};
            case "nothing_there" -> new String[] {"NOTHING THERE", "AIM AT THE GROUND", "bad"};
            case "no_target" -> new String[] {"NO TARGET", "CLICK ONE IN THE CAMERA", "bad"};
            case "out_of_reach" -> new String[] {"OUT OF REACH", "FLY CLOSER OR HIGHER", "bad"};
            case "no_bombs" -> new String[] {"NO BOMBS", "LOAD THEM ON THE GROUND", "bad"};
            case "on_ground" -> new String[] {"ON THE GROUND", "TAKE OFF FIRST", "bad"};
            case "no_fuel" -> new String[] {"NO FUEL", "REFUEL WITH A JERRYCAN", "bad"};
            case "broken" -> new String[] {"DRONE DAMAGED", "REPAIR WITH A WRENCH", "bad"};
            case "too_many" -> new String[] {"FLIGHT LIMIT REACHED", "LAND ANOTHER DRONE", "bad"};
            case "in_use" -> new String[] {"IN USE", "BY ANOTHER OPERATOR", "bad"};
            default -> new String[] {"NO LINK", "DRONE OUT OF CONTACT", "bad"};
        };
    }
}
