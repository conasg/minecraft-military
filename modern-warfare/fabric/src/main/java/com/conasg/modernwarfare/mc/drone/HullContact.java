package com.conasg.modernwarfare.mc.drone;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.HullShape;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;

import java.util.List;

/** Drones against vehicles. The game's own collision knows only upright boxes, and a vehicle is not one. */
public final class HullContact {

    private static final double GAP = 0.002;
    /** A corner between two vehicles, or a bonnet and a windscreen. */
    private static final int MOST_SIDES = 3;

    private HullContact() {
    }

    /**
     * What is left of a tick's flight once vehicles have stopped some of it.
     *
     * @param step   how far to move, in blocks
     * @param struck the speed at which it ran into a vehicle, 0 if it did not
     */
    public record Path(Vec3 step, Vec3 velocity, double struck) {
    }

    static Path path(DroneEntity drone, Vec3 velocity, double seconds) {
        double radius = drone.getBbWidth() / 2;
        double height = drone.getBbHeight();
        Vec3 step = velocity.scale(seconds);
        double struck = 0;
        List<VehicleEntity> near = drone.level().getEntitiesOfClass(VehicleEntity.class,
                drone.getBoundingBox().expandTowards(Conv.mc(step)).inflate(1.5));
        for (int side = 0; side < MOST_SIDES; side++) {
            boolean clear = true;
            for (VehicleEntity vehicle : near) {
                Vec3 at = Conv.core(drone.position());
                Vec3 moving = vehicle.state().velocity();
                HullShape.Hit hit = HullShape.sweep(vehicle.spec(), vehicle.state(), at,
                        step.sub(moving.scale(seconds)), radius, height);
                if (hit == null) {
                    continue;
                }
                clear = false;
                double closing = -velocity.sub(moving).dot(hit.out());
                struck = Math.max(struck, closing);
                double cut = -step.sub(moving.scale(seconds)).dot(hit.out()) * (1 - hit.share()) + GAP;
                step = step.add(hit.out().scale(cut));
                velocity = velocity.add(hit.out().scale(Math.max(0, closing)));
            }
            if (clear) {
                break;
            }
        }
        return new Path(step, velocity, struck);
    }

    /** Whether it stands on a vehicle, or would with a gap this small closed. */
    public static boolean isOnVehicle(DroneEntity drone, double gap) {
        return heightAbove(drone, gap) < gap;
    }

    /** How far below the drone the nearest vehicle is, or {@code most} if there is none within that. */
    public static double heightAbove(DroneEntity drone, double most) {
        double height = most;
        for (VehicleEntity vehicle : drone.level().getEntitiesOfClass(VehicleEntity.class,
                drone.getBoundingBox().expandTowards(0, -most, 0))) {
            HullShape.Hit hit = HullShape.sweep(vehicle.spec(), vehicle.state(), Conv.core(drone.position()),
                    new Vec3(0, -most, 0), drone.getBbWidth() / 2, drone.getBbHeight());
            if (hit != null) {
                height = Math.min(height, hit.share() * most);
            }
        }
        return height;
    }
}
