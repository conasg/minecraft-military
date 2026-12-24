package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/** An upright box: a piece of the world, or a piece of a vehicle in the vehicle's own space. */
public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

    public boolean contains(Vec3 p) {
        return p.x() > minX && p.x() < maxX && p.y() > minY && p.y() < maxY && p.z() > minZ && p.z() < maxZ;
    }

    public boolean overlaps(Box o) {
        return maxX > o.minX && minX < o.maxX && maxY > o.minY && minY < o.maxY && maxZ > o.minZ && minZ < o.maxZ;
    }

    public Vec3 middle() {
        return new Vec3((minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2);
    }

    /** From a point to the nearest part of the box. 0 inside it. */
    public double distance(Vec3 p) {
        double x = Math.max(0, Math.max(minX - p.x(), p.x() - maxX));
        double y = Math.max(0, Math.max(minY - p.y(), p.y() - maxY));
        double z = Math.max(0, Math.max(minZ - p.z(), p.z() - maxZ));
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** How many times {@code toward} along a line it enters the box, or infinity if it never does. */
    public double enteredAt(Vec3 from, Vec3 toward) {
        double[] at = {from.x(), from.y(), from.z()};
        double[] way = {toward.x(), toward.y(), toward.z()};
        double[] lo = {minX, minY, minZ};
        double[] hi = {maxX, maxY, maxZ};
        double enter = 0;
        double leave = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 3; i++) {
            if (Math.abs(way[i]) < 1e-9) {
                if (at[i] < lo[i] || at[i] > hi[i]) {
                    return Double.POSITIVE_INFINITY;
                }
                continue;
            }
            double a = (lo[i] - at[i]) / way[i];
            double b = (hi[i] - at[i]) / way[i];
            enter = Math.max(enter, Math.min(a, b));
            leave = Math.min(leave, Math.max(a, b));
        }
        return enter <= leave ? enter : Double.POSITIVE_INFINITY;
    }

    /** Which way is out from the side nearest to a point on the surface. */
    public Vec3 sideAt(Vec3 p) {
        double[] depth = {p.x() - minX, maxX - p.x(), p.y() - minY, maxY - p.y(), p.z() - minZ, maxZ - p.z()};
        int nearest = 0;
        for (int i = 1; i < depth.length; i++) {
            if (Math.abs(depth[i]) < Math.abs(depth[nearest])) {
                nearest = i;
            }
        }
        double way = nearest % 2 == 0 ? -1 : 1;
        return new Vec3(nearest < 2 ? way : 0, nearest / 2 == 1 ? way : 0, nearest > 3 ? way : 0);
    }

    /** Which side a place outside the box looks at. */
    public Vec3 sideToward(Vec3 p) {
        double x = Math.max(minX - p.x(), p.x() - maxX);
        double y = Math.max(minY - p.y(), p.y() - maxY);
        double z = Math.max(minZ - p.z(), p.z() - maxZ);
        if (y > x && y > z) {
            return new Vec3(0, p.y() > maxY ? 1 : -1, 0);
        }
        return x > z ? new Vec3(p.x() > maxX ? 1 : -1, 0, 0) : new Vec3(0, 0, p.z() > maxZ ? 1 : -1);
    }

    public Box grow(double by) {
        return new Box(minX - by, minY - by, minZ - by, maxX + by, maxY + by, maxZ + by);
    }
}
