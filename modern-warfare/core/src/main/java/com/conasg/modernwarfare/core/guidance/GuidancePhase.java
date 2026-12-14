package com.conasg.modernwarfare.core.guidance;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileState;

/**
 * A strategy the flight controller runs and swaps between. A missile's flight is an
 * ordered list of these (e.g. Acquisition → TerrainFollowingCruise → TerminalPopUp →
 * TerminalDive), each with an explicit transition condition. Later additions —
 * {@code BallisticLoft}, {@code ProNav} — are the same interface.
 *
 * <p>Implementations are stateless: they map (state, world) → intent, and report when
 * their job is done. The controller owns sequencing and timing.
 */
public interface GuidancePhase {

    /** The command to fly this step. */
    GuidanceCommand guide(MissileState state, FlightContext ctx, double phaseTime);

    /** Whether this phase's exit condition is met and the next phase should take over. */
    boolean isComplete(MissileState state, FlightContext ctx, double phaseTime);

    String name();
}
