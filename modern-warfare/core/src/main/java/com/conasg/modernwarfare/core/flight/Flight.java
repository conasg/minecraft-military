package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.warhead.ImpactReport;

/**
 * A missile brain as the integration layer sees it: something that advances by substeps and
 * eventually reports a terminal outcome. {@link FlightController} (the guided cruise/interceptor
 * state machine) and {@code ballistic.BallisticMissile} (the unguided boost–coast arc) both
 * implement it, so one entity can fly either.
 */
public interface Flight {

    /** Advance one integration substep of duration {@code dt} seconds. No-op once terminal. */
    void step(double dt);

    MissileState state();

    FlightStatus status();

    /** Where the flight ended, or {@code null} while still flying. */
    Vec3 impactPoint();

    /** The effect requested at impact, or {@code null} if the missile didn't strike a surface. */
    ImpactReport impactReport();

    /** Whether the motor is lit, for flame, smoke and sound. */
    default boolean motorBurning() {
        return true;
    }

    double totalTime();

    double maxAltitude();

    String currentPhaseName();
}
