package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class CargoSpecTest {

    private static final VehicleSpec TRUCK = Vehicles.UTILITY_TRUCK;

    private static int lookingAt(Vec3 eye, Vec3 target) {
        return TRUCK.cargoAt(eye, target.sub(eye));
    }

    @Test
    void findsTheChestSomeoneOnTheGroundLooksAt() {
        for (int i = 0; i < TRUCK.cargo().size(); i++) {
            Vec3 middle = TRUCK.cargo().get(i).box().middle();
            Vec3 beside = new Vec3(Math.signum(middle.x()) * 2.2, 1.62, middle.z());
            assertEquals(i, lookingAt(beside, middle.add(0, 0.2, 0)));
        }
        assertEquals(-1, lookingAt(new Vec3(3, 1.62, 0), new Vec3(1.1, 1.2, 0)), "the door");
        assertEquals(-1, lookingAt(new Vec3(0, 1.62, 5), new Vec3(0.4, 1.9, -1.3)), "through the cab");
    }

    @Test
    void chestsFitTheBedAndEachOther() {
        for (CargoSpec a : TRUCK.cargo()) {
            for (Box hull : TRUCK.hull()) {
                assertFalse(a.box().overlaps(hull));
            }
            for (CargoSpec b : TRUCK.cargo()) {
                assertFalse(a != b && a.box().overlaps(b.box()));
            }
        }
    }
}
