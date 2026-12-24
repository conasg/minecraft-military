package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage.Condition;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VehicleDamageTest {

    private static final VehicleSpec TRUCK = Vehicles.UTILITY_TRUCK;

    private static int part(String id) {
        for (int i = 0; i < TRUCK.parts().size(); i++) {
            if (TRUCK.parts().get(i).id().equals(id)) {
                return i;
            }
        }
        throw new AssertionError(id);
    }

    @Test
    void beingRammedDentsButCrossingALedgeDoesNot() {
        VehicleDamage damage = new VehicleDamage(Vehicles.UTILITY_TRUCK);
        damage.jolt(new Vec3(7, 0, 0));
        assertTrue(damage.isUnhurt());
        damage.jolt(new Vec3(7, 0, 0), true);
        assertTrue(damage.health() < 1 && damage.health() > 0.9, "health " + damage.health());
    }

    @Test
    void aShotHurtsWhatItStrikes() {
        VehicleDamage d = new VehicleDamage(TRUCK);
        assertEquals(part("window_left"), d.hit(new Vec3(5, 1.9, 0), new Vec3(-1, 0, 0), 7));
        assertTrue(d.isBroken(part("window_left")));
        assertFalse(d.isBroken(part("window_right")));
        assertEquals(1, d.health(), "glass is not bodywork");
        assertEquals(part("wheel_rear_right"), d.hit(new Vec3(-5, 0.5, -1.6), new Vec3(1, 0, 0), 20));
        assertEquals(1 << 3, d.flatWheels());
        assertEquals(-1, d.hit(new Vec3(5, 1.2, -1.4), new Vec3(-1, 0, 0), 8), "the side of the bed");
        assertTrue(d.health() < 1 && d.condition() == Condition.WORKING);
    }

    @Test
    void aDeadEngineStopsItButALeakingTankDoesNot() {
        VehicleDamage d = new VehicleDamage(TRUCK);
        d.hit(new Vec3(0, 1.1, 6), new Vec3(0, 0, -1), 20);
        assertTrue(d.power() > 0.5 && d.power() < 0.8, "half an engine gives " + d.power());
        d.hit(new Vec3(0, 1.1, 6), new Vec3(0, 0, -1), 20);
        assertEquals(0, d.power());
        VehicleDamage e = new VehicleDamage(TRUCK);
        e.hit(new Vec3(-6, 0.75, -0.6), new Vec3(1, 0, 0), 30);
        assertTrue(e.isLeaking() && e.power() == 1 && !e.isBurning(), "it runs until the tank is dry");
        e.blast(new Vec3(0, 1, 5), r -> 600);
        assertTrue(e.isBurning() && !e.isWreck(), "but it catches sooner, at " + e.health());
        VehicleDamage dry = new VehicleDamage(TRUCK);
        dry.setFuel(0);
        dry.hit(new Vec3(-6, 0.75, -0.6), new Vec3(1, 0, 0), 30);
        dry.blast(new Vec3(0, 1, 5), r -> 600);
        assertTrue(dry.isHoled() && !dry.isLeaking() && !dry.isBurning(), "nothing left to catch");
    }

    @Test
    void aFullTankBurnsFaster() {
        int[] lasted = new int[2];
        for (int full = 0; full < 2; full++) {
            VehicleDamage d = new VehicleDamage(TRUCK);
            d.setFuel(full);
            d.blast(Vec3.ZERO, r -> 2500);
            while (!d.isWreck()) {
                d.tick(false);
                lasted[full]++;
            }
        }
        assertTrue(lasted[0] > lasted[1] * 1.5, "dry " + lasted[0] + " ticks, full " + lasted[1]);
        assertTrue(lasted[1] > 300, "still time to get out");
    }

    @Test
    void goesThroughEveryStageOnItsWayOut() {
        VehicleDamage d = new VehicleDamage(TRUCK);
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < 400 && !d.isWreck(); i++) {
            String now = d.isBurning() ? "FIRE" : d.smoke().name();
            if (!seen.contains(now)) {
                seen.add(now);
            }
            d.scorch(0.5);
        }
        assertEquals(List.of("NONE", "WISPS", "WHITE", "BLACK", "FIRE"), seen);
        assertTrue(d.isWreck());
    }

    @Test
    void aFireLeavesTimeToGetOutOrPutItOut() {
        VehicleDamage d = new VehicleDamage(TRUCK);
        d.blast(Vec3.ZERO, r -> 2500);
        assertTrue(d.isBurning() && !d.isWreck(), "one hit does not blow it up");
        int ticks = 0;
        while (!d.isWreck()) {
            d.tick(false);
            ticks++;
        }
        assertTrue(ticks > 300 && ticks < 600, "lasted " + ticks);
        assertTrue(d.isBurning());
        for (int i = 0; i < 1000; i++) {
            d.tick(false);
        }
        assertFalse(d.isBurning());
        VehicleDamage e = new VehicleDamage(TRUCK);
        e.blast(Vec3.ZERO, r -> 2500);
        e.tick(true);
        assertFalse(e.isBurning() || e.isWreck());
        e.blast(Vec3.ZERO, r -> 2500);
        e.blast(Vec3.ZERO, r -> 2500);
        assertTrue(e.isWreck(), "a hit while it burns finishes it");
    }

    @Test
    void windowsGoLongBeforeBodywork() {
        VehicleDamage d = new VehicleDamage(TRUCK);
        d.blast(new Vec3(9, 1, 0), r -> 30);
        assertTrue(d.isBroken(part("window_left")));
        assertEquals(1, d.health());
        d.blast(new Vec3(3, 1, 0), r -> 1500 / (1 + r * r));
        assertTrue(d.health() < 0.8 && !d.isWreck(), "health " + d.health());
        assertTrue(d.part(part("wheel_front_left")) < d.part(part("wheel_front_right")), "the near side suffers most");
        d.blast(Vec3.ZERO, r -> 9000);
        assertEquals(Condition.WRECK, d.condition());
    }

    @Test
    void crashesAreGenerousAndFallsAreNot() {
        VehicleDamage d = new VehicleDamage(TRUCK);
        assertEquals(0, d.jolt(new Vec3(0, 5, 0)));
        assertTrue(d.isUnhurt());
        d.jolt(new Vec3(0, 0, -20));
        assertTrue(d.health() > 0.6 && d.health() < 0.8, "wall at speed leaves " + d.health());
        assertTrue(d.part(part("engine")) < 0.7 && d.part(part("wheel_rear_left")) >= 1);
        VehicleDamage e = new VehicleDamage(TRUCK);
        e.jolt(new Vec3(0, 60, 0));
        assertTrue(e.isWreck());
    }

    @Test
    void repairsTakeAWhileAndNeverSaveAWreck() {
        VehicleDamage d = new VehicleDamage(TRUCK);
        d.blast(new Vec3(2, 1, 0), r -> 500);
        assertTrue(d.condition() != Condition.WRECK && !d.isUnhurt(), "" + d.health());
        d.tick(true);
        int strokes = 0;
        while (!d.isUnhurt() && strokes < 2000) {
            d.repair(new Vec3(3, 1.2, 0), new Vec3(-1, 0, 0), 1);
            strokes++;
        }
        assertTrue(strokes > 80 && strokes < 320, "mended in " + strokes);
        d.blast(Vec3.ZERO, r -> 9000);
        d.repair(Vec3.ZERO, Vec3.UP, 100);
        assertTrue(d.isWreck());
    }

    @Test
    void survivesSavingAndLoading() {
        VehicleDamage d = new VehicleDamage(TRUCK);
        d.blast(new Vec3(3, 1, 1), r -> 700 / (1 + r));
        VehicleDamage e = new VehicleDamage(TRUCK);
        e.unpack(d.packed());
        assertEquals(d.packed(), e.packed());
        assertEquals(d.health(), e.health(), 0.002);
    }
}
