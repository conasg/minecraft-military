package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The ground a player has marked out for building vehicles on. All bounds are block edges, so a zone one block
 * across has {@code maxX == minX + 1}.
 *
 * @param floor the height of the ground: the top of the higher of the two corner blocks
 */
public record BuildZone(int minX, int minZ, int maxX, int maxZ, int floor) {

    public static final int LONGEST_SIDE = 32;
    /** How far the zone's middle may be from its controller. */
    public static final int REACH = 40;
    /** Bumps lower than this do not get in the way. The suspension deals with them. */
    private static final double CLEARANCE = 0.55;

    /** Between two clicked blocks, in any order. */
    public static BuildZone between(int x0, int y0, int z0, int x1, int y1, int z1) {
        return new BuildZone(Math.min(x0, x1), Math.min(z0, z1), Math.max(x0, x1) + 1, Math.max(z0, z1) + 1,
                Math.max(y0, y1) + 1);
    }

    public int width() {
        return maxX - minX;
    }

    public int length() {
        return maxZ - minZ;
    }

    /** Where a new vehicle stands. */
    public Vec3 middle() {
        return new Vec3((minX + maxX) / 2.0, floor, (minZ + maxZ) / 2.0);
    }

    /** Whether a controller there may use it. */
    public boolean isUsableFrom(Vec3 controller) {
        return width() <= LONGEST_SIDE && length() <= LONGEST_SIDE && middle().distance(controller) <= REACH;
    }

    /**
     * The space a vehicle takes up here.
     *
     * @param turns quarter turns clockwise from south, as the game counts them
     */
    public Box space(VehicleSpec vehicle, int turns) {
        Box b = VehicleBody.worldBounds(facing(turns), middle(), vehicle.room());
        return new Box(b.minX(), floor + CLEARANCE, b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    public boolean fits(VehicleSpec vehicle, int turns) {
        Box b = space(vehicle, turns);
        return b.minX() >= minX && b.maxX() <= maxX && b.minZ() >= minZ && b.maxZ() <= maxZ;
    }

    /** The way it should face: as wanted, unless it only fits the other way round. */
    public int turnsToFit(VehicleSpec vehicle, int wanted) {
        return !fits(vehicle, wanted) && fits(vehicle, wanted + 1) ? (wanted + 1) % 4 : Math.floorMod(wanted, 4);
    }

    /** Just below a wheel, where there has to be something to stand on. */
    public Box footing(VehicleSpec vehicle, int turns, int wheel) {
        Vec3 hub = middle().add(facing(turns).rotate(vehicle.wheels().get(wheel).hub()));
        return new Box(hub.x() - 0.1, floor - 1, hub.z() - 0.1, hub.x() + 0.1, floor + CLEARANCE, hub.z() + 0.1);
    }

    /** The columns of blocks under it, as x and z. A boat needs water in all of them. */
    public List<int[]> wetted(VehicleSpec vehicle, int turns) {
        Box b = space(vehicle, turns);
        List<int[]> columns = new ArrayList<>();
        for (int x = (int) Math.floor(b.minX()); x < b.maxX(); x++) {
            for (int z = (int) Math.floor(b.minZ()); z < b.maxZ(); z++) {
                columns.add(new int[] {x, z});
            }
        }
        return columns;
    }

    public static Quat facing(int turns) {
        return VehicleState.facing(turns * 90.0);
    }
}
