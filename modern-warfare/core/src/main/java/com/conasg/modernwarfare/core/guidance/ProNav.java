package com.conasg.modernwarfare.core.guidance;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The interceptor's terminal homing. Implemented as continuously-recomputed lead pursuit: each step
 * it re-solves the {@link InterceptSolver} from its current position against the target's live
 * position/velocity and steers at the predicted intercept point, so it <i>leads</i> a moving target
 * rather than tail-chasing it. Re-solving every tick handles a maneuvering target. If no intercept
 * solution exists (the target is outrunning it) it falls back to pure pursuit — it'll trail the
 * target and miss, which is the correct outcome for an un-catchable threat.
 *
 * <p>This fills the spec's {@code ProNav} slot for our direction-based motion model; the airframe's
 * turn-rate limit (in the {@code MotionModel}) bounds how hard it can actually pull lead.
 */
public final class ProNav implements GuidancePhase {

    @Override
    public GuidanceCommand guide(MissileState state, FlightContext ctx, double phaseTime) {
        Vec3 pos = state.position();
        Vec3 targetPos = ctx.target().position();
        Vec3 targetVel = ctx.target().velocity();

        // Assume the interceptor will reach (and fly at) its terminal speed for the lead estimate;
        // re-solving each tick corrects as it actually accelerates and the geometry changes. The
        // target's acceleration (gravity, for a coasting ballistic arc) rides into the solve.
        double speed = ctx.config().terminalSpeed();
        Vec3 aimPoint = InterceptSolver.solve(pos, speed, targetPos, targetVel, ctx.target().acceleration())
                .map(InterceptSolver.Solution::point)
                .orElse(targetPos); // no solution -> pure pursuit at the target itself

        Vec3 desired = aimPoint.sub(pos).normalize();
        if (desired.equals(Vec3.ZERO)) {
            desired = state.forward();
        }
        if (desired.equals(Vec3.ZERO)) {
            desired = Vec3.UP;
        }
        return GuidanceCommand.full(desired);
    }

    @Override
    public boolean isComplete(MissileState state, FlightContext ctx, double phaseTime) {
        return false; // terminal homing — ends on intercept (proximity) or expiry
    }

    @Override
    public String name() {
        return "ProNav";
    }
}
