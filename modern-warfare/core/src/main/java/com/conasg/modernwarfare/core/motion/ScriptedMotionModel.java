package com.conasg.modernwarfare.core.motion;

import com.conasg.modernwarfare.core.AeroLimits;
import com.conasg.modernwarfare.core.GuidanceCommand;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * v1 motion: scripted kinematics with physical limits applied. Each step:
 *
 * <ol>
 *   <li><b>Steer.</b> Rotate the velocity direction toward the commanded direction, but
 *       no faster than the airspeed-dependent turn-rate limit allows (the g-limit). At low
 *       speed this rotation is tiny, so a slow missile can barely point itself.</li>
 *   <li><b>Thrust vs drag.</b> Accelerate along the (new) body axis by throttle·thrust,
 *       minus quadratic drag. Speed therefore rises toward a terminal value and bleeds off
 *       when coasting.</li>
 *   <li><b>Gravity.</b> Add the downward pull as a velocity change. This is what bends a
 *       slow or unpowered missile's path down — guidance must keep enough speed (hence turn
 *       authority) to fight it, or the launch fails.</li>
 *   <li><b>Integrate.</b> Advance position by the resulting velocity.</li>
 * </ol>
 *
 * <p>Semi-implicit (symplectic) Euler: position is advanced with the end-of-step velocity.
 * With the controller's substepping the step is small enough that this is stable and
 * non-tunnelling.
 */
public final class ScriptedMotionModel implements MotionModel {

    private static final double EPS = 1e-6;

    @Override
    public MissileState integrate(MissileState current, GuidanceCommand command, MissileConfig config, double dt) {
        Vec3 v = current.velocity();
        double speed = v.length();

        // Current heading: along velocity, or fall back to the commanded direction when
        // (near) stationary so a just-ejected missile still has an axis to thrust along.
        Vec3 forward = speed > EPS ? v.scale(1.0 / speed) : command.desiredDirection().normalize();
        if (forward.equals(Vec3.ZERO)) {
            forward = Vec3.UP;
        }

        // 1) Steer, bounded by the turn-rate (g) limit.
        double maxTurn = Math.max(AeroLimits.maxTurnRate(speed, config),
                command.nozzleTurnRate() * command.throttle()) * dt;
        Vec3 newForward = forward.rotateTowards(command.desiredDirection(), maxTurn);

        // 2) Thrust along the new body axis, minus drag.
        double thrust = command.throttle() * config.maxThrustAccel();
        double drag = command.throttle() > 0.0 ? AeroLimits.dragDecel(speed, config)
                : config.coastDragCoeff() * speed * speed;
        double turnLoss = config.turnDrag() > 0.0
                ? config.turnDrag() * speed * Math.acos(Vec3.clamp(forward.dot(newForward), -1.0, 1.0)) : 0.0;
        double newSpeed = Math.max(0.0, speed + (thrust - drag) * dt - turnLoss);
        Vec3 velAfterThrust = newForward.scale(newSpeed);

        // 3) Gravity (always down). Bends the path and, at low speed/low authority, wins.
        Vec3 newVelocity = velAfterThrust.add(0.0, -config.gravity() * dt, 0.0);

        // 4) Integrate position with the end-of-step velocity.
        Vec3 newPosition = current.position().add(newVelocity.scale(dt));

        return new MissileState(newPosition, newVelocity);
    }
}
