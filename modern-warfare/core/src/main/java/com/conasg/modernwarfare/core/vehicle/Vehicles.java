package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The vehicles there are. Numbers here must match the models made by {@code blender/build_*.py}. */
public final class Vehicles {

    private static final double TRUCK_TRACK = 1.08;
    private static final double TRUCK_AXLE = 1.62;
    private static final double TRUCK_TYRE = 0.56;

    /** A four-wheel-drive army truck with two seats in the cab and four on the benches in its open bed. */
    public static final VehicleSpec UTILITY_TRUCK = new VehicleSpec("utility_truck", 4200,
            new Vec3(0, 0.95, 0.05),
            List.of(new Box(-1.2, 0.62, -2.6, 1.2, 1.45, 2.55), new Box(-1.1, 1.45, -0.75, 1.1, 2.4, 1.0)),
            axles(TRUCK_TRACK, TRUCK_TYRE, 0.42, TRUCK_AXLE, -TRUCK_AXLE),
            new VehicleSpec.Suspension(1.6, 0.5, 0.42, 1.1, 1.6),
            new VehicleSpec.Engine(5.0, 9.0, 22.0, 6.0, 11.0, 5),
            new VehicleSpec.Steering(0.62, 11.0, 2.6), 1.25, 1.3,
            List.of(seat(0.5, true), seat(-0.5, false),
                    bench(1, -1.25), bench(-1, -1.25), bench(1, -2.05), bench(-1, -2.05)),
            100, truckParts());

    private Vehicles() {
    }

    private static SeatSpec seat(double x, boolean drives) {
        return new SeatSpec(new Vec3(x, 0.95, -0.15), new Vec3(x, 1.88, -0.02), new Vec3(Math.signum(x) * 1.75, 0, 0.1),
                0, drives);
    }

    /** A place on a bench along one side of the bed, facing the other side. */
    private static SeatSpec bench(int side, double z) {
        return new SeatSpec(new Vec3(side * 0.93, 1.66, z), new Vec3(side * 0.8, 2.59, z),
                new Vec3(side * 1.75, 0, z), side * 90, false);
    }

    private static List<PartSpec> truckParts() {
        List<PartSpec> parts = new ArrayList<>(List.of(
                new PartSpec("engine", PartSpec.Kind.ENGINE, new Box(-0.6, 0.76, 1.1, 0.6, 1.5, 2.4), 30),
                new PartSpec("fuel_tank", PartSpec.Kind.FUEL_TANK, new Box(-1.2, 0.55, -1.0, -0.72, 0.95, -0.3), 25)));
        String[] wheels = {"front_left", "front_right", "rear_left", "rear_right"};
        for (int i = 0; i < wheels.length; i++) {
            double x = (i % 2 == 0 ? 1 : -1) * TRUCK_TRACK;
            double z = i < 2 ? TRUCK_AXLE : -TRUCK_AXLE;
            parts.add(new PartSpec("wheel_" + wheels[i], PartSpec.Kind.WHEEL,
                    new Box(x - 0.17, 0, z - TRUCK_TYRE, x + 0.17, 2 * TRUCK_TYRE, z + TRUCK_TYRE), 14, i));
        }
        parts.add(window("windscreen_left", 0.035, 1.08, 1.56, 2.18, 0.97, 0.97));
        parts.add(window("windscreen_right", -1.08, -0.035, 1.56, 2.18, 0.97, 0.97));
        parts.add(window("window_rear", -1.0, 1.0, 1.62, 2.1, -0.785, -0.785));
        parts.add(window("window_left", 1.14, 1.14, 1.52, 2.2, -0.65, 0.92));
        parts.add(window("window_right", -1.14, -1.14, 1.52, 2.2, -0.65, 0.92));
        return parts;
    }

    private static PartSpec window(String id, double x0, double x1, double y0, double y1, double z0, double z1) {
        return new PartSpec(id, PartSpec.Kind.WINDOW, new Box(x0, y0, z0, x1, y1, z1), 5);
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
