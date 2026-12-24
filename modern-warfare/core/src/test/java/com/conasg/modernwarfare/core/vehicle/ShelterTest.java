package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShelterTest {

    private static final int OPEN = WindowSpec.asNew(Vehicles.BRADLEY);

    private static List<Box> bradley(int windows, boolean rampDown) {
        return Shelter.openings(Vehicles.BRADLEY, new VehicleDamage(Vehicles.BRADLEY), windows, rampDown);
    }

    private static Vec3 eyes(VehicleSpec spec, int seat) {
        return spec.seats().get(seat).eyes();
    }

    /** From this far off, all the way round, how many of 360 archers could hit somebody's head. */
    private static int archers(VehicleSpec spec, List<Box> openings, int seat) {
        int hits = 0;
        for (int i = 0; i < 360; i++) {
            Vec3 from = new Vec3(15 * Math.sin(Math.toRadians(i)), 1.5, 15 * Math.cos(Math.toRadians(i)));
            hits += Shelter.reaches(spec, openings, from, eyes(spec, seat)) ? 1 : 0;
        }
        return hits;
    }

    @Test
    void nothingGetsIntoABradleyWithItsRampShut() {
        for (int seat = 0; seat < Vehicles.BRADLEY.seats().size(); seat++) {
            assertEquals(0, archers(Vehicles.BRADLEY, bradley(OPEN, false), seat));
        }
    }

    @Test
    void anOpenRampLetsShotsIn() {
        Vec3 behind = new Vec3(0, 1.6, -12);
        assertFalse(Shelter.reaches(Vehicles.BRADLEY, bradley(0, false), behind, eyes(Vehicles.BRADLEY, 7)));
        assertTrue(Shelter.reaches(Vehicles.BRADLEY, bradley(0, true), behind, eyes(Vehicles.BRADLEY, 7)));
        assertFalse(Shelter.reaches(Vehicles.BRADLEY, bradley(0, true), new Vec3(12, 1.6, -2), eyes(Vehicles.BRADLEY, 7)));
    }

    @Test
    void aTruckProtectsUntilItsGlassBreaks() {
        VehicleSpec truck = Vehicles.UTILITY_TRUCK;
        VehicleDamage damage = new VehicleDamage(truck);
        assertEquals(0, archers(truck, Shelter.openings(truck, damage, 0, false), 0));
        Vec3 archer = new Vec3(8, 1.9, 0);
        damage.hit(archer, new Vec3(-1, 0, 0), 50);
        List<Box> broken = Shelter.openings(truck, damage, 0, false);
        assertEquals(1, broken.size());
        assertTrue(Shelter.reaches(truck, broken, archer, eyes(truck, 0)));
        assertTrue(Shelter.reaches(truck, List.of(), archer, new Vec3(0, 6, 0)), "there are no walls up there");
    }

    @Test
    void aBlastIsFeltThroughOpenings() {
        Vec3 behind = new Vec3(0, 0.5, -6);
        Vec3 soldier = eyes(Vehicles.BRADLEY, 7);
        double shut = Shelter.blastShare(Vehicles.BRADLEY, bradley(0, false), behind, soldier);
        double ramp = Shelter.blastShare(Vehicles.BRADLEY, bradley(OPEN, true), behind, soldier);
        assertTrue(shut < 0.03 && ramp > 0.8, shut + " " + ramp);
        VehicleSpec truck = Vehicles.UTILITY_TRUCK;
        VehicleDamage damage = new VehicleDamage(truck);
        Vec3 beside = new Vec3(4, 1, 0);
        double up = Shelter.blastShare(truck, Shelter.openings(truck, damage, 0, false), beside, eyes(truck, 0));
        double down = Shelter.blastShare(truck, Shelter.openings(truck, damage, 1, false), beside, eyes(truck, 0));
        assertTrue(up <= 0.5 && down > up + 0.2, up + " " + down);
        assertEquals(1, Shelter.blastShare(Vehicles.BRADLEY, List.of(), behind, new Vec3(0, 8, 0)));
    }
}
