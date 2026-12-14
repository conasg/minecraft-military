package com.conasg.modernwarfare.core.opening;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileState;

/**
 * Gets the missile clear of its launcher and delivers it to ignition, then hands off.
 * Everything downstream of ignition is shared guidance — the opening phase exists only
 * to model the launch-specific transient (cold eject from a tube, air-drop from a pylon,
 * rail, …).
 *
 * <p>Implementations are stateless; the {@code FlightController} owns the timing.
 */
public interface OpeningPhase {

    /** Guidance command to apply during the opening transient (typically motor-off coast). */
    GuidanceCommand update(MissileState state, FlightContext ctx, double phaseTime);

    /**
     * Whether the motor should ignite now and control should pass to the guidance phases.
     *
     * @param launchY the y the missile was launched from (for clearance checks)
     */
    boolean ignitionReady(MissileState state, FlightContext ctx, double phaseTime, double launchY);

    String name();
}
