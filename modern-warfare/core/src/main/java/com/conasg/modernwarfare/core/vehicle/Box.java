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

    public Box grow(double by) {
        return new Box(minX - by, minY - by, minZ - by, maxX + by, maxY + by, maxZ + by);
    }
}
