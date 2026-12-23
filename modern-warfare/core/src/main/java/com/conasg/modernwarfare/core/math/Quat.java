package com.conasg.modernwarfare.core.math;

/** Unit quaternion: which way up and which way round something is. */
public record Quat(double x, double y, double z, double w) {

    public static final Quat IDENTITY = new Quat(0, 0, 0, 1);

    public static Quat aroundAxis(Vec3 unitAxis, double angle) {
        double s = Math.sin(angle / 2);
        return new Quat(unitAxis.x() * s, unitAxis.y() * s, unitAxis.z() * s, Math.cos(angle / 2));
    }

    /** Applies {@code o} first, then this. */
    public Quat times(Quat o) {
        return new Quat(
                w * o.x + x * o.w + y * o.z - z * o.y,
                w * o.y - x * o.z + y * o.w + z * o.x,
                w * o.z + x * o.y - y * o.x + z * o.w,
                w * o.w - x * o.x - y * o.y - z * o.z);
    }

    public Quat inverse() {
        return new Quat(-x, -y, -z, w);
    }

    public Quat normalize() {
        double len = Math.sqrt(x * x + y * y + z * z + w * w);
        return len > 1e-9 && Double.isFinite(len) ? new Quat(x / len, y / len, z / len, w / len) : IDENTITY;
    }

    public Vec3 rotate(Vec3 v) {
        Vec3 q = new Vec3(x, y, z);
        Vec3 t = q.cross(v).scale(2);
        return v.add(t.scale(w)).add(q.cross(t));
    }

    /** Turned for {@code dt} seconds at a world-space spin in radians per second. */
    public Quat spun(Vec3 spin, double dt) {
        double angle = spin.length() * dt;
        return angle < 1e-12 ? this : aroundAxis(spin.normalize(), angle).times(this).normalize();
    }

    /** Part of the way to {@code o}, the short way round. */
    public Quat lerp(Quat o, double t) {
        double sign = x * o.x + y * o.y + z * o.z + w * o.w < 0 ? -1 : 1;
        return new Quat(x + (o.x * sign - x) * t, y + (o.y * sign - y) * t,
                z + (o.z * sign - z) * t, w + (o.w * sign - w) * t).normalize();
    }
}
