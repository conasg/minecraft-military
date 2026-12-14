package com.conasg.modernwarfare.core.guidance;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The modest pop-up that precedes the dive: climb toward the target to gain a perch, so the
 * following dive comes down steeply onto the impact point rather than skimming in flat.
 * Hands off to the dive once it has gained enough height over the target, or once it's close
 * enough that further climbing would overshoot.
 */
public final class TerminalPopUp implements GuidancePhase {

    @Override
    public GuidanceCommand guide(MissileState state, FlightContext ctx, double phaseTime) {
        MissileConfig config = ctx.config();
        Vec3 pos = state.position();
        Vec3 heading = Aim.horizontalHeading(ctx, state);
        // Climb to a dive perch above the target — but never below the clearance over the highest
        // terrain on the run-in, so a hill masking the target is overflown, then dived onto from above.
        double perchAlt = ctx.targetPos().y() + config.popUpHeight();
        double clearanceAlt = Aim.maxGroundAhead(ctx, pos, heading, config.lookAhead()) + config.cruiseClearance();
        double desiredAlt = Math.max(perchAlt, clearanceAlt);
        double climb = Aim.climbAngleTo(pos.y(), desiredAlt, config.lookAhead(),
                config.maxClimbAngleRad(), config.maxDescentAngleRad());
        Vec3 desired = Aim.directionWithClimb(heading, climb);
        return GuidanceCommand.full(desired);
    }

    @Override
    public boolean isComplete(MissileState state, FlightContext ctx, double phaseTime) {
        // Commit to the dive only once close enough that the steep straight-line path to the target
        // clears any intervening terrain (we approached high on purpose).
        return ctx.horizontalRangeTo(state.position()) <= ctx.config().commitRange();
    }

    @Override
    public String name() {
        return "TerminalPopUp";
    }
}
