package com.conasg.modernwarfare.core.math;

/**
 * Immutable 3D vector. Pure Java — no Minecraft, no external deps.
 *
 * <p>Convention: {@code y} is up. "Horizontal" means the {@code (x, z)} plane,
 * matching Minecraft world axes so the integration layer can map straight across.
 * Units in this core are <b>blocks</b> and <b>seconds</b>; the integration layer
 * is responsible for the tick↔second mapping.
 */
public record Vec3(double x, double y, double z) {

    public static final Vec3 ZERO = new Vec3(0, 0, 0);
    public static final Vec3 UP = new Vec3(0, 1, 0);

    private static final double EPS = 1e-9;

    public Vec3 add(Vec3 o) {
        return new Vec3(x + o.x, y + o.y, z + o.z);
    }

    public Vec3 add(double dx, double dy, double dz) {
        return new Vec3(x + dx, y + dy, z + dz);
    }

    public Vec3 sub(Vec3 o) {
        return new Vec3(x - o.x, y - o.y, z - o.z);
    }

    public Vec3 scale(double s) {
        return new Vec3(x * s, y * s, z * s);
    }

    public double dot(Vec3 o) {
        return x * o.x + y * o.y + z * o.z;
    }

    public Vec3 cross(Vec3 o) {
        return new Vec3(
                y * o.z - z * o.y,
                z * o.x - x * o.z,
                x * o.y - y * o.x);
    }

    public double lengthSq() {
        return x * x + y * y + z * z;
    }

    public double length() {
        return Math.sqrt(lengthSq());
    }

    /** Length of the horizontal {@code (x, z)} component. */
    public double horizontalLength() {
        return Math.hypot(x, z);
    }

    public double distance(Vec3 o) {
        return sub(o).length();
    }

    public double horizontalDistance(Vec3 o) {
        return Math.hypot(x - o.x, z - o.z);
    }

    public Vec3 withY(double ny) {
        return new Vec3(x, ny, z);
    }

    /** Unit vector, or {@link #ZERO} if this vector is (near) zero-length. */
    public Vec3 normalize() {
        double len = length();
        return len < EPS ? ZERO : new Vec3(x / len, y / len, z / len);
    }

    /** Unit vector of the horizontal component, or {@link #ZERO} if purely vertical. */
    public Vec3 horizontalUnit() {
        double h = horizontalLength();
        return h < EPS ? ZERO : new Vec3(x / h, 0, z / h);
    }

    public Vec3 lerp(Vec3 o, double t) {
        return new Vec3(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t);
    }

    /**
     * Rotate this vector about a <b>unit</b> axis {@code k} by {@code theta} radians
     * (Rodrigues' rotation formula).
     */
    public Vec3 rotateAroundAxis(Vec3 k, double theta) {
        double c = Math.cos(theta);
        double s = Math.sin(theta);
        // v*cos + (k x v)*sin + k*(k·v)*(1-c)
        return this.scale(c)
                .add(k.cross(this).scale(s))
                .add(k.scale(k.dot(this) * (1 - c)));
    }

    /**
     * Return a unit vector pointing from this direction toward {@code target},
     * turned by at most {@code maxAngle} radians. Both this and {@code target} are
     * treated as directions (normalized internally). If the angle between them is
     * within {@code maxAngle}, returns the (normalized) target exactly.
     *
     * <p>This is the geometric primitive behind the turn-rate (g) limit: guidance
     * asks for a direction, and the motion model only lets the nose swing so far per step.
     */
    public Vec3 rotateTowards(Vec3 target, double maxAngle) {
        Vec3 a = this.normalize();
        Vec3 b = target.normalize();
        if (a.equals(ZERO) || b.equals(ZERO)) {
            return b.equals(ZERO) ? a : b;
        }
        double dot = clamp(a.dot(b), -1.0, 1.0);
        double angle = Math.acos(dot);
        if (angle <= maxAngle || angle < EPS) {
            return b;
        }
        Vec3 axis = a.cross(b);
        if (axis.length() < EPS) {
            // a and b are anti-parallel (angle ~ pi): rotate about any perpendicular axis.
            axis = a.anyPerpendicular();
        } else {
            axis = axis.normalize();
        }
        return a.rotateAroundAxis(axis, maxAngle).normalize();
    }

    /** Some unit vector perpendicular to this one (this need not be unit-length). */
    public Vec3 anyPerpendicular() {
        // Cross with whichever world axis is least aligned with this vector.
        Vec3 ref = Math.abs(y) < 0.9 ? UP : new Vec3(1, 0, 0);
        Vec3 p = this.cross(ref);
        return p.length() < EPS ? new Vec3(1, 0, 0) : p.normalize();
    }

    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    @Override
    public String toString() {
        return String.format("(%.3f, %.3f, %.3f)", x, y, z);
    }
}
