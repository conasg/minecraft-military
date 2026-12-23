package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Where a vehicle is and how it is moving. This is all that has to be saved or sent.
 *
 * @param position the vehicle's origin, on the ground below its middle
 * @param velocity of the centre of mass, blocks per second
 * @param spin     world space, radians per second
 * @param steer    steering wheel, 1 is full left
 * @param throttle what the driver is asking for, for the engine's sound
 */
public record VehicleState(Vec3 position, Quat rotation, Vec3 velocity, Vec3 spin, double steer, double throttle) {

    public static VehicleState parked(Vec3 position, Quat rotation) {
        return new VehicleState(position, rotation, Vec3.ZERO, Vec3.ZERO, 0, 0);
    }

    /** Degrees, as Minecraft counts them. */
    public static Quat facing(double yawDegrees) {
        return Quat.aroundAxis(Vec3.UP, -Math.toRadians(yawDegrees));
    }

    public Vec3 toWorld(Vec3 local) {
        return position.add(rotation.rotate(local));
    }

    public Vec3 toLocal(Vec3 world) {
        return rotation.inverse().rotate(world.sub(position));
    }

    public Vec3 forward() {
        return rotation.rotate(new Vec3(0, 0, 1));
    }

    public Vec3 up() {
        return rotation.rotate(Vec3.UP);
    }

    /**
     * Compass heading in Minecraft's degrees: the turning part of the rotation, with the tilt left out. Unlike the
     * way the nose points, this stays steady when the nose points straight up or down.
     */
    public double yawDegrees() {
        double yaw = -2 * Math.toDegrees(Math.atan2(rotation.y(), rotation.w()));
        return yaw > 180 ? yaw - 360 : yaw < -180 ? yaw + 360 : yaw;
    }

    public double forwardSpeed() {
        return velocity.dot(forward());
    }

    public boolean isFinite() {
        return Double.isFinite(position.lengthSq() + velocity.lengthSq() + spin.lengthSq()
                + rotation.x() + rotation.y() + rotation.z() + rotation.w() + steer + throttle);
    }

    public VehicleState lerp(VehicleState o, double t) {
        return new VehicleState(position.lerp(o.position, t), rotation.lerp(o.rotation, t),
                velocity.lerp(o.velocity, t), spin.lerp(o.spin, t), steer + (o.steer - steer) * t,
                throttle + (o.throttle - throttle) * t);
    }
}
