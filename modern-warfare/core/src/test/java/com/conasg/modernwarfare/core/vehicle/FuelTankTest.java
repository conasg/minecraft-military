package com.conasg.modernwarfare.core.vehicle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelTankTest {

    private static final VehicleSpec TRUCK = Vehicles.UTILITY_TRUCK;

    private static double secondsPerTank(double speed, double throttle) {
        FuelTank tank = new FuelTank(TRUCK);
        tank.set(TRUCK.fuel().litres());
        int ticks = 0;
        while (!tank.isEmpty()) {
            tank.burn(speed, throttle);
            ticks++;
        }
        return ticks / 20.0;
    }

    @Test
    void drivingHardCostsMoreThanIdling() {
        double flatOut = secondsPerTank(TRUCK.engine().topSpeed(), 1);
        double gentle = secondsPerTank(TRUCK.engine().topSpeed() / 2, 0.5);
        double idling = secondsPerTank(0, 0);
        assertTrue(flatOut < gentle && gentle < idling / 2, flatOut + ", " + gentle + ", " + idling);
        double range = flatOut * TRUCK.engine().topSpeed();
        assertTrue(range > 8000 && range < 20000, "a full tank goes " + range + " blocks");
    }

    @Test
    void aHoleEmptiesItInAMinuteOrSo() {
        FuelTank tank = new FuelTank(TRUCK);
        tank.set(TRUCK.fuel().litres());
        int ticks = 0;
        while (!tank.isEmpty()) {
            tank.leak();
            ticks++;
        }
        assertTrue(ticks > 600 && ticks < 1800, "" + ticks);
    }

    @Test
    void fillsToTheBrimAndDrawsWholeLitres() {
        FuelTank tank = new FuelTank(TRUCK);
        assertEquals(FuelTank.NEW, tank.share(), 1e-9);
        tank.set(79.4);
        assertEquals(1, tank.space());
        tank.fill(tank.space());
        assertEquals(1, tank.share(), 1e-9);
        assertEquals(0, tank.space());
        tank.set(5.7);
        assertEquals(5, tank.draw(20));
        assertEquals(0.7, tank.litres(), 1e-9);
        tank.set(Double.NaN);
        assertTrue(tank.isEmpty());
    }
}
