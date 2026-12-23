package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The vehicles there are. Numbers here must match the models made by {@code blender/build_*.py}. */
public final class Vehicles {

    private static final double TRUCK_TRACK = 1.08;
    private static final double TRUCK_AXLE = 1.62;
    private static final double TRUCK_TYRE = 0.56;

    /** A four-wheel-drive army truck with two seats and an open load bed. */
    public static final VehicleSpec UTILITY_TRUCK = new VehicleSpec("utility_truck", 4200,
            new Vec3(0, 0.95, 0.05),
            List.of(new Box(-1.2, 0.62, -2.6, 1.2, 1.45, 2.55), new Box(-1.1, 1.45, -0.75, 1.1, 2.4, 1.0)),
            axles(TRUCK_TRACK, TRUCK_TYRE, 0.42, TRUCK_AXLE, -TRUCK_AXLE),
            new VehicleSpec.Suspension(1.6, 0.5, 0.42, 1.1, 1.6),
            new VehicleSpec.Engine(5.0, 9.0, 22.0, 6.0, 11.0, 5),
            new VehicleSpec.Steering(0.62, 11.0, 2.6), 1.25, 1.3,
            List.of(seat(0.5, true), seat(-0.5, false)));

    private Vehicles() {
    }

    private static SeatSpec seat(double x, boolean drives) {
        return new SeatSpec(new Vec3(x, 0.95, -0.15), new Vec3(x, 1.88, -0.02), new Vec3(Math.signum(x) * 1.75, 0, 0.1),
                drives);
    }

    /** Pairs of driven wheels, front axle first. The front one steers. */
    private static List<WheelSpec> axles(double track, double radius, double hubHeight, double... along) {
        List<WheelSpec> wheels = new ArrayList<>();
        for (int i = 0; i < along.length; i++) {
            for (int side = 1; side >= -1; side -= 2) {
                wheels.add(new WheelSpec(new Vec3(side * track, hubHeight, along[i]), radius, i == 0 ? 1 : 0,
                        1.0 / (2 * along.length)));
            }
        }
        return wheels;
    }
}
