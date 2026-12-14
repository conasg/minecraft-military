package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.mc.RadarBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Owns the loaded-radar registry and world-scoped radar lookup operations. */
public final class ActiveRadars {

    private static final Set<RadarBlockEntity> RADARS = new HashSet<>();

    private ActiveRadars() {
    }

    public static void add(RadarBlockEntity radar) {
        RADARS.add(radar);
    }

    public static void remove(RadarBlockEntity radar) {
        RADARS.remove(radar);
    }

    public static List<RadarBlockEntity> allIn(ServerLevel level) {
        List<RadarBlockEntity> out = new ArrayList<>();
        for (RadarBlockEntity radar : RADARS) {
            if (!radar.isRemoved() && radar.getLevel() == level) {
                out.add(radar);
            }
        }
        return out;
    }

    public static Optional<RadarBlockEntity> nearest(ServerLevel level, Vec3 position) {
        RadarBlockEntity nearest = null;
        double bestDistance = Double.MAX_VALUE;
        for (RadarBlockEntity radar : RADARS) {
            if (radar.isRemoved() || radar.getLevel() != level) {
                continue;
            }
            double distance = Vec3.atCenterOf(radar.getBlockPos()).distanceToSqr(position);
            if (distance < bestDistance) {
                bestDistance = distance;
                nearest = radar;
            }
        }
        return Optional.ofNullable(nearest);
    }
}
