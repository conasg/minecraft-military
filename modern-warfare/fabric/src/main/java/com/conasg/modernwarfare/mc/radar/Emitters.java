package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.core.sensing.Emission;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.vehicle.AirSensors;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Every radar that is switched on, on the ground or on a vehicle, for whoever listens. */
public final class Emitters {

    private Emitters() {
    }

    /**
     * One radar that is on. Either a block or a vehicle.
     *
     * @param code whose it is, if it is a block
     */
    public record Emitter(long id, Emission emission, @Nullable BlockPos block, @Nullable VehicleEntity vehicle, String code) {

        public boolean isFriendlyTo(String team) {
            return !team.isEmpty() && (vehicle != null ? team.equals(AirSensors.teamOf(vehicle)) || Iff.isFriendly(team, vehicle) : team.equals(code));
        }
    }

    /** Places and entities must not share a number. */
    public static long idOf(BlockPos radar) {
        return radar.asLong() | Long.MIN_VALUE;
    }

    /** What can be heard from a place, with the land in between in the way. */
    public static List<Emitter> heardFrom(ServerLevel level, com.conasg.modernwarfare.core.math.Vec3 ear) {
        List<Emitter> out = new ArrayList<>();
        if (DimensionInterference.isScrambled(level)) {
            return out;
        }
        for (RadarBlockEntity radar : ActiveRadars.allIn(level)) {
            if (radar.isEmitting()) {
                out.add(new Emitter(idOf(radar.getBlockPos()), radar.emission(), radar.getBlockPos(), null, radar.iffCode()));
            }
        }
        out.addAll(RadarMemory.get(level).unloaded(level));
        for (AirSensors sensors : AirSensors.switchedOn(level)) {
            out.add(new Emitter(sensors.vehicle().getId(), sensors.emission(), null, sensors.vehicle(), ""));
        }
        KnownLandSight sight = new KnownLandSight(level);
        out.removeIf(one -> !one.emission.reaches(ear) || !sight.isClear(ear, one.emission.position()));
        return out;
    }
}
