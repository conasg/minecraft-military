package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The angle-mode quadcopter flight model, as pure math: stick deflection commands a horizontal
 * acceleration in the yaw frame, the vertical channel is a rate controller with altitude hold at
 * centre stick (the flight controller is assumed to handle gravity compensation while powered),
 * and linear damping gives a finite top speed. {@link #fall} is the unpowered model — lost link
 * or dead battery — where only gravity and drag remain.
 *
 * <p>Stateless: both steps map (state, inputs, dt) → state. Collision with the world is the
 * integration layer's job (the entity moves with engine collision and reports impacts); this
 * model only decides how the airframe wants to move.
 */
public final class Quadcopter {

    private Quadcopter() {
    }

    /** One powered control step. */
    public static DroneState step(DroneState s, DroneInputs in, DroneConfig cfg, double dt) {
        double yaw = wrap(s.yawRad() + in.yawRate() * cfg.maxYawRateRad() * dt);

        // Yaw frame: forward = (sin, 0, cos); right = (-cos, 0, sin) — facing +Z, right is -X.
        Vec3 forward = new Vec3(Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, Math.sin(yaw));

        Vec3 vel = s.velocity();
        Vec3 horizVel = new Vec3(vel.x(), 0, vel.z());

        Vec3 accel = forward.scale(in.pitch() * cfg.tiltAccel())
                .add(right.scale(in.roll() * cfg.tiltAccel()))
                .add(horizVel.scale(-cfg.horizDamping()));

        // Vertical: chase the commanded rate (0 at centre stick = altitude hold).
        double targetVy = in.climb() >= 0
                ? in.climb() * cfg.maxClimbRate()
                : in.climb() * cfg.maxDescentRate();
        double ay = Vec3.clamp((targetVy - vel.y()) * cfg.vertGain(), -cfg.maxVertAccel(), cfg.maxVertAccel());
        accel = accel.add(0, ay, 0);

        Vec3 newVel = vel.add(accel.scale(dt));
        return new DroneState(s.position().add(newVel.scale(dt)), newVel, yaw);
    }

    /** One unpowered step (lost link / dead battery): gravity plus damping, no control. */
    public static DroneState fall(DroneState s, DroneConfig cfg, double dt) {
        Vec3 vel = s.velocity();
        Vec3 accel = new Vec3(vel.x() * -cfg.horizDamping(), -cfg.gravity(), vel.z() * -cfg.horizDamping());
        Vec3 newVel = vel.add(accel.scale(dt));
        return new DroneState(s.position().add(newVel.scale(dt)), newVel, s.yawRad());
    }

    private static double wrap(double angle) {
        double m = angle % (Math.PI * 2);
        return m < 0 ? m + Math.PI * 2 : m;
    }
}
