package com.conasg.modernwarfare.core.guidance;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Low-altitude terrain following. Samples the ground height a look-ahead distance ahead
 * (a cheap heightmap read, not a raycast), targets that height plus a clearance, and turns
 * the altitude error into a climb angle clamped both ways — so it crests ridges smoothly
 * and can't nose-dive into a narrow gully. The motion model's g-limit then smooths the
 * commanded angle into an arc rather than a spike.
 *
 * <p>Exits to the terminal phase once within {@code terminalRange} (horizontal) of the target.
 */
public final class TerrainFollowingCruise implements GuidancePhase {

    /** Nominal integration substep (80 Hz = 4 substeps per 20 Hz Minecraft tick). */
    private static final double NOMINAL_SUBSTEP_DT = 1.0 / 80.0;
    /** Silky cruise pitch-rate caps (rad/s): smooth swoop up, lazier glide down. */
    private static final double CRUISE_MAX_CLIMB_RATE = Math.toRadians(22.0);
    private static final double CRUISE_MAX_DESCENT_RATE = Math.toRadians(14.0);
    /** Smooth tanh feathering band (rad) so pitch transitions ease to zero at crests and troughs. */
    private static final double PITCH_FEATHER_BAND = Math.toRadians(6.0);
    /** Clearance fraction below which full emergency pull-up authority engages over sudden sheer cliffs. */
    private static final double EMERGENCY_CLEARANCE_FRACTION = 0.50;

    @Override
    public GuidanceCommand guide(MissileState state, FlightContext ctx, double phaseTime) {
        MissileConfig config = ctx.config();
        Vec3 pos = state.position();
        Vec3 heading = Aim.horizontalHeading(ctx, state);

        // Smooth parabolic "ski-toe" envelope fuses spikes & hilltops into one sweeping arc.
        double desiredAlt = Aim.maxGroundAhead(ctx, pos, heading, config.lookAhead()) + config.cruiseClearance();
        double targetClimb = Aim.climbAngleTo(pos.y(), desiredAlt, config.lookAhead(),
                config.maxClimbAngleRad(), config.maxDescentAngleRad());

        double currentPitch = state.flightPathAngle();
        double coreGround = Aim.coreGroundFloor(ctx, pos.x(), pos.z(), heading, config.lookAhead());
        boolean tightClearance = (pos.y() - coreGround) < config.cruiseClearance() * EMERGENCY_CLEARANCE_FRACTION;

        double commandPitch;
        if (tightClearance && targetClimb > currentPitch) {
            // Sudden vertical cliff or low terrain floor: allow full responsive pull-up authority.
            commandPitch = targetClimb;
        } else {
            // Stateless smooth S-curve pitch shaping around currentPitch: avoids high-G bang-bang
            // snapping in ScriptedMotionModel while staying 100% deterministic across save/reload.
            double error = targetClimb - currentPitch;
            double rateLimit = error >= 0.0 ? CRUISE_MAX_CLIMB_RATE : CRUISE_MAX_DESCENT_RATE;
            double smoothDelta = rateLimit * NOMINAL_SUBSTEP_DT * Math.tanh(error / PITCH_FEATHER_BAND);
            // Compensate one substep of gravity droop so level cruise holds exact pitch with zero sag.
            double gravityTrim = (config.gravity() * NOMINAL_SUBSTEP_DT) / Math.max(12.0, state.speed());
            commandPitch = Vec3.clamp(currentPitch + smoothDelta + gravityTrim,
                    -config.maxDescentAngleRad(), config.maxClimbAngleRad());
        }

        Vec3 desired = Aim.directionWithClimb(heading, commandPitch);
        return GuidanceCommand.full(desired);
    }

    @Override
    public boolean isComplete(MissileState state, FlightContext ctx, double phaseTime) {
        return ctx.horizontalRangeTo(state.position()) <= ctx.config().terminalRange();
    }

    @Override
    public String name() {
        return "TerrainFollowingCruise";
    }
}
