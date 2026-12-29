package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Driving into the A400M and out again. */
class HoldTest {

    private static final RampSpec RAMP = Vehicles.A400M.ramp().orElseThrow();

    @Test
    void takesWhatItCanLift() {
        for (VehicleSpec spec : List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY)) {
            assertTrue(Hold.fits(Vehicles.A400M, spec), spec.id());
        }
        for (VehicleSpec spec : List.of(Vehicles.LEOPARD, Vehicles.PZH, Vehicles.GEPARD, Vehicles.APACHE, Vehicles.A400M)) {
            assertFalse(Hold.fits(Vehicles.A400M, spec), spec.id());
        }
        assertFalse(Hold.fits(Vehicles.CHINOOK, Vehicles.UTILITY_TRUCK));
        assertFalse(Hold.fits(Vehicles.BRADLEY, Vehicles.UTILITY_TRUCK));
    }

    private static VehicleBody behind(VehicleSpec spec, VehicleState plane, double aside, double askew, boolean backwards) {
        double yaw = plane.yawDegrees() + askew + (backwards ? 180 : 0);
        return new VehicleBody(spec, VehicleState.parked(plane.toWorld(new Vec3(aside, 0, -19)), VehicleState.facing(yaw)));
    }

    private static void drive(VehicleBody body, VehicleState plane, double throttle, int ticks) {
        for (int i = 0; i < ticks; i++) {
            List<Box> boxes = new ArrayList<>(List.of(new Box(-80, -1, -80, 80, 0, 80)));
            boxes.addAll(Hold.floor(RAMP, plane, body.state().position(), 6));
            // Slowly, as one would
            boolean fast = body.state().velocity().length() > 3;
            body.tick(new DriverInput(fast ? 0 : throttle, 0, throttle == 0), Ground.of(boxes));
            body.set(Hold.guide(Vehicles.A400M, body.spec(), plane, body.state()));
        }
    }

    private static String say(VehicleBody body, VehicleState plane) {
        return body.spec().id() + " at " + plane.toLocal(body.state().position()) + " speed " + body.state().velocity().length() + " up " + body.state().up().y();
    }

    @Test
    void drivesInAndBacksOut() {
        for (VehicleSpec spec : List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY)) {
            for (double yaw : new double[] {0, 37, 90}) {
                for (boolean backwards : new boolean[] {false, true}) {
                    VehicleState plane = VehicleState.parked(new Vec3(3, 0, 5), VehicleState.facing(yaw));
                    VehicleBody body = behind(spec, plane, 0.5, 6, backwards);
                    int way = backwards ? -1 : 1;
                    drive(body, plane, way, 500);
                    drive(body, plane, 0, 40);
                    Hold.Place place = Hold.Place.of(plane, body.state());
                    assertTrue(Hold.isIn(Vehicles.A400M, spec, place), say(body, plane));
                    assertEquals(0, place.at().x(), 0.25, say(body, plane));
                    assertEquals(RAMP.aisle().minY(), place.at().y(), 0.2, say(body, plane));
                    assertTrue(body.state().up().y() > 0.99 && body.state().velocity().length() < 0.1, say(body, plane));
                    drive(body, plane, -way, 500);
                    assertTrue(plane.toLocal(body.state().position()).z() < -16 && Math.abs(body.state().position().y()) < 0.3, say(body, plane));
                }
            }
        }
    }

    @Test
    void staysWhereItWasTied() {
        VehicleState plane = VehicleState.parked(new Vec3(3, 0, 5), VehicleState.facing(20));
        Hold.Place place = Hold.Place.of(plane, VehicleState.parked(plane.toWorld(new Vec3(0.1, 1.15, 2)), VehicleState.facing(200)));
        VehicleState later = new VehicleState(new Vec3(900, 80, 40), VehicleState.facing(140), new Vec3(40, 0, 0), Vec3.ZERO, 0, 0);
        VehicleState load = place.on(later, 0, 0);
        assertEquals(0, later.toLocal(load.position()).distance(new Vec3(0.1, 1.15, 2)), 1e-9);
        assertEquals(40, load.velocity().length(), 1e-9);
        assertEquals(-1, load.forward().dot(later.forward()), 1e-9);
    }

    @Test
    void thereIsAWayDownFromEverythingInside() {
        for (VehicleSpec spec : List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY)) {
            Hold.Place place = new Hold.Place(new Vec3(0, 1.15, 4), com.conasg.modernwarfare.core.math.Quat.IDENTITY);
            Vec3 spot = Hold.beside(Vehicles.A400M, List.of(spec), List.of(place), 0, 0.3);
            assertFalse(HullShape.touches(spec, place.inside(), spot, 0.3 - Hold.SQUEEZE, 1.7), spec.id() + spot);
            assertTrue(RAMP.isIn(spot, false, 0), spec.id() + spot);
        }
    }
}
