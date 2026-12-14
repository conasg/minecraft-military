package com.conasg.modernwarfare.core.sim;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.warhead.ImpactReport;

/**
 * The outcome of one simulated flight — the thing tests assert on. Because the whole core
 * is pure Java, thousands of these can be produced per second, so tuning happens against
 * distributions of outcomes rather than by eyeballing one launch in-game.
 *
 * @param status      how the flight ended
 * @param impactPoint where it ended (impact / crash / last position)
 * @param missDistance distance from {@code impactPoint} to the target (blocks)
 * @param flightTime  seconds of flight
 * @param maxAltitude highest y reached
 * @param steps       integration substeps executed
 * @param finalPhase  the phase active when the flight ended
 * @param impactReport the warhead effect requested at impact, or {@code null} if none
 */
public record SimResult(
        FlightStatus status,
        Vec3 impactPoint,
        double missDistance,
        double flightTime,
        double maxAltitude,
        int steps,
        String finalPhase,
        ImpactReport impactReport) {

    public boolean hit() {
        return status == FlightStatus.HIT;
    }

    public boolean crashed() {
        return status == FlightStatus.CRASHED;
    }

    @Override
    public String toString() {
        String warhead = impactReport != null ? " warhead=" + impactReport.type() : "";
        return String.format("%s miss=%.2f t=%.2fs maxAlt=%.1f phase=%s steps=%d%s",
                status, missDistance, flightTime, maxAltitude, finalPhase, steps, warhead);
    }
}
