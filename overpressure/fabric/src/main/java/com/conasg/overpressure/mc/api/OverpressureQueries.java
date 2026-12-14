package com.conasg.overpressure.mc.api;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import net.minecraft.server.level.ServerLevel;

/**
 * Read-only battlefield queries exposed by Overpressure for downstream mods (Ordnance lasers,
 * optical targeting pods, drones, AI vision).
 */
public final class OverpressureQueries {

    private OverpressureQueries() {}

    /**
     * Returns {@code true} if the line of sight between {@code from} and {@code to} passes through
     * dense active tactical smoke or gas thick enough to break visual/optical lock.
     */
    public static boolean isSmokeOccluded(ServerLevel level, Vec3 from, Vec3 to) {
        return OverpressureEngine.isSmokeOccluded(level, from, to);
    }

    /** Convenience overload accepting Minecraft {@link net.minecraft.world.phys.Vec3}. */
    public static boolean isSmokeOccluded(
            ServerLevel level,
            net.minecraft.world.phys.Vec3 from,
            net.minecraft.world.phys.Vec3 to) {
        return isSmokeOccluded(level, new Vec3(from.x, from.y, from.z), new Vec3(to.x, to.y, to.z));
    }
}
