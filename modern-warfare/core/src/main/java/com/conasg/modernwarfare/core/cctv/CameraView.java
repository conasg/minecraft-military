package com.conasg.modernwarfare.core.cctv;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What a camera can see: a pyramid from its lens, cut off at {@code range}. Decides which land has to
 * be loaded and sent for a feed, and which parts of it to draw.
 *
 * @param yawDeg   compass heading in Minecraft's convention (0 = south, 90 = west)
 * @param pitchDeg tilt, positive looking down
 * @param fovDeg   vertical field of view
 * @param aspect   picture width over height
 */
public record CameraView(Vec3 pos, double yawDeg, double pitchDeg, double fovDeg, double aspect, double range) {

    /** A column of land 16 blocks square. */
    public record Chunk(int x, int z) {
    }

    public CameraView {
        pitchDeg = Math.clamp(pitchDeg, -90.0, 90.0);
        fovDeg = Math.clamp(fovDeg, 1.0, 120.0);
        aspect = Math.clamp(aspect, 0.1, 10.0);
        range = Math.clamp(range, 1.0, 512.0);
    }

    public Vec3 forward() {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    public Vec3 right() {
        double yaw = Math.toRadians(yawDeg);
        return new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
    }

    public Vec3 up() {
        return right().cross(forward());
    }

    /**
     * The direction through a point of the picture, as {yaw, pitch}.
     *
     * @param across 0 at the left edge, 1 at the right
     * @param down   0 at the top edge, 1 at the bottom
     */
    public double[] directionAt(double across, double down) {
        double tanV = Math.tan(Math.toRadians(fovDeg) * 0.5);
        Vec3 d = forward()
                .add(right().scale((across * 2.0 - 1.0) * tanV * aspect))
                .add(up().scale((1.0 - down * 2.0) * tanV)).normalize();
        return new double[] {Math.toDegrees(Math.atan2(-d.x(), d.z())), Math.toDegrees(-Math.asin(d.y()))};
    }

    /** A slightly wider view, for having land ready just outside the picture before the camera turns to it. */
    public CameraView withMargin() {
        return new CameraView(pos, yawDeg, pitchDeg, fovDeg * 1.3 + 4.0, aspect, range);
    }

    public boolean seesPoint(Vec3 p) {
        return seesBox(p.x(), p.y(), p.z(), p.x(), p.y(), p.z());
    }

    /** Whether any of the box may be in view. Never misses a visible box; may keep one just outside a corner. */
    public boolean seesBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double nx = Math.clamp(pos.x(), minX, maxX) - pos.x();
        double ny = Math.clamp(pos.y(), minY, maxY) - pos.y();
        double nz = Math.clamp(pos.z(), minZ, maxZ) - pos.z();
        if (nx * nx + ny * ny + nz * nz > range * range) {
            return false;
        }
        double tanV = Math.tan(Math.toRadians(fovDeg) * 0.5);
        double tanH = tanV * aspect;
        Vec3 f = forward();
        Vec3 r = right();
        Vec3 u = up();
        Vec3[] inward = {
                f,
                f.scale(tanH).add(r), f.scale(tanH).sub(r),
                f.scale(tanV).add(u), f.scale(tanV).sub(u)
        };
        for (Vec3 n : inward) {
            double farthest = n.x() * ((n.x() > 0 ? maxX : minX) - pos.x())
                    + n.y() * ((n.y() > 0 ? maxY : minY) - pos.y())
                    + n.z() * ((n.z() > 0 ? maxZ : minZ) - pos.z());
            if (farthest < 0.0) {
                return false;
            }
        }
        return true;
    }

    /** Every chunk in view between the two heights, nearest first. */
    public List<Chunk> chunks(int minY, int maxY) {
        int cx = Math.floorDiv((int) Math.floor(pos.x()), 16);
        int cz = Math.floorDiv((int) Math.floor(pos.z()), 16);
        int reach = (int) Math.ceil(range / 16.0) + 1;
        List<Chunk> out = new ArrayList<>();
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) {
                if (seesBox(x * 16.0, minY, z * 16.0, x * 16.0 + 16.0, maxY, z * 16.0 + 16.0)) {
                    out.add(new Chunk(x, z));
                }
            }
        }
        out.sort(Comparator.comparingInt(c -> (c.x() - cx) * (c.x() - cx) + (c.z() - cz) * (c.z() - cz)));
        return out;
    }
}
