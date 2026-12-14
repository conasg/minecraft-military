package com.conasg.modernwarfare.core.guidance;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

/** Small shared helpers for turning a heading + climb angle into a desired direction. */
final class Aim {

    private Aim() {
    }

    /**
     * A unit direction with the given horizontal heading and climb angle (radians,
     * positive = up). {@code horizUnit} must be a unit vector in the x/z plane (or zero,
     * in which case the result is straight up/down).
     */
    static Vec3 directionWithClimb(Vec3 horizUnit, double climbRad) {
        double c = Math.cos(climbRad);
        double s = Math.sin(climbRad);
        if (horizUnit.equals(Vec3.ZERO)) {
            return s >= 0 ? Vec3.UP : new Vec3(0, -1, 0);
        }
        return new Vec3(horizUnit.x() * c, s, horizUnit.z() * c).normalize();
    }

    /** Dense longitudinal sampling spacing (blocks) so narrow spikes/trees never alias in or out. */
    private static final double SAMPLE_STEP_BLOCKS = 2.0;
    /** Full-clearance safety crest ahead of the missile (fraction of lookAhead). */
    private static final double CORE_LEAD_FRACTION = 0.40;
    /** Extended leading preview horizon for parabolic pre-climb (fraction of lookAhead). */
    private static final double MAX_LEAD_FRACTION = 3.50;
    /** Trailing glide-out horizon behind the missile (fraction of lookAhead). */
    private static final double MAX_TRAIL_FRACTION = 2.60;
    /**
     * Parabolic curvature radii (in multiples of lookAhead) for the aerospace TFR "ski-toe" upper
     * envelope {@code h(d) - u^2 / (2 * R)}. Larger R = broader, gentler, more sinusoidal swoops.
     */
    private static final double LEAD_CURVATURE_MULT = 5.0;
    private static final double TRAIL_CURVATURE_MULT = 8.0;
    /** Half-width of the 3-point spatial filter that rounds concave climb/descent feet into smooth S-curves. */
    private static final double SMOOTH_SPAN_FRACTION = 0.45;
    /** Climb and descent horizons (multiples of lookAhead) for slick, sweeping vertical transitions. */
    private static final double CLIMB_HORIZON_MULT = 1.25;
    private static final double DESCENT_HORIZON_MULT = 2.15;

    /**
     * Smooth parabolic ("ski-toe") terrain-clearance envelope along {@code heading}.
     *
     * <p>Models an aerospace terrain-following radar profile: drags a wide asymmetric parabola
     * ({@code h(d) - u^2 / (2R)}) over terrain from {@code -2.2 * lookAhead} behind to
     * {@code +2.6 * lookAhead} ahead, then rounds concave valley/foot transitions with a spatial
     * smoothing pass while clamping above the immediate core clearance floor. A cluster of coastal
     * spikes leading into a hilltop merges into one continuous, slick swoop up and lazy glide down.
     */
    static double maxGroundAhead(FlightContext ctx, Vec3 pos, Vec3 heading, double lookAhead) {
        double span = lookAhead * SMOOTH_SPAN_FRACTION;
        double eBack = parabolicEnvelopeAt(ctx, pos.x() - heading.x() * span, pos.z() - heading.z() * span,
                heading, lookAhead);
        double eMid = parabolicEnvelopeAt(ctx, pos.x(), pos.z(), heading, lookAhead);
        double eFwd = parabolicEnvelopeAt(ctx, pos.x() + heading.x() * span, pos.z() + heading.z() * span,
                heading, lookAhead);

        // Weighted spatial average rounds concave climb-in / level-out feet into a C1 S-curve;
        // taking max with the immediate core floor guarantees peaks and spikes are never clipped.
        double smoothed = 0.25 * eBack + 0.50 * eMid + 0.25 * eFwd;
        double coreFloor = coreGroundFloor(ctx, pos.x(), pos.z(), heading, lookAhead);
        return Math.max(coreFloor, smoothed);
    }

    private static double parabolicEnvelopeAt(FlightContext ctx, double cx, double cz,
                                              Vec3 heading, double lookAhead) {
        double coreLead = lookAhead * CORE_LEAD_FRACTION;
        double maxLead = lookAhead * MAX_LEAD_FRACTION;
        double maxTrail = lookAhead * MAX_TRAIL_FRACTION;
        double invTwoRLead = 1.0 / (2.0 * Math.max(1.0, lookAhead * LEAD_CURVATURE_MULT));
        double invTwoRTrail = 1.0 / (2.0 * Math.max(1.0, lookAhead * TRAIL_CURVATURE_MULT));
        double step = Math.min(SAMPLE_STEP_BLOCKS, Math.max(0.75, lookAhead / 16.0));

        double envelope = ctx.terrain().groundHeight(cx, cz);
        for (double d = step; d <= maxLead + 1e-6; d += step) {
            double h = ctx.terrain().groundHeight(cx + heading.x() * d, cz + heading.z() * d);
            double drop = 0.0;
            if (d > coreLead) {
                double u = d - coreLead;
                drop = u * u * invTwoRLead;
            }
            envelope = Math.max(envelope, h - drop);
        }
        for (double d = step; d <= maxTrail + 1e-6; d += step) {
            double h = ctx.terrain().groundHeight(cx - heading.x() * d, cz - heading.z() * d);
            double drop = d * d * invTwoRTrail;
            envelope = Math.max(envelope, h - drop);
        }
        return envelope;
    }

    /** Hard minimum ground height across the immediate safety core directly beneath and just ahead. */
    static double coreGroundFloor(FlightContext ctx, double cx, double cz,
                                  Vec3 heading, double lookAhead) {
        double coreLead = lookAhead * CORE_LEAD_FRACTION;
        double step = Math.min(SAMPLE_STEP_BLOCKS, Math.max(0.75, lookAhead / 16.0));
        double max = ctx.terrain().groundHeight(cx, cz);
        for (double d = step; d <= coreLead + 1e-6; d += step) {
            max = Math.max(max, ctx.terrain().groundHeight(cx + heading.x() * d, cz + heading.z() * d));
        }
        return max;
    }

    /** Climb angle (radians, clamped) to reach {@code targetAlt}; swoops up cleanly and glides down gently. */
    static double climbAngleTo(double currentY, double targetAlt, double lookAhead,
                               double maxClimbRad, double maxDescentRad) {
        double error = targetAlt - currentY;
        double horizon = error >= 0.0 ? lookAhead * CLIMB_HORIZON_MULT : lookAhead * DESCENT_HORIZON_MULT;
        double climb = Math.atan2(error, horizon);
        return Vec3.clamp(climb, -maxDescentRad, maxClimbRad);
    }

    /**
     * Best available horizontal heading: toward the target if we have horizontal
     * separation, else along current horizontal velocity, else an arbitrary fixed axis.
     */
    static Vec3 horizontalHeading(FlightContext ctx, MissileState state) {
        Vec3 toTarget = ctx.horizontalBearingTo(state.position());
        if (!toTarget.equals(Vec3.ZERO)) {
            return toTarget;
        }
        Vec3 alongVel = state.velocity().horizontalUnit();
        if (!alongVel.equals(Vec3.ZERO)) {
            return alongVel;
        }
        return new Vec3(1, 0, 0);
    }
}
