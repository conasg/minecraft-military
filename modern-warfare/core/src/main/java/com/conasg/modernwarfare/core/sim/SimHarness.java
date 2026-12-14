package com.conasg.modernwarfare.core.sim;

import com.conasg.modernwarfare.core.flight.FlightController;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Drives a {@link FlightController} to completion and reports the outcome. This is the
 * primary development harness for flight logic: set up a scenario, step the integrator,
 * assert on the {@link SimResult}.
 */
public final class SimHarness {

    /**
     * Default substep size: 4 substeps per 20-Hz game tick (1/80 s). Small enough that the
     * scripted integrator is stable and the swept hit test never tunnels.
     */
    public static final double DEFAULT_DT = 1.0 / 80.0;

    private SimHarness() {
    }

    public static SimResult run(FlightController fc) {
        return run(fc, DEFAULT_DT);
    }

    public static SimResult run(FlightController fc, double dt) {
        return runFor(fc, dt, fc.config().maxFlightTime());
    }

    /**
     * Run until the flight terminates or {@code maxSimTime} seconds elapse, whichever comes
     * first. If the time limit is reached the {@link SimResult#status()} is still
     * {@code FLYING}. Useful for probing a transient window (e.g. "did acquisition crash in
     * the first few seconds?") without flying the whole mission.
     */
    public static SimResult runFor(FlightController fc, double dt, double maxSimTime) {
        int maxSteps = (int) Math.ceil(maxSimTime / dt) + 16;
        int steps = 0;
        while (!fc.status().isTerminal() && fc.totalTime() < maxSimTime && steps < maxSteps) {
            fc.step(dt);
            steps++;
        }
        Vec3 impact = fc.impactPoint() != null ? fc.impactPoint() : fc.state().position();
        double miss = impact.distance(fc.target());
        return new SimResult(fc.status(), impact, miss, fc.totalTime(), fc.maxAltitude(), steps,
                fc.currentPhaseName(), fc.impactReport());
    }
}
