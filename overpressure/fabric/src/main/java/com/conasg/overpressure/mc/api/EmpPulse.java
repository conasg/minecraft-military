package com.conasg.overpressure.mc.api;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.spec.BlastSpec;
import net.minecraft.server.level.ServerLevel;

/**
 * Electromagnetic Pulse (EMP) event dispatched when a nuclear or EMP detonation occurs.
 *
 * <p>Downstream mods (such as Ordnance for radars, CIWS, laser turrets, monitors, drones, and
 * cruise missiles) listen via {@link OverpressureEvents#EMP_PULSE} to disable, scramble, or
 * damage electronics within {@link #radiusBlocks}.
 */
public record EmpPulse(
        ServerLevel level,
        Vec3 origin,
        double radiusBlocks,
        double peakIntensity,
        int durationTicks,
        BlastSpec sourceSpec) {

    /**
     * Smoothly decaying EMP intensity in {@code [0..peakIntensity]} at world coordinates {@code (x, y, z)}.
     * Returns {@code 0.0} outside {@link #radiusBlocks}.
     */
    public double intensityAt(double x, double y, double z) {
        if (radiusBlocks <= 0.0) {
            return 0.0;
        }
        double dx = x - origin.x();
        double dy = y - origin.y();
        double dz = z - origin.z();
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist >= radiusBlocks) {
            return 0.0;
        }
        double norm = dist / radiusBlocks;
        return peakIntensity * (1.0 - norm * norm);
    }

    /** Suggested electronics-disable duration (ticks) scaled by local EMP intensity. */
    public int disableTicksAt(double x, double y, double z) {
        double i = intensityAt(x, y, z);
        if (i <= 0.05) {
            return 0;
        }
        return (int) Math.round(durationTicks * Math.min(1.0, i));
    }
}
