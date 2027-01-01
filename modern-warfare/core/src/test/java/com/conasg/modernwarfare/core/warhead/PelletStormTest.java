package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PelletStormTest {

    private static final double HEIGHT = TungstenWarhead.ROCKET.fuzeHeight();
    private static final int TIMES = 4000;

    /** How many of those who stand this far from the spot below it are struck. */
    private static double struck(double out, double wide, double tall) {
        Random random = new Random(7);
        int hit = 0;
        for (int i = 0; i < TIMES; i++) {
            hit += PelletStorm.roll(PelletStorm.onBody(new Vec3(out, tall / 2 - HEIGHT, 0), wide, tall), random) > 0 ? 1 : 0;
        }
        return hit / (double) TIMES;
    }

    @Test
    void nobodyGetsAwayUnderItAndLuckDecidesFurtherOut() {
        assertTrue(struck(0, 0.6, 1.8) > 0.9, "below " + struck(0, 0.6, 1.8));
        assertTrue(struck(12, 0.6, 1.8) > 0.97, "close " + struck(12, 0.6, 1.8));
        double half = struck(34, 0.6, 1.8);
        assertTrue(half > 0.35 && half < 0.65, "in between " + half);
        double far = struck(55, 0.6, 1.8);
        assertTrue(far > 0.03 && far < 0.2, "far " + far);
        assertEquals(0, struck(66, 0.6, 1.8));
    }

    @Test
    void lyingDownHelpsFurtherOut() {
        assertTrue(struck(34, 1.05, 0.35) < 0.75 * struck(34, 0.6, 1.8), struck(34, 1.05, 0.35) + " lying");
    }

    @Test
    void theDiceAreFair() {
        Random random = new Random(3);
        for (double expected : new double[]{0.2, 1, 6, 80}) {
            double sum = 0;
            for (int i = 0; i < TIMES; i++) {
                sum += PelletStorm.roll(expected, random);
            }
            assertEquals(expected, sum / TIMES, expected * 0.08 + 0.02);
        }
    }

    private record Toll(double health, double broken, double inside) {
    }

    /** What is left of one on average. */
    private static Toll burst(VehicleSpec spec, double out) {
        double health = 0;
        double broken = 0;
        double inside = 0;
        int runs = 200;
        for (int i = 0; i < runs; i++) {
            VehicleDamage damage = new VehicleDamage(spec);
            inside += damage.pellets(new Vec3(out, HEIGHT, 1), new Random(i)) / runs;
            health += damage.health() / runs;
            for (int part = 0; part < spec.parts().size(); part++) {
                broken += damage.isBroken(part) ? 1.0 / runs / spec.parts().size() : 0;
            }
        }
        return new Toll(health, broken, inside);
    }

    @Test
    void itRuinsTrucksAndRiddlesCarriersAndHolesTanks() {
        Toll truck = burst(Vehicles.UTILITY_TRUCK, 4);
        Toll carrier = burst(Vehicles.BRADLEY, 4);
        Toll tank = burst(Vehicles.LEOPARD, 4);
        String all = "truck " + truck + " carrier " + carrier + " tank " + tank + " truck far " + burst(Vehicles.UTILITY_TRUCK, 30) + " tank beside " + burst(Vehicles.LEOPARD, 14);
        assertTrue(truck.health < 0.25 && truck.health > 0.02, all);
        assertTrue(carrier.health < 0.45 && carrier.health > 0.02, all);
        assertTrue(tank.health > 0.6 && tank.health < 0.95, all);
        assertTrue(tank.inside > 0 && tank.inside < 0.5 * carrier.inside, all);
        assertEquals(0, burst(Vehicles.LEOPARD, 14).inside, 0.01, all);
        assertTrue(burst(Vehicles.UTILITY_TRUCK, 30).health > truck.health + 0.2, all);
    }
}
