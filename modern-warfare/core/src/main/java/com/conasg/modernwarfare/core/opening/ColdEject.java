package com.conasg.modernwarfare.core.opening;

import com.conasg.modernwarfare.core.FlightContext;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Cold-eject (VLS) opening: the missile is thrown clear of the tube by an eject impulse
 * with the motor <b>off</b>, coasts briefly while tipping over toward the target azimuth,
 * then ignites after a short delay, at a clearance height, or as the climb runs out of
 * speed, whichever comes first. Modelled after the ICBM-Classic cruise-launch sequence (design note D3),
 * reimplemented as pure logic.
 *
 * <p>The eject impulse itself (initial upward velocity) is applied by whoever builds the
 * launch state; this phase only steers the coast and signals ignition.
 */
public final class ColdEject implements OpeningPhase {

    /** Light the motor once the climb has slowed to this (blocks/s): the missile hangs, then goes. */
    public static final double IGNITION_CLIMB_SPEED = 3.0;

    /** Climb angle the nose tips toward as it leans over to the target during the coast. */
    private static final double TIP_TARGET_CLIMB = Math.toRadians(55);

    @Override
    public GuidanceCommand update(MissileState state, FlightContext ctx, double phaseTime) {
        MissileConfig config = ctx.config();
        double frac = Vec3.clamp(phaseTime / Math.max(1e-6, config.tipOverTime()), 0.0, 1.0);

        Vec3 horiz = ctx.horizontalBearingTo(state.position());
        Vec3 leanTarget = horiz.equals(Vec3.ZERO)
                ? Vec3.UP
                : new Vec3(horiz.x() * Math.cos(TIP_TARGET_CLIMB),
                           Math.sin(TIP_TARGET_CLIMB),
                           horiz.z() * Math.cos(TIP_TARGET_CLIMB)).normalize();

        // Tip from straight up toward the leaning-at-target direction over tipOverTime.
        Vec3 desired = Vec3.UP.lerp(leanTarget, frac).normalize();
        if (desired.equals(Vec3.ZERO)) {
            desired = Vec3.UP;
        }
        return GuidanceCommand.coast(desired); // motor off during eject/coast
    }

    @Override
    public boolean ignitionReady(MissileState state, FlightContext ctx, double phaseTime, double launchY) {
        MissileConfig config = ctx.config();
        boolean coasted = phaseTime >= config.ignitionDelay();
        boolean cleared = (state.position().y() - launchY) >= config.clearanceHeight();
        boolean slowed = state.velocity().y() <= IGNITION_CLIMB_SPEED;
        return coasted || cleared || slowed;
    }

    @Override
    public String name() {
        return "ColdEject";
    }
}
