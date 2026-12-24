package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HullShapeTest {

    private static final VehicleSpec TRUCK = Vehicles.UTILITY_TRUCK;

    @Test
    void aFastDroneIsStoppedByTheSideItMeets() {
        for (double yaw : new double[] {0, 45, 200}) {
            VehicleState state = VehicleState.parked(new Vec3(5, 0, 5), VehicleState.facing(yaw));
            Vec3 from = state.toWorld(new Vec3(4, 1, 1.5));
            Vec3 move = state.toWorld(new Vec3(-4, 1, 1.5)).sub(from);
            HullShape.Hit hit = HullShape.sweep(TRUCK, state, from, move, 0.3, 0.2);
            assertNotNull(hit);
            assertEquals((4 - 1.2 - 0.3) / 8, hit.share(), 1e-6);
            assertTrue(hit.out().sub(state.rotation().rotate(new Vec3(1, 0, 0))).length() < 1e-6);
        }
    }

    @Test
    void theEmptyCornersOfItsBoxAreFree() {
        VehicleState state = VehicleState.parked(Vec3.ZERO, VehicleState.facing(45));
        // Straight down past the corner of the upright box, where there is no truck
        assertNull(HullShape.sweep(TRUCK, state, new Vec3(2.3, 5, 2.3), new Vec3(0, -4, 0), 0.2, 0.2));
        HullShape.Hit roof = HullShape.sweep(TRUCK, state, new Vec3(0, 5, 0), new Vec3(0, -4, 0), 0.2, 0.2);
        assertNotNull(roof);
        assertEquals((5 - 2.4) / 4, roof.share(), 1e-6);
        assertEquals(1, roof.out().y(), 1e-6);
    }

    @Test
    void leavingIsNeverBlocked() {
        VehicleState state = VehicleState.parked(Vec3.ZERO, VehicleState.facing(0));
        assertNull(HullShape.sweep(TRUCK, state, new Vec3(0, 1, 0), new Vec3(3, 0, 0), 0.2, 0.2));
        assertNull(HullShape.sweep(TRUCK, state, new Vec3(0, 2.4, 0), new Vec3(0, 1, 0), 0.2, 0.2));
    }
}
