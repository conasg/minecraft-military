package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;

/** Works out how hard a drone hit something, and what speed it keeps, from the directions that were blocked. */
public final class DroneCollision {

    private DroneCollision() {
    }

    public static Result resolve(Vec3 velocity, boolean blockedX, boolean blockedY, boolean blockedZ) {
        Vec3 kept = new Vec3(blockedX ? 0 : velocity.x(), blockedY ? 0 : velocity.y(), blockedZ ? 0 : velocity.z());
        return new Result(kept, velocity.sub(kept).length());
    }

    /**
     * @param shedSpeed speed lost straight into the surface; scraping along a wall loses very little
     */
    public record Result(Vec3 velocity, double shedSpeed) {
    }
}
