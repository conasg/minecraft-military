package com.conasg.modernwarfare.core.obstacle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.DriverInput;
import com.conasg.modernwarfare.core.vehicle.Ground;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObstacleTest {

    private static final List<VehicleSpec> ON_LAND = List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS,
            Vehicles.BRADLEY, Vehicles.LEOPARD, Vehicles.PZH);

    /** Flat land with a trap on every second block of one row, the first of them this far to the side. */
    private static Ground row(double z, double shift) {
        List<Box> boxes = new ArrayList<>();
        boxes.add(new Box(-20, -1, -40, 20, 0, 60));
        for (int x = -8; x <= 8; x += 2) {
            double middle = x + shift;
            boxes.add(new Box(middle - TankTrap.HALF_TO_VEHICLES, 0, z - TankTrap.HALF_TO_VEHICLES, middle + TankTrap.HALF_TO_VEHICLES, TankTrap.HEIGHT_TO_VEHICLES, z + TankTrap.HALF_TO_VEHICLES));
        }
        return Ground.of(boxes);
    }

    @Test
    void nothingDrivesOverTankTraps() {
        for (VehicleSpec spec : ON_LAND) {
            for (double shift : new double[] {0, 0.5, 1, 1.5}) {
                for (double start : new double[] {-25, 2}) {
                    VehicleBody body = new VehicleBody(spec, VehicleState.parked(new Vec3(0, 0, start), VehicleState.facing(0)));
                    double row = 10;
                    Ground ground = row(row, shift);
                    for (int i = 0; i < 400; i++) {
                        body.tick(new DriverInput(1, 0, false), ground);
                    }
                    Vec3 at = body.state().position();
                    assertTrue(at.z() < row, spec.id() + " from " + start + " shifted " + shift + " got to " + at);
                    assertTrue(at.y() < 0.8, spec.id() + " climbed to " + at);
                }
            }
        }
    }

    @Test
    void wireBurstsTyresButNotTracks() {
        VehicleSpec truck = Vehicles.UTILITY_TRUCK;
        VehicleState still = VehicleState.parked(new Vec3(0, 0, 0), VehicleState.facing(0));
        for (int i = 0; i < truck.wheels().size(); i++) {
            Vec3 under = still.toWorld(truck.wheels().get(i).hub());
            Vec3 at = new Vec3(under.x(), 0, under.z());
            assertEquals(i, BarbedWire.bursts(truck, still, at, 0));
            assertEquals(-1, BarbedWire.bursts(truck, still, at, 1 << i), "it cannot burst twice");
        }
        assertEquals(-1, BarbedWire.bursts(truck, still, new Vec3(0, 0, 9), 0), "ahead of it");
        Vec3 track = Vehicles.LEOPARD.wheels().getFirst().hub();
        assertEquals(-1, BarbedWire.bursts(Vehicles.LEOPARD, still, new Vec3(track.x(), 0, track.z()), 0));
    }
}
