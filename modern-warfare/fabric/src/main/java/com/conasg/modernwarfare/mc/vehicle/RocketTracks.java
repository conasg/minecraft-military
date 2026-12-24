package com.conasg.modernwarfare.mc.vehicle;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Which vehicle fired each rocket now in the air, so that its crew's map can show where it came down. The real
 * LARS-2 had a radar lorry for this. Forgotten when the game closes.
 */
public final class RocketTracks {

    private static final int MOST = 1024;
    private static final Map<Integer, UUID> FIRED_BY = new LinkedHashMap<>();

    private RocketTracks() {
    }

    static void follow(int missionId, VehicleEntity vehicle) {
        FIRED_BY.put(missionId, vehicle.getUUID());
        if (FIRED_BY.size() > MOST) {
            FIRED_BY.remove(FIRED_BY.keySet().iterator().next());
        }
    }

    /**
     * A flight has ended.
     *
     * @return whether a vehicle fired it, and so there is nobody else to tell
     */
    public static boolean landed(ServerLevel level, int missionId, BlockPos at) {
        UUID by = FIRED_BY.remove(missionId);
        if (by == null) {
            return false;
        }
        VehicleLauncher launcher = level.getEntity(by) instanceof VehicleEntity vehicle ? vehicle.launcher() : null;
        if (launcher != null) {
            launcher.landed(at);
        }
        return true;
    }

    static void register() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> FIRED_BY.clear());
    }
}
