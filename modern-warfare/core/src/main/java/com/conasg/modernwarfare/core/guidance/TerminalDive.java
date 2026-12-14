package com.conasg.modernwarfare.core.guidance;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The terminal dive: pure pursuit straight at the target point in 3D, full throttle. The
 * motion model's turn-rate limit means the nose arcs onto the target rather than snapping,
 * and gravity sharpens the dive. This is the last phase — it never "completes"; the flight
 * ends when the {@code FlightController}'s swept proximity test registers the hit (or it
 * strikes the ground / runs out of time).
 *
 * <p>Deliberately <i>not</i> proportional navigation — that arrives later for moving targets
 * (interception). For a fixed ground point, pursuit is correct and simplest.
 */
public final class TerminalDive implements GuidancePhase {

    @Override
    public GuidanceCommand guide(MissileState state, FlightContext ctx, double phaseTime) {
        Vec3 toTarget = ctx.targetPos().sub(state.position());
        Vec3 desired = toTarget.equals(Vec3.ZERO) ? state.forward() : toTarget.normalize();
        if (desired.equals(Vec3.ZERO)) {
            desired = Vec3.UP;
        }
        return GuidanceCommand.full(desired);
    }

    @Override
    public boolean isComplete(MissileState state, FlightContext ctx, double phaseTime) {
        return false; // terminal phase: ends only on impact/expiry
    }

    @Override
    public String name() {
        return "TerminalDive";
    }
}
