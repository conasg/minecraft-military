package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Getting in, walking about inside, and the windows, lamps and smoke. */
class FittingsTest {

    private static final RampSpec RAMP = Vehicles.BRADLEY.ramp().orElseThrow();
    private static final double RADIUS = 0.3;
    private static final double STOOPED = 1.5;

    private static Vec3 toward(Vec3 from, Vec3 to) {
        return to.sub(from).normalize();
    }

    @Test
    void youSitWhereYouLook() {
        for (VehicleSpec spec : List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY, Vehicles.LEOPARD, Vehicles.GEPARD)) {
            for (int i = 0; i < spec.seats().size(); i++) {
                SeatSpec seat = spec.seats().get(i);
                boolean inTheBack = spec.ramp().isPresent() && RAMP.leadsTo(seat);
                Vec3 eyes = inTheBack ? new Vec3(0, 1.85, seat.hips().z()) : seat.exit().add(0, 1.62, 0);
                assertEquals(i,
                        SeatPicker.lookedAt(spec, eyes, toward(eyes, seat.hips().add(0, 0.3, 0)), s -> true),
                        spec.id() + " seat " + i);
            }
        }
        Vec3 doorway = new Vec3(0, 1.85, -3.4);
        for (int i = 3; i < 9; i++) {
            Vec3 hips = Vehicles.BRADLEY.seats().get(i).hips();
            assertEquals(i, SeatPicker.lookedAt(Vehicles.BRADLEY, doorway, toward(doorway, hips.add(0, 0.2, 0)), s -> s >= 3));
        }
        Vec3 eyes = new Vec3(1.8, 1.62, 2.2);
        assertEquals(1, SeatPicker.lookedAt(Vehicles.HIMARS, eyes, toward(eyes, new Vec3(0, 1.9, 2.2)), s -> s != 0),
                "past whoever is in the first one");
    }

    @Test
    void theRampCanBeClickedUpOrDown() {
        Vec3 eyes = new Vec3(0, 1.62, -6);
        assertEquals(2.7, RAMP.struck(eyes, new Vec3(0, 0, 1), false), 0.01);
        assertTrue(RAMP.struck(eyes, new Vec3(0, 0, 1), true) > 10, "with it down there is nothing in the way");
        Vec3 down = toward(eyes, new Vec3(0, 0.3, -3.9));
        assertTrue(RAMP.struck(eyes, down, true) < 3, "but it can be seen lying there");
    }

    @Test
    void someoneCanWalkUpTheRampAndNotThroughTheWalls() {
        Vec3 feet = new Vec3(0.1, 0, -5);
        boolean onRamp = false;
        for (int i = 0; i < 80; i++) {
            feet = feet.add(0.01, -0.05, 0.08);
            feet = new Vec3(feet.x(), Math.max(0, feet.y()), feet.z());
            RampSpec.Footing at = RAMP.walk(feet, RADIUS, STOOPED, true);
            if (at != null) {
                onRamp |= !at.inside();
                assertTrue(at.feet().y() - feet.y() < 0.35, "no jolt at " + feet);
                feet = at.feet();
            } else {
                assertTrue(HullShape.clear(Vehicles.BRADLEY, VehicleState.parked(Vec3.ZERO, VehicleState.facing(0)),
                        feet, RADIUS, STOOPED).equals(Vec3.ZERO), "nothing should push them back at " + feet);
            }
        }
        assertTrue(onRamp, "it goes up the slope first");
        assertEquals(RAMP.aisle().maxZ() - RADIUS, feet.z(), 1e-6, "as far as the forward wall");
        assertEquals(RAMP.aisle().maxX() - RADIUS, feet.x(), 1e-6, "between the benches");
        assertEquals(RAMP.aisle().minY(), feet.y(), 1e-6, "on the floor");
    }

    @Test
    void aShutRampKeepsPeopleInAndOut() {
        RampSpec.Footing in = RAMP.walk(new Vec3(0, 0.6, -3.1), RADIUS, STOOPED, false);
        assertNotNull(in);
        assertEquals(RAMP.aisle().minZ() + RADIUS, in.feet().z(), 1e-6);
        assertNull(RAMP.walk(new Vec3(0, 0, -3.42), RADIUS, 1.8, false));
        assertNull(RAMP.walk(new Vec3(1.95, 0, -2), RADIUS, 1.8, true), "nor through the side");
        assertNull(RAMP.walk(new Vec3(0, 2.05, -2), RADIUS, 1.8, true), "the roof is a place to stand");
        assertTrue(RAMP.isLow(new Vec3(0, 0.6, -2), false, 0));
        assertFalse(RAMP.isLow(new Vec3(0, 0, -3.5), false, 0));
        assertTrue(RAMP.isLow(new Vec3(0, 0.3, -3.7), true, 0), "duck before the doorway");
    }

    @Test
    void windowsBelongToWhoeverSitsThere() {
        VehicleSpec spec = Vehicles.BRADLEY;
        for (int seat = 0; seat < spec.seats().size(); seat++) {
            int mine = WindowSpec.choose(spec, seat, spec.seats().get(seat).eyes(), new Vec3(0, 1, 0), s -> true);
            assertEquals(seat, spec.fittings().windows().get(mine).seats().getFirst());
        }
        Vec3 eyes = spec.seats().get(3).eyes();
        Vec3 across = new Vec3(-1, -0.03, 0);
        assertEquals(4, WindowSpec.choose(spec, 3, eyes, across, s -> false), "nobody there, so it can be reached");
        assertEquals(3, WindowSpec.choose(spec, 3, eyes, across, s -> s == 4), "leave that to them");
        assertEquals(-1, WindowSpec.choose(Vehicles.UTILITY_TRUCK, 3, new Vec3(0, 2, 0), across, s -> false));
        assertEquals(0b111111111, WindowSpec.asNew(spec));
        assertEquals(0, WindowSpec.asNew(Vehicles.UTILITY_TRUCK));
    }

    @Test
    void glassThatIsDownCannotBreak() {
        VehicleDamage damage = new VehicleDamage(Vehicles.UTILITY_TRUCK);
        Vec3 from = new Vec3(3, 1.9, 0.1);
        damage.setOpenWindows(1);
        damage.hit(from, new Vec3(-1, 0, 0), 4);
        int left = Vehicles.UTILITY_TRUCK.parts().stream().map(PartSpec::id).toList().indexOf("window_left");
        assertEquals(1, damage.part(left), 1e-9);
        damage.setOpenWindows(0);
        assertEquals(left, damage.hit(from, new Vec3(-1, 0, 0), 4));
        assertTrue(damage.part(left) < 1);
    }

    @Test
    void smokeGoesOutInFrontOnBothSides() {
        SmokeSpec smoke = Vehicles.BRADLEY.fittings().smoke().orElseThrow();
        assertEquals(8, smoke.tubes().size());
        assertEquals(255, smoke.full());
        for (int i = 0; i < 8; i++) {
            SmokeSpec.Tube tube = smoke.tubes().get(i);
            assertEquals(1, tube.way().length(), 1e-9);
            assertTrue(tube.way().z() > 0.5 && tube.way().y() > 0.2);
            assertEquals(i < 4, tube.way().x() > 0);
        }
    }

    @Test
    void everyVehicleHasAPairOfHeadLamps() {
        for (VehicleSpec spec : List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY, Vehicles.LEOPARD, Vehicles.GEPARD)) {
            assertTrue(spec.fittings().lamps().get(0).at().x() > 0.5, spec.id());
            assertTrue(spec.fittings().lamps().get(1).at().x() < -0.5, spec.id());
        }
    }
}
