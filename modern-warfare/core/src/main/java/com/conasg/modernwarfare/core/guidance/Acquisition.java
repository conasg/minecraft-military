package com.conasg.modernwarfare.core.guidance;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The universal acquisition phase: drive the missile from whatever attitude and speed it
 * was handed toward a flight condition — pointed at the target azimuth, near level, fast
 * enough to steer — <b>not</b> toward the impact point. It exits to cruise once inside that
 * envelope.
 *
 * <p>This is where bad launches fail honestly: it commands full throttle and a level,
 * target-ward heading, but the turn-rate limit means a slow missile pointed at the dirt
 * simply can't pull up in time. That crash is correct output, not a special case.
 */
public final class Acquisition implements GuidancePhase {

    @Override
    public GuidanceCommand guide(MissileState state, FlightContext ctx, double phaseTime) {
        // Full throttle to build speed; aim along the bearing to the target. Aim level to recover —
        // but never below a terrain-clearance floor, so a launch from over (or into) rising ground
        // climbs out instead of mowing the hilltop during the recovery. Don't *force* a descent here
        // (that's cruise's job); acquisition only ever levels or climbs.
        MissileConfig config = ctx.config();
        Vec3 heading = Aim.horizontalHeading(ctx, state);
        double clearanceAlt = Aim.maxGroundAhead(ctx, state.position(), heading, config.lookAhead())
                + config.cruiseClearance();
        double climb = state.position().y() < clearanceAlt
                ? Aim.climbAngleTo(state.position().y(), clearanceAlt, config.lookAhead(),
                        config.maxClimbAngleRad(), 0.0)
                : 0.0;
        Vec3 desired = Aim.directionWithClimb(heading, climb);
        return GuidanceCommand.full(desired);
    }

    @Override
    public boolean isComplete(MissileState state, FlightContext ctx, double phaseTime) {
        MissileConfig config = ctx.config();
        boolean fast = state.speed() >= config.acquisitionExitSpeed();
        boolean notDiving = state.flightPathAngle() >= -Math.toRadians(12);
        boolean headed = headingErrorOk(state, ctx);
        return fast && notDiving && headed;
    }

    private static boolean headingErrorOk(MissileState state, FlightContext ctx) {
        Vec3 bearing = ctx.horizontalBearingTo(state.position());
        if (bearing.equals(Vec3.ZERO)) {
            return true; // directly above/below the target: azimuth is irrelevant
        }
        Vec3 velHoriz = state.velocity().horizontalUnit();
        if (velHoriz.equals(Vec3.ZERO)) {
            return false; // no horizontal motion yet
        }
        double cos = Vec3.clamp(velHoriz.dot(bearing), -1.0, 1.0);
        return Math.acos(cos) <= Math.toRadians(30);
    }

    @Override
    public String name() {
        return "Acquisition";
    }
}
