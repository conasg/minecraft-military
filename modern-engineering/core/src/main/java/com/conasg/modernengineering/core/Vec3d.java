package com.conasg.modernengineering.core;

/** Immutable 3D vector in world block coordinates. */
public record Vec3d(double x, double y, double z) {

    public static final Vec3d ZERO = new Vec3d(0.0, 0.0, 0.0);
    public static final Vec3d UP = new Vec3d(0.0, 1.0, 0.0);

    public Vec3d add(Vec3d other) {
        return new Vec3d(x + other.x, y + other.y, z + other.z);
    }

    public Vec3d add(double dx, double dy, double dz) {
        return new Vec3d(x + dx, y + dy, z + dz);
    }

    public Vec3d sub(Vec3d other) {
        return new Vec3d(x - other.x, y - other.y, z - other.z);
    }

    public Vec3d scale(double s) {
        return new Vec3d(x * s, y * s, z * s);
    }

    public double dot(Vec3d other) {
        return x * other.x + y * other.y + z * other.z;
    }

    public Vec3d cross(Vec3d other) {
        return new Vec3d(
                y * other.z - z * other.y,
                z * other.x - x * other.z,
                x * other.y - y * other.x
        );
    }

    public double lengthSq() {
        return x * x + y * y + z * z;
    }

    public double length() {
        return Math.sqrt(lengthSq());
    }

    public double distanceToSq(Vec3d other) {
        double dx = x - other.x;
        double dy = y - other.y;
        double dz = z - other.z;
        return dx * dx + dy * dy + dz * dz;
    }

    public double distanceTo(Vec3d other) {
        return Math.sqrt(distanceToSq(other));
    }

    public Vec3d normalized() {
        double len = length();
        if (len < 1.0e-9) {
            return ZERO;
        }
        return new Vec3d(x / len, y / len, z / len);
    }

    public Vec3d lerp(Vec3d other, double t) {
        return new Vec3d(
                x + (other.x - x) * t,
                y + (other.y - y) * t,
                z + (other.z - z) * t
        );
    }

    public int floorX() {
        return (int) Math.floor(x);
    }

    public int floorY() {
        return (int) Math.floor(y);
    }

    public int floorZ() {
        return (int) Math.floor(z);
    }
}
