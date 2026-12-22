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

    /** A coasting rocket will average about this share of its present speed over the rest of the way. */
    private static final double COASTING_AVERAGE = 0.9;
    private static final double LOFT_FROM = 60.0;
    private static final double LOFT_PER_BLOCK = 0.16;
    private static final double MAX_LOFT = 36.0;
    private static final double GROUND_CARE_FROM = 30.0;
    private static final double GROUND_LOOK_AHEAD = 40.0;
    private static final double GROUND_CLEARANCE = 7.0;
    private static final double PULL_UP_SINE = 0.45;

    private Vec3 believed; // null => has not looked yet
    private double believedAt;

    @Override
    public GuidanceCommand guide(MissileState state, FlightContext ctx, double phaseTime) {
        Vec3 pos = state.position();
        Vec3 targetPos = ctx.target().position();
        Vec3 targetVel = believedVelocity(ctx.target().velocity(), ctx.config().seekerLag(), phaseTime);

        // Assume the interceptor will reach (and fly at) its terminal speed for the lead estimate;
        // re-solving each tick corrects as it actually accelerates and the geometry changes. The
        // target's acceleration (gravity, for a coasting ballistic arc) rides into the solve.
        double speed = phaseTime <= ctx.config().burnTime() ? ctx.config().terminalSpeed()
                : Math.max(1.0, state.speed() * COASTING_AVERAGE);
        Vec3 aimPoint = InterceptSolver.solve(pos, speed, targetPos, targetVel, ctx.target().acceleration())
                .map(InterceptSolver.Solution::point)
                .orElse(targetPos); // no solution -> pure pursuit at the target itself

        // Climb above the straight line while the threat is far off, then come down onto it. The climb
        // melts away with distance, so it costs nothing at the end.
        double distance = aimPoint.distance(pos);
        double loft = Vec3.clamp((distance - LOFT_FROM) * LOFT_PER_BLOCK, 0.0, MAX_LOFT);
        Vec3 desired = aimPoint.add(0.0, loft, 0.0).sub(pos).normalize();
        if (desired.equals(Vec3.ZERO)) {
            desired = state.forward();
        }
        if (desired.equals(Vec3.ZERO)) {
            desired = Vec3.UP;
        }
        return GuidanceCommand.full(clearOfTerrain(state, ctx, desired, distance));
    }

    /** The seeker follows a turning target with a delay, so a well-timed turn throws its lead off. */
    private Vec3 believedVelocity(Vec3 actual, double lag, double now) {
        Vec3 before = believed;
        double dt = now - believedAt;
        believed = lag <= 0.0 || before == null || dt < 0.0 ? actual
                : before.add(actual.sub(before).scale(1.0 - Math.exp(-dt / lag)));
        believedAt = now;
        return believed;
    }

    /** Never fly into a hill or a roof on the way: pull up if the ground ahead is close. */
    private static Vec3 clearOfTerrain(MissileState state, FlightContext ctx, Vec3 desired, double distance) {
        if (distance < GROUND_CARE_FROM || desired.y() > PULL_UP_SINE) {
            return desired;
        }
        Vec3 heading = desired.horizontalUnit();
        double ground = Aim.maxGroundAhead(ctx, state.position(), heading, GROUND_LOOK_AHEAD);
        if (state.position().y() - ground >= GROUND_CLEARANCE) {
            return desired;
        }
        return heading.scale(Math.sqrt(1.0 - PULL_UP_SINE * PULL_UP_SINE)).add(0.0, PULL_UP_SINE, 0.0);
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
